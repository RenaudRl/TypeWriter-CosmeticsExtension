package btcrenaud.cosmetics.commands

import btcrenaud.cosmetics.CosmeticsPersistenceService
import btcrenaud.cosmetics.contract.CosmeticState
import btcrenaud.cosmetics.contract.CosmeticsContract
import btcrenaud.cosmetics.demo.CosmeticsDemo
import btcrenaud.cosmetics.demo.DemoEngine
import btcrenaud.cosmetics.demo.DemoModelProbes
import btcrenaud.cosmetics.demo.DemoOptions
import btcrenaud.cosmetics.demo.DemoOutcome
import btcrenaud.cosmetics.demo.ForeignDraft
import btcrenaud.cosmetics.demo.StagingDemoPageStore
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.entries.PlayerCosmeticsArtifactEntry
import btcrenaud.cosmetics.menu.CosmeticsMenuCatalog
import btcrenaud.cosmetics.menu.OmniGuiProbe
import btcrenaud.cosmetics.modelengine.ModelEngineProbe
import btcrenaud.cosmetics.service.CosmeticItemModelService
import btcrenaud.cosmetics.service.OnlinePlayerSeeding
import com.typewritermc.engine.paper.plugin
import com.typewritermc.core.entries.Query
import com.typewritermc.core.utils.UntickedAsync
import com.typewritermc.core.utils.launch
import com.typewritermc.engine.paper.command.dsl.ExecutionContext
import com.typewritermc.engine.paper.command.dsl.sender
import io.papermc.paper.command.brigadier.CommandSourceStack
import kotlinx.coroutines.Dispatchers
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("Cosmetics")

// Console-friendly (SoulFire bench): the reply goes to the sender, never to the target's chat (notify = false).
internal fun ExecutionContext<CommandSourceStack>.equip(settings: CosmeticsSettingsEntry, target: Player, cosmeticId: String) {
    val cosmetic = CosmeticsMenuCatalog.definition(cosmeticId) ?: return sender.tell(settings.cosmeticNotFound(cosmeticId))
    val done = CosmeticsContract.equip(target, cosmetic.id, notify = false)
    val onSelf = target == sender
    sender.tell(if (!done && onSelf) settings.equipRefused(cosmetic.label) else settings.equipped(cosmetic.label, target.name, done))
}

internal fun ExecutionContext<CommandSourceStack>.unequip(settings: CosmeticsSettingsEntry, target: Player, argument: String) {
    val categories = CosmeticsMenuCatalog.categories().associateBy { it.key }
    val cosmeticIds = CosmeticsMenuCatalog.definitions().map { it.id }.toSet()
    when (val what = UnequipTarget.of(argument, cosmeticIds, categories.keys)) {
        UnequipTarget.All -> {
            val worn = CosmeticsPersistenceService.getActiveCosmetics(target).values.toList()
            sender.tell(settings.unequippedAll(worn.count { CosmeticsContract.unequip(target, it) }, target.name))
        }
        is UnequipTarget.Cosmetic -> {
            sender.tell(settings.unequipped(cosmeticLabel(what.id), target.name, CosmeticsContract.unequip(target, what.id)))
        }
        is UnequipTarget.Category -> {
            CosmeticsContract.unequipCategory(target, what.key)
            sender.tell(settings.unequippedCategory(categories[what.key]?.label ?: what.key, target.name))
        }
        is UnequipTarget.Unknown -> sender.tell(settings.unequipUnknown(what.argument))
    }
}

internal fun ExecutionContext<CommandSourceStack>.list(settings: CosmeticsSettingsEntry, target: Player) {
    val views = CosmeticsContract.views(target)
    sender.tell(settings.listHeader(target.name, views.count { it.state != CosmeticState.LOCKED }, views.size))
    views.forEach { view ->
        val state = when (view.state) {
            CosmeticState.EQUIPPED -> settings.listEquippedLabel
            CosmeticState.OWNED -> settings.listOwnedLabel
            CosmeticState.LOCKED -> settings.listLockedLabel
        }
        sender.tell(settings.listLine(view.name, view.id, view.categoryLabel, state))
    }
}

internal fun ExecutionContext<CommandSourceStack>.give(settings: CosmeticsSettingsEntry, target: Player, cosmeticId: String) {
    val cosmetic = CosmeticsMenuCatalog.definition(cosmeticId) ?: return sender.tell(settings.cosmeticNotFound(cosmeticId))
    BulkOutcome.Apply(listOf(cosmeticId)).writeAll(
        write = { CosmeticsPersistenceService.unlockCosmetic(target.uniqueId, it) },
        afterWrites = { CosmeticItemModelService.requestRefresh(target) },
    )
    sender.tell(settings.given(cosmetic.label, target.name))
    target.tell(settings.received(cosmetic.label))
}

internal fun ExecutionContext<CommandSourceStack>.take(settings: CosmeticsSettingsEntry, target: Player, cosmeticId: String) {
    CosmeticsPersistenceService.revokeCosmetic(target.uniqueId, cosmeticId)
    sender.tell(settings.removed(cosmeticLabel(cosmeticId), target.name))
}

/** The name players read for [cosmeticId], or the id itself when no cosmetic has it (an old unlock, a typo). */
internal fun cosmeticLabel(cosmeticId: String, find: (String) -> CosmeticDefinitionEntry? = CosmeticsMenuCatalog::definition): String =
    find(cosmeticId)?.label ?: cosmeticId

/**
 * Declares the permission nodes again (a renamed node applies), writes then re-reads the stored data (an artifact edited
 * by hand), and redraws the item skins of everyone online. Entries themselves are reloaded by Typewriter's publish.
 */
internal fun reload(sender: CommandSender) {
    val settings = CosmeticsSettingsEntry.read()
    val pluginManager = Bukkit.getPluginManager()
    CosmeticsPermissions.unregister(pluginManager)
    CosmeticsPermissions.register(pluginManager, settings)
    Dispatchers.UntickedAsync.launch {
        CosmeticsPersistenceService.reloadStoredData()
        OnlinePlayerSeeding.seedAll(plugin, CosmeticItemModelService::requestRefresh)
        sender.tell(settings.reloaded())
    }
}

internal enum class DemoAction { INSTALL, REMOVE, STATUS }

/** Runs [action] on the demo pack, off the game thread: the staging and its publish do file I/O. */
internal fun demo(sender: CommandSender, action: DemoAction, draft: ForeignDraft = ForeignDraft.REFUSE) {
    val settings = CosmeticsSettingsEntry.read()
    Dispatchers.UntickedAsync.launch {
        val result = runCatching {
            val store = StagingDemoPageStore()
            val options = demoOptions()
            // Built before any publish, which closes this jar's class loader.
            val menuNote = settings.demoMenuSkipped().takeIf { !options.hasOmniGui && action != DemoAction.REMOVE }
            val reply = when (action) {
                DemoAction.INSTALL -> CosmeticsDemo.install(store, CosmeticsDemo.pages(options), draft)
                    .let { it.publishAfter(store, settings, settings.demoInstalled(it.changed.size, it.untouched.size)) }
                DemoAction.REMOVE -> CosmeticsDemo.remove(store, draft)
                    .let { it.publishAfter(store, settings, settings.demoRemoved(it.changed.size)) }
                DemoAction.STATUS -> settings.demoStatus(
                    CosmeticsDemo.present(store, options).size,
                    CosmeticsDemo.expected(options).size,
                    CosmeticsMenuCatalog.definitions().count { it.id.startsWith(CosmeticsDemo.PREFIX) },
                )
            }
            val modelsNote = options.engine?.takeIf { action == DemoAction.STATUS }?.let { settings.missingModelsNote(it) }
            listOfNotNull(reply, menuNote, modelsNote)
        }
        result.onFailure { logger.error("[Cosmetics] demo {} failed", action, it) }
        result.getOrElse { listOf(settings.demoFailed(it.message ?: it.javaClass.simpleName)) }.forEach { sender.tell(it) }
    }
}

/** Publishes what this outcome staged, the [done] reply being built beforehand: see [CosmeticsDemo.publish]. */
private suspend fun DemoOutcome.publishAfter(store: StagingDemoPageStore, settings: CosmeticsSettingsEntry, done: CommandReply): CommandReply {
    val reply = when {
        foreignDraft.isNotEmpty() -> settings.demoForeignDraft(foreignDraft)
        error != null -> settings.demoFailed(error)
        else -> done
    }
    return CosmeticsDemo.publish(store, this)?.let(settings::demoFailed) ?: reply
}

/** The reply naming the demo models [engine] does not know; null when it knows them all or cannot be asked. */
private fun CosmeticsSettingsEntry.missingModelsNote(engine: DemoEngine): CommandReply? {
    val probe = DemoModelProbes.of(engine) ?: return null
    val missing = runCatching { CosmeticsDemo.missingModels(probe) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
    return demoModelsMissing(engine, missing)
}

private fun demoOptions() =DemoOptions(
    hasOwnArtifact = Query(PlayerCosmeticsArtifactEntry::class).find().any { !it.id.startsWith(CosmeticsDemo.PREFIX) },
    hasOmniGui = OmniGuiProbe.isPresent(),
    engine = DemoEngine.pick(
        betterModelDeclared = StagingDemoPageStore.declaresEntryType("bettermodel_definition"),
        modelEngineRunning = ModelEngineProbe.find() != null,
    ),
)

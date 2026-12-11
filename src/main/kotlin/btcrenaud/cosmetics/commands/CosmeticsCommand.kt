package btcrenaud.cosmetics.commands

import btcrenaud.cosmetics.CosmeticsPersistenceService
import btcrenaud.cosmetics.demo.ForeignDraft
import btcrenaud.cosmetics.entries.CosmeticsMenuEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.menu.CosmeticsMenu
import btcrenaud.cosmetics.menu.CosmeticsMenuCatalog
import btcrenaud.cosmetics.menu.OmniGuiProbe
import btcrenaud.cosmetics.service.CosmeticItemModelService
import com.mojang.brigadier.arguments.StringArgumentType
import com.typewritermc.core.entries.Query
import com.typewritermc.core.extension.annotations.TypewriterCommand
import com.typewritermc.core.utils.UntickedAsync
import com.typewritermc.core.utils.launch
import com.typewritermc.engine.paper.command.dsl.*
import com.typewritermc.engine.paper.utils.sendMiniWithResolvers
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.argument.ArgumentTypes
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver
import kotlinx.coroutines.Dispatchers
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.UUID

/**
 * `/tw cosmetics`: the menu, and the player subcommands `equip <id>`, `unequip <id|category|all>`, `list` (each one takes
 * a trailing player for admins); the admin subcommands `give`/`take <player> <id>`, `reset`, `giveall`, `removeall`,
 * `reload` and `demo install|remove|status`. Every reply is a field of the settings entry, the nodes too.
 */
@TypewriterCommand
fun CommandTree.cosmeticsCommand() = literal("cosmetics") {
    requiresNode { it.usePermissionNode }

    executePlayer { player -> openMenu(player) }
    literal("open") { executePlayer { player -> openMenu(player) } }

    literal("equip") {
        argument("cosmetic", StringArgumentType.string()) {
            executes { onTarget(named = false) { settings, target -> equip(settings, target, cosmeticArgument()) } }
            argument("player", ArgumentTypes.player()) {
                executes { onTarget(named = true) { settings, target -> equip(settings, target, cosmeticArgument()) } }
            }
        }
    }

    literal("unequip") {
        argument("target", StringArgumentType.string()) {
            executes { onTarget(named = false) { settings, target -> unequip(settings, target, targetArgument()) } }
            argument("player", ArgumentTypes.player()) {
                executes { onTarget(named = true) { settings, target -> unequip(settings, target, targetArgument()) } }
            }
        }
    }

    literal("list") {
        executes { onTarget(named = false) { settings, target -> list(settings, target) } }
        argument("player", ArgumentTypes.player()) {
            executes { onTarget(named = true) { settings, target -> list(settings, target) } }
        }
    }

    literal("give") {
        requiresNode { it.adminPermissionNode }
        argument("player", ArgumentTypes.player()) {
            argument("cosmetic", StringArgumentType.string()) {
                executes { withNamedPlayer { settings, target -> give(settings, target, cosmeticArgument()) } }
            }
        }
    }

    literal("take") {
        requiresNode { it.adminPermissionNode }
        argument("player", ArgumentTypes.player()) {
            argument("cosmetic", StringArgumentType.string()) {
                executes { withNamedPlayer { settings, target -> take(settings, target, cosmeticArgument()) } }
            }
        }
    }

    literal("reset") {
        requiresNode { it.adminPermissionNode }
        argument("player", ArgumentTypes.player()) {
            executes {
                withNamedPlayer { settings, target ->
                    CosmeticsPersistenceService.resetCosmetics(target.uniqueId)
                    sender.tell(settings.reset(target.name))
                }
            }
        }
    }

    // The two bulk commands are visible to every holder of the player node and check the admin node
    // themselves: a hidden node would answer "unknown command" instead of the configurable refusal.
    literal("giveall") {
        argument("player", ArgumentTypes.player()) {
            executes {
                val settings = CosmeticsSettingsEntry.read()
                val isAdmin = sender.hasPermission(settings.adminPermissionNode)
                val target = if (isAdmin) targetPlayer() else null
                val defined = if (isAdmin) CosmeticsMenuCatalog.definitions().map { it.id } else emptyList()
                val unlocked = target?.let { CosmeticsPersistenceService.getUnlockedCosmetics(it.uniqueId) }.orEmpty()
                when (val plan = planGrantAll(isAdmin, defined, unlocked)) {
                    BulkOutcome.Denied -> sender.tell(settings.denied())
                    is BulkOutcome.Apply -> applyBulk(
                        target, plan, settings.playerNotFound(), { name -> settings.givenAll(plan.ids.size, name) },
                        CosmeticsPersistenceService::unlockCosmetic,
                        // A cosmetic just granted may now be drawn on an item the player already carries.
                        afterWrites = CosmeticItemModelService::requestRefresh,
                    )
                }
            }
        }
    }

    literal("removeall") {
        argument("player", ArgumentTypes.player()) {
            executes {
                val settings = CosmeticsSettingsEntry.read()
                val isAdmin = sender.hasPermission(settings.adminPermissionNode)
                val target = if (isAdmin) targetPlayer() else null
                val unlocked = target?.let { CosmeticsPersistenceService.getUnlockedCosmetics(it.uniqueId) }.orEmpty()
                when (val plan = planRevokeAll(isAdmin, unlocked)) {
                    BulkOutcome.Denied -> sender.tell(settings.denied())
                    is BulkOutcome.Apply -> applyBulk(
                        target, plan, settings.playerNotFound(), { name -> settings.removedAll(plan.ids.size, name) },
                        CosmeticsPersistenceService::revokeCosmetic,
                    )
                }
            }
        }
    }

    literal("reload") {
        requiresNode { it.adminPermissionNode }
        executes { reload(sender) }
    }

    literal("demo") {
        requiresNode { it.adminPermissionNode }
        // --force: publish the demo even along with unpublished changes to other pages, which the publish carries too.
        literal("install") {
            executes { demo(sender, DemoAction.INSTALL) }
            literal("--force") { executes { demo(sender, DemoAction.INSTALL, ForeignDraft.PUBLISH_ALONG) } }
        }
        literal("remove") {
            executes { demo(sender, DemoAction.REMOVE) }
            literal("--force") { executes { demo(sender, DemoAction.REMOVE, ForeignDraft.PUBLISH_ALONG) } }
        }
        literal("status") { executes { demo(sender, DemoAction.STATUS) } }
    }
}

/** Visible and runnable only with the node [node] reads from the settings, read at each check so an edit applies without restart. */
private fun DslCommandTree<CommandSourceStack, *>.requiresNode(node: (CosmeticsSettingsEntry) -> String) =
    requires { source -> source.sender.hasPermission(node(CosmeticsSettingsEntry.read())) }

private fun ExecutionContext<CommandSourceStack>.cosmeticArgument(): String = context.getArgument("cosmetic", String::class.java)

private fun ExecutionContext<CommandSourceStack>.targetArgument(): String = context.getArgument("target", String::class.java)

private fun ExecutionContext<CommandSourceStack>.targetPlayer(): Player? =
    context.getArgument("player", PlayerSelectorArgumentResolver::class.java).resolve(context.source).firstOrNull()

/** Runs [action] on the sender, or on the named player for an admin ([CommandTarget]); refuses otherwise. */
private fun ExecutionContext<CommandSourceStack>.onTarget(
    named: Boolean,
    action: ExecutionContext<CommandSourceStack>.(CosmeticsSettingsEntry, Player) -> Unit,
) {
    val settings = CosmeticsSettingsEntry.read()
    val self = sender as? Player
    when (CommandTarget.of(named, self != null, sender.hasPermission(settings.adminPermissionNode))) {
        CommandTarget.Self -> action(settings, checkNotNull(self))
        CommandTarget.Other -> targetPlayer()?.let { action(settings, it) } ?: sender.tell(settings.playerNotFound())
        CommandTarget.Denied -> sender.tell(settings.denied())
        CommandTarget.NeedsPlayer -> sender.tell(settings.playerNotFound())
    }
}

private fun ExecutionContext<CommandSourceStack>.withNamedPlayer(action: ExecutionContext<CommandSourceStack>.(CosmeticsSettingsEntry, Player) -> Unit) {
    val settings = CosmeticsSettingsEntry.read()
    targetPlayer()?.let { action(settings, it) } ?: sender.tell(settings.playerNotFound())
}

/** Writes each id of [plan] off the game thread (the persistence service only updates memory and debounces one save), then reports. */
private fun ExecutionContext<CommandSourceStack>.applyBulk(
    target: Player?,
    plan: BulkOutcome.Apply,
    playerNotFound: CommandReply,
    done: (playerName: String) -> CommandReply,
    write: (UUID, String) -> Unit,
    afterWrites: (Player) -> Unit = {},
) {
    if (target == null) {
        sender.tell(playerNotFound)
        return
    }
    val recipient = sender
    Dispatchers.UntickedAsync.launch {
        plan.writeAll({ write(target.uniqueId, it) }) { afterWrites(target) }
        recipient.tell(done(target.name))
    }
}

internal fun CommandSender.tell(reply: CommandReply) {
    if (reply.template.isBlank()) return
    sendMiniWithResolvers(reply.template, *reply.values.map { (tag, value) -> unparsed(tag, value) }.toTypedArray())
}

/** Opens [menu] (the first cosmetics menu by default), or tells the player the menu is unavailable. */
internal fun openMenu(
    player: Player,
    settings: () -> CosmeticsSettingsEntry = { CosmeticsSettingsEntry.read() },
    menuOf: () -> CosmeticsMenuEntry? = { Query(CosmeticsMenuEntry::class).find().firstOrNull() },
    reply: (CommandReply) -> Unit = { player.tell(it) },
) {
    // Asked before anything else: the menu classes load OmniGUI lazily, in a lambda scheduled on the player.
    if (!OmniGuiProbe.isPresent()) {
        reply(settings().menuUnavailable())
        return
    }
    val menu = menuOf()
    if (menu == null) {
        reply(settings().menuUnavailable())
        return
    }
    CosmeticsMenu.open(player, menu)
}
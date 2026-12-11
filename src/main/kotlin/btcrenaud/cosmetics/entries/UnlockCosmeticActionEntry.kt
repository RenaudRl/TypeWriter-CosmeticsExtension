package btcrenaud.cosmetics.entries

import btcrenaud.cosmetics.CosmeticsPersistenceService
import btcrenaud.cosmetics.service.CosmeticItemModelService
import btcrenaud.cosmetics.service.CosmeticOwnership
import btcrenaud.cosmetics.service.RefreshTriggers
import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.entries.emptyRef
import com.typewritermc.core.extension.annotations.Colored
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.MultiLine
import com.typewritermc.core.extension.annotations.Placeholder
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.core.utils.UntickedAsync
import com.typewritermc.core.utils.launch
import com.typewritermc.engine.paper.entry.Criteria
import com.typewritermc.engine.paper.entry.Modifier
import com.typewritermc.engine.paper.entry.TriggerableEntry
import com.typewritermc.engine.paper.entry.entries.ActionEntry
import com.typewritermc.engine.paper.entry.entries.ActionTrigger
import com.typewritermc.engine.paper.entry.entries.ConstVar
import com.typewritermc.engine.paper.entry.entries.Var
import com.typewritermc.engine.paper.utils.sendMiniWithResolvers
import kotlinx.coroutines.Dispatchers
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed
import org.bukkit.entity.Player
import org.slf4j.LoggerFactory

/** What an unlock attempt did. [FAILED] means nothing was stored (the persistence layer rolls back). */
enum class CosmeticUnlockOutcome { UNLOCKED, ALREADY_OWNED, FAILED }

private val logger = LoggerFactory.getLogger(UnlockCosmeticActionEntry::class.java)

/**
 * Grants a cosmetic to the player, once. Ownership is checked first (stored, permission or criteria),
 * so a player who already has it gets the "already owned" message and nothing is written twice.
 */
@Entry(
    "unlock_cosmetic",
    "Unlocks a cosmetic for the player (does nothing if they already own it)",
    Colors.RED,
    "mdi:lock-open-variant",
)
@Tags("cosmetics", "action")
class UnlockCosmeticActionEntry(
    override val id: String = "",
    override val name: String = "",
    override val criteria: List<Criteria> = emptyList(),
    override val modifiers: List<Modifier> = emptyList(),
    override val triggers: List<Ref<TriggerableEntry>> = emptyList(),

    @Help("The cosmetic to unlock.")
    val cosmetic: Ref<CosmeticDefinitionEntry> = emptyRef(),

    @Help("Sent when the cosmetic has just been unlocked. <cosmetic> is replaced by its name. Empty = no message.")
    @Placeholder
    @Colored
    @MultiLine
    val unlockedMessage: Var<String> = ConstVar("<green>Cosmetic unlocked: <gold><cosmetic></gold>!"),

    @Help("Sent when the player already owns the cosmetic. <cosmetic> is replaced by its name. Empty = no message.")
    @Placeholder
    @Colored
    @MultiLine
    val alreadyOwnedMessage: Var<String> = ConstVar("<yellow>You already own <gold><cosmetic></gold>."),

    @Help("Sent when the unlock could not be saved (nothing was granted, it can be retried). <cosmetic> is replaced by its name. Empty = no message.")
    @Placeholder
    @Colored
    @MultiLine
    val failedMessage: Var<String> = ConstVar("<red>Unable to unlock <gold><cosmetic></gold> right now."),
) : ActionEntry {

    override fun ActionTrigger.execute() {
        val definition = cosmetic.get()
        if (definition == null) {
            logger.warn("Action '{}' references no existing cosmetic definition.", id)
            return
        }
        // Read on the calling thread, like the module's other fact readers; only the write goes async.
        val alreadyOwned = CosmeticOwnership.owns(player, definition)
        val unlocked = unlockedMessage.get(player, context)
        val owned = alreadyOwnedMessage.get(player, context)
        val failed = failedMessage.get(player, context)
        Dispatchers.UntickedAsync.launch {
            val outcome = grantOnce(alreadyOwned) {
                CosmeticsPersistenceService.unlockPersisted(player.uniqueId, definition.id)
            }
            val text = when (outcome) {
                CosmeticUnlockOutcome.UNLOCKED -> unlocked
                CosmeticUnlockOutcome.ALREADY_OWNED -> owned
                CosmeticUnlockOutcome.FAILED -> failed
            }
            player.tell(text, definition)
            // A cosmetic just granted may now be drawn on an item the player already carries.
            if (RefreshTriggers.afterUnlock(outcome)) CosmeticItemModelService.requestRefresh(player)
        }
    }

    private fun Player.tell(text: String, definition: CosmeticDefinitionEntry) {
        if (text.isNotBlank()) sendMiniWithResolvers(text, unparsed("cosmetic", definition.label))
    }
}

/**
 * Idempotent grant: an owned cosmetic is never persisted again. [persist] is
 * `CosmeticsPersistenceService.unlockPersisted`: `false` = blank id, missing artifact or failed
 * write, in which case it has already rolled the in-memory unlock back, so [FAILED][CosmeticUnlockOutcome.FAILED]
 * loses nothing and a retry is safe. Concurrent calls are serialized by that service and stay a single record.
 */
internal suspend fun grantOnce(alreadyOwned: Boolean, persist: suspend () -> Boolean): CosmeticUnlockOutcome = when {
    alreadyOwned -> CosmeticUnlockOutcome.ALREADY_OWNED
    persist() -> CosmeticUnlockOutcome.UNLOCKED
    else -> CosmeticUnlockOutcome.FAILED
}

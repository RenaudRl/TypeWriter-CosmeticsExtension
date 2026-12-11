package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.CosmeticsPersistenceService
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import com.typewritermc.engine.paper.entry.matches
import com.typewritermc.engine.paper.utils.sendMiniWithResolvers
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed
import org.bukkit.entity.Player
import java.util.UUID

/** What an equip attempt came to: wear the cosmetic, or refuse with the settings' text (blank = say nothing). */
sealed interface CosmeticEquipOutcome {
    data object Allowed : CosmeticEquipOutcome
    data class Refused(val message: String) : CosmeticEquipOutcome
}

/**
 * The single answer to "does this player own this cosmetic?".
 *
 * Owned = stored unlock OR a non-blank permission the player holds OR a non-empty
 * [CosmeticDefinitionEntry.unlockCriteria] that is entirely met. A blank permission and empty
 * criteria grant nothing: they never mean "free for everyone".
 *
 * Threading: reads the in-memory unlock cache, `Player.hasPermission` and the criteria facts, which
 * is what the module's other fact readers and placeholders already do on their calling thread. Call
 * it from the thread the caller already reads player facts on; it never touches a world or entity.
 */
object CosmeticOwnership {

    fun owns(player: Player, definition: CosmeticDefinitionEntry): Boolean = ownsFrom(
        definition = definition,
        unlocked = CosmeticsPersistenceService.getUnlockedCosmetics(player.uniqueId),
        hasPermission = player::hasPermission,
        criteriaMet = { definition.unlockCriteria.matches(player) },
    )

    /**
     * [owns] for the tracking tick of a worn cosmetic, which asks at every tick: a stored unlock is read each time (a
     * revocation takes effect at once), the permission and the criteria are asked again only every [recheckNanos].
     */
    internal fun ownsAtTick(player: Player, definition: CosmeticDefinitionEntry, verdicts: RecentVerdicts, nowNanos: Long, recheckNanos: Long): Boolean = ownsRechecking(
        definition = definition,
        unlocked = CosmeticsPersistenceService.getUnlockedCosmetics(player.uniqueId),
        playerId = player.uniqueId,
        verdicts = verdicts,
        nowNanos = nowNanos,
        recheckNanos = recheckNanos,
        hasPermission = player::hasPermission,
        criteriaMet = { definition.unlockCriteria.matches(player) },
    )

    /** Pure form of [ownsAtTick], kept free of Bukkit and the engine so it can be tested directly. */
    internal fun ownsRechecking(
        definition: CosmeticDefinitionEntry,
        unlocked: Set<String>,
        playerId: UUID,
        verdicts: RecentVerdicts,
        nowNanos: Long,
        recheckNanos: Long,
        hasPermission: (String) -> Boolean,
        criteriaMet: () -> Boolean,
    ): Boolean {
        if (definition.id in unlocked) return true
        return verdicts.get(playerId, definition.id, nowNanos, recheckNanos) { ownsFrom(definition, unlocked, hasPermission, criteriaMet) }
    }

    /**
     * Equips [definition] for [player] only when they own it; otherwise sends the refusal text of
     * [CosmeticsSettingsEntry.equipRefusedMessage] (`<cosmetic>` = its name) and changes nothing.
     * The equip entry point for any menu or command: they must not call
     * `CosmeticsPersistenceService.equipCosmetic` directly, which does not check ownership.
     * A menu passes `notify = false`: it says the refusal in its own message zone, never in the chat.
     * Returns whether the cosmetic is now equipped.
     */
    fun tryEquip(player: Player, definition: CosmeticDefinitionEntry, notify: Boolean = true): Boolean =
        tryEquip(player, definition, CosmeticsSettingsEntry.read(), notify = notify)

    /** [tryEquip] with the settings and the category key given, so it runs without the Typewriter registry (tests). */
    internal fun tryEquip(
        player: Player,
        definition: CosmeticDefinitionEntry,
        settings: CosmeticsSettingsEntry,
        categoryKey: String = definition.categoryId,
        notify: Boolean = true,
    ): Boolean {
        when (val outcome = equipOutcome(owns(player, definition), settings)) {
            CosmeticEquipOutcome.Allowed -> {
                CosmeticsPersistenceService.equipCosmetic(player, categoryKey, definition.id)
                return true
            }
            is CosmeticEquipOutcome.Refused -> {
                if (notify && outcome.message.isNotBlank()) player.sendMiniWithResolvers(outcome.message, unparsed("cosmetic", definition.label))
                return false
            }
        }
    }

    /** Pure ownership of one definition against a snapshot of the stored unlocks: each tint is its own definition id. */
    internal fun ownsFrom(
        definition: CosmeticDefinitionEntry,
        unlocked: Set<String>,
        hasPermission: (String) -> Boolean,
        criteriaMet: () -> Boolean,
    ): Boolean = decide(
        stored = definition.id in unlocked,
        permission = definition.permission,
        hasPermission = hasPermission,
        hasCriteria = definition.unlockCriteria.isNotEmpty(),
        criteriaMet = criteriaMet,
    )

    /** Pure decision, kept free of Bukkit and the engine so it can be tested directly. */
    internal fun decide(
        stored: Boolean,
        permission: String,
        hasPermission: (String) -> Boolean,
        hasCriteria: Boolean,
        criteriaMet: () -> Boolean,
    ): Boolean = stored ||
        (permission.isNotBlank() && hasPermission(permission)) ||
        (hasCriteria && criteriaMet())

    internal fun equipOutcome(owned: Boolean, settings: CosmeticsSettingsEntry): CosmeticEquipOutcome =
        if (owned) CosmeticEquipOutcome.Allowed else CosmeticEquipOutcome.Refused(settings.equipRefusedMessage)
}

package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.entries.CosmeticUnlockOutcome
import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerItemHeldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerRespawnEvent

/**
 * The decisions "this happened, so refresh these items" of item cosmetics, kept free of schedulers so
 * each trigger can be tested alone. The Bukkit wiring is [ItemRefreshListener].
 *
 * Moving an item between players (drop, death, pickup, trade) is deliberately no trigger: the item keeps
 * its mark and the next holder's refresh decides what that holder sees.
 */
internal object RefreshTriggers {

    /** The player whose items must be refreshed after [event], or null when the event is no trigger. */
    fun playerToRefresh(event: Event): Player? = when (event) {
        is PlayerJoinEvent -> event.player
        is PlayerRespawnEvent -> event.player
        is PlayerChangedWorldEvent -> event.player
        is PlayerArmorChangeEvent -> event.player
        is PlayerItemHeldEvent -> event.player
        is InventoryCloseEvent -> event.player as? Player
        else -> null
    }

    /** An unlock changes what the player owns only when it was really granted. */
    fun afterUnlock(outcome: CosmeticUnlockOutcome): Boolean = outcome == CosmeticUnlockOutcome.UNLOCKED
}

/** What changed between two readings of a player's active cosmetics (category to cosmetic id). */
internal data class ActiveChange(val equipped: Set<String>, val removed: Set<String>) {
    val isEmpty: Boolean get() = equipped.isEmpty() && removed.isEmpty()

    companion object {
        val NONE = ActiveChange(emptySet(), emptySet())

        fun between(previous: Map<String, String>, current: Map<String, String>): ActiveChange {
            val equipped = current.filter { (category, id) -> previous[category] != id }.values.toSet()
            val removed = previous.filter { (category, id) -> current[category] != id }.values.toSet() - equipped
            return ActiveChange(equipped, removed)
        }
    }
}

/**
 * Notices equip and unequip done through the menu, which only writes the persistence cache.
 *
 * A change counts once two consecutive readings agree on it: the cache is replaced as a whole when the
 * data is reloaded, and a reading taken in between must not look like the player removed everything.
 * One tracker per player, used from that player's own scheduler only.
 */
internal class ActiveTracker(initial: Map<String, String>) {
    private var confirmed = initial
    private var pending: Map<String, String>? = null

    fun observe(now: Map<String, String>): ActiveChange {
        if (now == confirmed) {
            pending = null
            return ActiveChange.NONE
        }
        if (now != pending) {
            pending = now
            return ActiveChange.NONE
        }
        val change = ActiveChange.between(confirmed, now)
        confirmed = now
        pending = null
        return change
    }
}

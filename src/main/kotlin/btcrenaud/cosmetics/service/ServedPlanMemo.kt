package btcrenaud.cosmetics.service

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The attached categories served to a player (dependencies met, cap of entities, sorted by priority), kept until one of
 * what they were worked out from changes: the map of the active cosmetics, the ones that may still be drawn, whether the
 * player is drawn at all (alive, visible, not flying), the cap, and the verdicts of the dependencies that read a worn
 * item. The tracking task asks at every tick; the answer used to be sorted and rebuilt each time though nothing moved.
 * Each player's entry is read and written on his own thread.
 */
internal class ServedPlanMemo {
    private class Entry(
        val active: Map<String, String>,
        val renderable: Map<String, String>,
        val drawn: Boolean,
        val cap: Int,
        val wornVerdicts: Long,
        val served: Map<String, String>,
    )

    private val entries = ConcurrentHashMap<UUID, Entry>()

    /** The plan kept for [playerId] if it was worked out from exactly these inputs, else null. Allocates nothing. */
    fun cached(playerId: UUID, active: Map<String, String>, renderable: Map<String, String>, drawn: Boolean, cap: Int, wornVerdicts: Long): Map<String, String>? {
        val entry = entries[playerId] ?: return null
        val same = entry.drawn == drawn && entry.cap == cap && entry.wornVerdicts == wornVerdicts && entry.active == active && entry.renderable == renderable
        return if (same) entry.served else null
    }

    /** Keeps [served] as the plan of [playerId] for these inputs; the maps are copied, as the caller goes on mutating or replacing its own. */
    fun store(playerId: UUID, active: Map<String, String>, renderable: Map<String, String>, drawn: Boolean, cap: Int, wornVerdicts: Long, served: Map<String, String>) {
        entries[playerId] = Entry(active.toMap(), renderable.toMap(), drawn, cap, wornVerdicts, served)
    }

    fun forget(playerId: UUID) {
        entries.remove(playerId)
    }

    fun clear() = entries.clear()
}
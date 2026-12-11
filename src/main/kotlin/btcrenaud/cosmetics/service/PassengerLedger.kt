package btcrenaud.cosmetics.service

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Who rides an entity on one viewer's client, per source. A client keeps one passenger list per vehicle and every
 * SetPassengers packet replaces it, whoever sends it: two systems that mount their own displays on the same entity
 * (the attached cosmetics and the nameplate both ride the player) erase each other unless each sends the union of what
 * everybody claimed. [claim] records a source's ids and answers with that union, which is what the caller must send.
 *
 * The ledger is the single owner of the claims; it sends nothing. It is shared by [shared] across the extensions that
 * mount on players; a source is any stable name, and an empty claim withdraws it.
 */
class PassengerLedger {
    private data class Seat(val viewerId: UUID, val vehicleEntityId: Int)

    private val claims = ConcurrentHashMap<Seat, Map<String, IntArray>>()

    /** Sets what [source] makes ride [vehicleEntityId] for [viewerId] (empty = withdraws it), and returns the ids of every source, to send as the whole list. */
    fun claim(viewerId: UUID, vehicleEntityId: Int, source: String, passengerIds: IntArray): IntArray {
        val own = passengerIds.clone()
        val merged = claims.compute(Seat(viewerId, vehicleEntityId)) { _, current ->
            val next = (current ?: emptyMap()).toMutableMap()
            if (own.isEmpty()) next.remove(source) else next[source] = own
            next.takeIf { it.isNotEmpty() }
        }
        return union(merged)
    }

    /**
     * [claim], then sends later: [enqueue] puts [send] on the queue that every packet to this viewer goes through (the
     * viewer's entity scheduler), and [send] gets the union of the moment it runs, not of the moment of the call. A
     * system whose own packet was queued earlier with an older list therefore cannot be the last word.
     */
    fun claimThenSend(
        viewerId: UUID,
        vehicleEntityId: Int,
        source: String,
        passengerIds: IntArray,
        enqueue: (Runnable) -> Unit,
        send: (IntArray) -> Unit,
    ) {
        claim(viewerId, vehicleEntityId, source, passengerIds)
        enqueue { send(passengersOf(viewerId, vehicleEntityId)) }
    }

    /** Withdraws [source] and returns what still rides [vehicleEntityId]: an empty list means the vehicle can be emptied. */
    fun release(viewerId: UUID, vehicleEntityId: Int, source: String): IntArray = claim(viewerId, vehicleEntityId, source, IntArray(0))

    /** What every source makes ride [vehicleEntityId] for [viewerId]. */
    fun passengersOf(viewerId: UUID, vehicleEntityId: Int): IntArray = union(claims[Seat(viewerId, vehicleEntityId)])

    /** Drops every claim made for [viewerId], when the viewer leaves. */
    fun forget(viewerId: UUID) {
        claims.keys.removeIf { it.viewerId == viewerId }
    }

    // Sorted by source so that the order does not depend on who claimed first: two clients of the same union get the same packet.
    private fun union(bySource: Map<String, IntArray>?): IntArray =
        bySource?.toSortedMap()?.values?.flatMap(IntArray::toList)?.distinct()?.toIntArray() ?: IntArray(0)

    companion object {
        /** The ledger the extensions share: the cosmetics and the nameplates claim on it. */
        val shared = PassengerLedger()
    }
}

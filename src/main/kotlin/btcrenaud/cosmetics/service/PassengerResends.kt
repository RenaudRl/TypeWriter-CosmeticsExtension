package btcrenaud.cosmetics.service

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The passenger list the cosmetics last sent to each viewer for each vehicle. A list is sent again only when it
 * changed, or once [refreshNanos] went by: a client also loses its list when the server sends it the vehicle or the
 * riders again (owner back in view, models respawned to it), which nothing here can see.
 */
internal class PassengerResends(private val refreshNanos: Long) {
    private data class Seat(val viewerId: UUID, val vehicleEntityId: Int)
    private class Sent(val passengerIds: List<Int>, val atNanos: Long)

    private val sent = ConcurrentHashMap<Seat, Sent>()

    /** Whether [passengerIds] must be sent to [viewerId] for [vehicleEntityId] at [nowNanos]; a true answer records the send. */
    fun shouldSend(viewerId: UUID, vehicleEntityId: Int, passengerIds: IntArray, nowNanos: Long): Boolean {
        val seat = Seat(viewerId, vehicleEntityId)
        val list = passengerIds.toList()
        val last = sent[seat]
        if (last != null && last.passengerIds == list && nowNanos - last.atNanos < refreshNanos) return false
        sent[seat] = Sent(list, nowNanos)
        return true
    }

    fun forget(viewerId: UUID) {
        sent.keys.removeIf { it.viewerId == viewerId }
    }

    fun clear() = sent.clear()
}

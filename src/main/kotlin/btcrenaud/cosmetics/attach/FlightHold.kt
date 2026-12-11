package btcrenaud.cosmetics.attach

/**
 * Whether the attached cosmetics of one player are held back because he flies (gliding with elytra, or creative flight):
 * they leave when the flight starts and come back [returnDelayTicks] after he is down. A jump or a fall is not a flight.
 *
 * One instance per player, read and written only by the player's own tracking task (his entity scheduler).
 */
internal class FlightHold {
    private var lastFlightTick: Long? = null

    /**
     * Whether the cosmetics stay hidden at [tick] (the player's own tick counter): while [inFlight], and for fewer than
     * [returnDelayTicks] ticks after the last tick spent in flight.
     */
    fun holds(inFlight: Boolean, tick: Long, returnDelayTicks: Int): Boolean {
        if (inFlight) {
            lastFlightTick = tick
            return true
        }
        val last = lastFlightTick ?: return false
        val sinceFlight = tick - last
        // A tick counter that went back (respawn) or a delay that is over: the flight is forgotten.
        if (sinceFlight < 0 || sinceFlight >= returnDelayTicks) {
            lastFlightTick = null
            return false
        }
        return true
    }
}

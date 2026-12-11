package btcrenaud.cosmetics.service

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Why a pass of the sync of one viewer runs. */
internal enum class SyncReason {
    /** What the viewer is shown changed, or something asked for a pass: [ViewerSyncGate.markDirty], a first look. */
    CHANGED,

    /** Nothing changed for the whole safety-net period: the pass goes on as a check, and sends the passenger lists again. */
    SAFETY_NET,
}

/**
 * Decides, at each tick of a viewer, whether its sync (new entities, passenger lists) must run. The
 * sync used to run every 250 ms whatever happened and, in 99 % of the passes, found nothing to do. It now takes two
 * steps. [check] says, from a version counter of the registry of sessions and a clock, whether the
 * [fingerprint][ViewerFingerprint] of what the viewer is shown is worth computing: the registry changed, the viewers
 * [markDirty] asked for it (the client started tracking an owner, so it lost the passenger list), the viewer may have
 * crossed the radius (one look per recheck period), or the safety net is due. [admit] then compares the fingerprint and
 * lets a pass through when it changed. The minimum interval only holds back what the registry did not announce: a change
 * seen under the same version is a viewer crossing the radius, and owners at the edge of the radius must not make entities
 * appear and disappear every tick; such a change refused by the interval is kept and passes as soon as it allows. A change
 * of the registry (an equipped or removed cosmetic, a return from flight) and an urgent request
 * pass at once.
 *
 * The clock of the safety net only moves when a pass is let through. Both run on the viewer's own thread; [markDirty] may
 * be called from any thread.
 */
internal class ViewerSyncGate {
    private class State(
        val fingerprint: Long,
        /** When the last pass ran. */
        val atNanos: Long,
        /** A change or a request waits for a pass (it was asked for, or refused by the minimum interval). */
        val dirty: Boolean,
        /** The request is urgent: the pass does not wait for the minimum interval. */
        val urgent: Boolean,
        /** The version of the registry the fingerprint was last looked at under, and when. */
        val version: Long,
        val checkedAtNanos: Long,
    )

    private val states = ConcurrentHashMap<UUID, State>()

    /**
     * Whether the fingerprint of [viewerId] must be computed and given to [admit] at [nowNanos]. Allocates nothing: it is
     * asked at every tick of every viewer, while the fingerprint walks every session of the server.
     */
    fun check(viewerId: UUID, version: Long, nowNanos: Long, recheckNanos: Long, safetyNetNanos: Long, minIntervalNanos: Long): Boolean {
        val state = states[viewerId] ?: return true
        if (state.urgent) return true
        if (state.dirty) return nowNanos - state.atNanos >= minIntervalNanos
        return state.version != version || nowNanos - state.checkedAtNanos >= recheckNanos || nowNanos - state.atNanos >= safetyNetNanos
    }

    /** The reason the sync of [viewerId] runs at [nowNanos], or null when it has nothing to do. A non-null answer records the pass. */
    fun admit(viewerId: UUID, fingerprint: Long, version: Long, nowNanos: Long, safetyNetNanos: Long, minIntervalNanos: Long): SyncReason? {
        var reason: SyncReason? = null
        states.compute(viewerId) { _, previous ->
            if (previous == null) {
                reason = SyncReason.CHANGED
                return@compute State(fingerprint, nowNanos, dirty = false, urgent = false, version, nowNanos)
            }
            val changed = previous.dirty || previous.fingerprint != fingerprint
            val announced = previous.urgent || previous.version != version
            reason = when {
                changed && (announced || nowNanos - previous.atNanos >= minIntervalNanos) -> SyncReason.CHANGED
                changed -> null
                nowNanos - previous.atNanos >= safetyNetNanos -> SyncReason.SAFETY_NET
                else -> null
            }
            when {
                reason != null -> State(fingerprint, nowNanos, dirty = false, urgent = false, version, nowNanos)
                changed -> State(previous.fingerprint, previous.atNanos, dirty = true, urgent = false, version, nowNanos)
                else -> State(previous.fingerprint, previous.atNanos, dirty = false, urgent = false, version, nowNanos)
            }
        }
        return reason
    }

    /**
     * Makes the next [admit] of [viewerId] let a pass through: at once when [urgent] (a client that lost a passenger list),
     * else once the minimum interval allows it (a pass that failed and is tried again).
     */
    fun markDirty(viewerId: UUID, urgent: Boolean = true) {
        states.computeIfPresent(viewerId) { _, state ->
            State(state.fingerprint, state.atNanos, dirty = true, urgent = urgent || state.urgent, state.version, state.checkedAtNanos)
        }
    }

    fun forget(viewerId: UUID) {
        states.remove(viewerId)
    }

    fun clear() = states.clear()
}

/**
 * A number that changes when the set of entities a viewer is shown changes: it sums a mix of each entity id with the
 * generation of its tracker (a rebuilt tracker has new displays to mount). The sum does not depend on the order,
 * allocates nothing, and is only the trigger: a collision (about one in 2^64) is caught by the safety net.
 */
internal class ViewerFingerprint {
    var value: Long = 0
        private set

    fun add(entityId: Int, trackerGeneration: Int) {
        value += mix((entityId.toLong() shl 32) or (trackerGeneration.toLong() and 0xFFFFFFFFL))
    }

    // The finalizer of SplitMix64: spreads neighbouring ids so that two different sets do not add up to the same number.
    private fun mix(seed: Long): Long {
        var z = seed + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}

package btcrenaud.cosmetics.attach

import btcrenaud.cosmetics.entries.AttachMode

/** Whether the entities of [this] mode are moved by teleportation each tracking tick. BONE entities ride the player and stay where the client puts them, unless they cannot ride (see [AttachEntityFactory.rideOwner]). */
internal val AttachMode.teleports: Boolean
    get() = when (this) {
        AttachMode.NONE, AttachMode.BONE -> false
        AttachMode.ORBIT, AttachMode.FLOAT, AttachMode.FOLLOW -> true
    }

/** How many entities a category needs. */
internal object AttachPlan {
    /** What a category counts for against the cap of attached entities: its one model. */
    const val COST = 1

    /**
     * Every how many ticks the models of [mode] are sent a position: [orbitEveryTicks] for ORBIT, [floatEveryTicks] for
     * FLOAT, [followEveryTicks] for FOLLOW (a spring that sends only when it moves), every tick for BONE (a passenger,
     * or held up: the client moves it).
     */
    fun sendEveryTicks(mode: AttachMode, orbitEveryTicks: Int, floatEveryTicks: Int, followEveryTicks: Int): Int = when (mode) {
        AttachMode.ORBIT -> orbitEveryTicks
        AttachMode.FLOAT -> floatEveryTicks
        AttachMode.FOLLOW -> followEveryTicks
        AttachMode.NONE, AttachMode.BONE -> 1
    }.coerceIn(AttachBounds.SEND_EVERY_TICKS)

    /** Whether the model of [mode] must never play its walk animation: it is sent a position every few ticks, so walk would flap with idle (see the model contract). */
    fun holdsIdle(mode: AttachMode): Boolean = mode == AttachMode.ORBIT || mode == AttachMode.FLOAT
}

/**
 * The display properties an attached model needs, before they are turned into the properties of the entity extension.
 * A scale of 1 and a null translation mean "leave the entity definition alone".
 *
 * [teleportTicks] is the teleport duration of the display (`teleport_duration`, the interpolation of the position and
 * rotation a teleport packet gives, not the `interpolation_duration` of the transformation that BetterModel animates
 * with): the client glides over that many ticks to each new position, which is the interval between two sends, so a
 * model moves smoothly between them. 0 = no smoothing.
 */
internal data class AttachStyle(
    val scale: Double,
    val translation: Vec3?,
    val teleportTicks: Int,
    /** The period of the tracking task, kept for a BONE model that turns out not to ride its owner (see [heldUp]). */
    val trackingTicks: Int = teleportTicks,
) {
    /**
     * The style of a BONE model that cannot ride: it is teleported like the other modes, to a position that already
     * holds the offset, so it has no translation and glides over the tracking period.
     */
    fun heldUp() = copy(translation = null, teleportTicks = trackingTicks)

    /**
     * The style of an ORBIT or FLOAT model that rides its owner: its offset, given from his feet, becomes a translation
     * from the top of his head, where the client puts a passenger, and it is never teleported.
     */
    fun riding(offset: Vec3) =
        copy(translation = Vec3(offset.x, offset.y - PlayerPose.STANDING_HEIGHT, offset.z).takeUnless { it.isZero }, teleportTicks = 0)

    companion object {
        /** BONE keeps the offset as a display translation, since the client places a passenger and the pose is not teleported. */
        fun of(mode: AttachMode, settings: AttachSettings, trackingPeriodTicks: Int, sendEveryTicks: Int = 1): AttachStyle {
            val tracking = trackingPeriodTicks.coerceAtLeast(1)
            // The task that sends runs every [tracking] ticks, so a send "every N ticks" really comes every N rounded up to a multiple of it.
            val sendInterval = Math.ceilDiv(sendEveryTicks.coerceAtLeast(1), tracking) * tracking
            return AttachStyle(
                scale = settings.scale,
                translation = settings.offset.takeIf { mode == AttachMode.BONE && !it.isZero },
                teleportTicks = if (mode.teleports) sendInterval else 0,
                trackingTicks = tracking,
            )
        }
    }
}

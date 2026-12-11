package btcrenaud.cosmetics.attach

import btcrenaud.cosmetics.entries.AttachMode
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where the player is: feet position and yaws in degrees (vanilla: yaw 0 faces +Z, yaw 90 faces -X).
 *
 * [headYaw] is where the player looks, which the body follows with a lag of up to 75 degrees: ORBIT and FOLLOW take it as
 * their frame, so what they draw stays beside the camera instead of crossing it. [height] is the height of the player's
 * bounding box in its present pose (it shrinks when sneaking): the point where the passengers of the player ride.
 */
internal data class PlayerPose(
    val x: Double,
    val y: Double,
    val z: Double,
    val bodyYaw: Float,
    val headYaw: Float = bodyYaw,
    val height: Double = STANDING_HEIGHT,
) {
    companion object {
        /** The height of a standing player: a property of the player model, not a gameplay value. */
        const val STANDING_HEIGHT = 1.8
    }
}

/** Where one attached entity goes, and the yaw it takes. */
internal data class AttachPoint(val x: Double, val y: Double, val z: Double, val yaw: Float)

/**
 * A FOLLOW companion: where it [point] stands, whether it is [walking] (it goes on until it reaches its resting place),
 * and its [velocity] in blocks per tick, which the walk builds up and wears down gradually.
 */
internal data class FollowState(val point: AttachPoint, val walking: Boolean = false, val velocity: Vec3 = Vec3.ZERO)

/**
 * The pose of every attach mode: a pure function of the player, the tick and the element index, so the
 * invariants hold whatever the server does. The player's frame is the vanilla local one (`^left ^up ^forward`).
 */
internal object AttachPose {
    /**
     * The pose of model [index] of a category at [tick] (every mode has one model since ORBIT became a single model; the
     * parameter stays so that the callers of the other branches keep their shape). [AttachMode.NONE] is not an attach mode: it answers with the
     * player's own position so a caller that asks anyway never gets a stray point.
     *
     * ORBIT and FLOAT are a fixed point of the player: the sway of FLOAT and the turning of ORBIT are animations of their
     * models, played by the client, so the pose depends on neither the tick nor the player's yaw and a player who stands
     * still (or only looks around) makes the dedup of positions drop every update.
     *
     * [selfMoved]: the model has no animation of its own (a plain item), so the server turns ORBIT round that point by
     * [AttachSettings.orbitRadius] and sways FLOAT by [AttachSettings.bobAmplitude], as a function of [tick].
     */
    fun at(
        mode: AttachMode,
        settings: AttachSettings,
        player: PlayerPose,
        tick: Long,
        index: Int,
        selfMoved: Boolean = false,
    ): AttachPoint = when (mode) {
        AttachMode.NONE -> AttachPoint(player.x, player.y, player.z, player.bodyYaw)
        AttachMode.BONE -> inFrame(player, settings.boneTurn.yaw(player.headYaw, player.bodyYaw), settings.offset)
        // The centre of the orbit: the offset is in the frame of the look, but the model keeps a fixed yaw, so a turn of the head sends nothing when the offset is on the player's axis.
        AttachMode.ORBIT -> inFrame(player, player.headYaw, settings.offset).copy(yaw = FIXED_YAW).let { if (selfMoved) orbited(it, settings, tick) else it }
        AttachMode.FOLLOW -> followRest(settings, player)
        AttachMode.FLOAT -> AttachPoint(
            player.x + settings.offset.x,
            player.y + settings.offset.y,
            player.z + settings.offset.z,
            FIXED_YAW,
        ).let { if (selfMoved) it.raised(bob(settings, tick)) else it }
    }

    /** [centre] moved onto its circle at [tick], facing along the circle. */
    private fun orbited(centre: AttachPoint, settings: AttachSettings, tick: Long): AttachPoint {
        val angle = 2 * PI * Math.floorMod(tick, settings.orbitPeriodTicks.toLong()) / settings.orbitPeriodTicks
        return centre.copy(
            x = centre.x + settings.orbitRadius * cos(angle),
            z = centre.z + settings.orbitRadius * sin(angle),
            yaw = Math.toDegrees(angle).toFloat(),
        )
    }

    /**
     * [local] (X left, Y up, Z forward) turned into world axes by [yaw] degrees. The particles of an attached category
     * take the yaw of their model, so a chimney stays behind it whichever way it turns.
     */
    fun rotated(yaw: Float, local: Vec3): Vec3 {
        val radians = Math.toRadians(yaw.toDouble())
        val sin = sin(radians)
        val cos = cos(radians)
        return Vec3(local.x * cos - local.z * sin, local.y, local.x * sin + local.z * cos)
    }

    /**
     * Where a FOLLOW companion rests beside the player: [AttachSettings.followSide] to the right and
     * [AttachSettings.followAhead] ahead, in the frame of where the player looks, at the height of the player's feet
     * (the terrain is not read), moved by the category offset.
     */
    fun followRest(settings: AttachSettings, player: PlayerPose): AttachPoint = inFrame(
        player,
        player.headYaw,
        // The local frame's x points left, so the side to the right is its opposite.
        Vec3(settings.offset.x - settings.followSide, settings.offset.y, settings.offset.z + settings.followAhead),
    )

    /**
     * The next state of a FOLLOW companion, the one mode with a state: [previous] is what it was [elapsedTicks] ticks ago
     * (the period of the task that calls), or null when it has none yet (a spawn, a new world), which places it at rest.
     *
     * It stays exactly where it is, whatever the player does on the spot, while it is farther than
     * [AttachSettings.followMinDistance] and no farther than [AttachSettings.followComfortRadius] from the player. Out of
     * that zone it starts to walk, and it goes on until it reaches its resting place, which moves with the player: a
     * player who keeps running is followed without a stop. The walk is a critically damped spring toward the resting
     * place ([AttachSettings.followSmoothTicks]): it builds up speed and wears it down gradually, never faster than
     * [AttachSettings.followMaxSpeed] blocks per tick, looking the way it moves. Farther from its resting place than
     * [AttachSettings.followTeleportDistance] it is put there at once.
     */
    fun follow(settings: AttachSettings, player: PlayerPose, previous: FollowState?, elapsedTicks: Int = 1): FollowState {
        val rest = followRest(settings, player)
        if (previous == null) return FollowState(rest)
        val here = previous.point
        val away = distance(here.x, here.y, here.z, player.x, player.y + settings.offset.y, player.z)
        if (!previous.walking && away in settings.followMinDistance..settings.followComfortRadius) return previous
        if (distance(here.x, here.y, here.z, rest.x, rest.y, rest.z) > settings.followTeleportDistance) return FollowState(rest)
        return glide(settings, previous, rest, elapsedTicks.coerceAtLeast(1))
    }

    // One step of the spring: the exact motion of a critically damped spring over [ticks] ticks, so it does not depend on how often the rig ticks.
    private fun glide(settings: AttachSettings, previous: FollowState, rest: AttachPoint, ticks: Int): FollowState {
        val here = previous.point
        val omega = 2.0 / settings.followSmoothTicks
        val decay = exp(-omega * ticks)
        val velocity = previous.velocity
        // Where the companion is, seen from its resting place, and the speed it would need to cover that in a spring's time.
        val fromRest = Vec3(here.x - rest.x, here.y - rest.y, here.z - rest.z)
        val carried = Vec3(
            (velocity.x + omega * fromRest.x) * ticks,
            (velocity.y + omega * fromRest.y) * ticks,
            (velocity.z + omega * fromRest.z) * ticks,
        )
        val nextX = rest.x + (fromRest.x + carried.x) * decay
        val nextY = rest.y + (fromRest.y + carried.y) * decay
        val nextZ = rest.z + (fromRest.z + carried.z) * decay
        val nextVelocity = Vec3(
            (velocity.x - omega * carried.x) * decay,
            (velocity.y - omega * carried.y) * decay,
            (velocity.z - omega * carried.z) * decay,
        )

        val reach = settings.followMaxSpeed * ticks
        val stepX = nextX - here.x
        val stepY = nextY - here.y
        val stepZ = nextZ - here.z
        val step = sqrt(stepX * stepX + stepY * stepY + stepZ * stepZ)
        val shrink = if (step > reach) reach / step else 1.0
        val moved = AttachPoint(
            here.x + stepX * shrink,
            here.y + stepY * shrink,
            here.z + stepZ * shrink,
            if (hypot(stepX, stepZ) > MIN_WALK_DISTANCE) Math.toDegrees(atan2(-stepX, stepZ)).toFloat() else here.yaw,
        )
        if (distance(moved.x, moved.y, moved.z, rest.x, rest.y, rest.z) < ARRIVAL_DISTANCE) return FollowState(rest.copy(yaw = moved.yaw))
        return FollowState(moved, walking = true, velocity = Vec3(nextVelocity.x * shrink, nextVelocity.y * shrink, nextVelocity.z * shrink))
    }

    private fun distance(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double) =
        sqrt((ax - bx) * (ax - bx) + (ay - by) * (ay - by) + (az - bz) * (az - bz))

    // Below this horizontal distance a companion has nothing to look at: it keeps its yaw instead of spinning on rounding noise.
    private const val MIN_WALK_DISTANCE = 1e-6

    // Closer than this to its resting place a companion is there: the spring only approaches it, it never quite arrives.
    // 0.05 block is under a model pixel (1/16 = 0.0625), so snapping from there is not visible, and it is far above the
    // 1e-6 of MIN_WALK_DISTANCE, so the companion stops in a bounded time instead of creeping for ever (and gets back
    // BetterModel's idle animation, which only plays while no position arrives). A protocol tolerance, not gameplay.
    private const val ARRIVAL_DISTANCE = 0.05

    // ORBIT and FLOAT never take the player's yaw, so a turning player cannot make them swing nor cost a packet.
    private const val FIXED_YAW = 0f

    private fun AttachPoint.raised(height: Double) = copy(y = y + height)

    private fun inFrame(player: PlayerPose, yaw: Float, local: Vec3): AttachPoint {
        val world = rotated(yaw, local)
        return AttachPoint(x = player.x + world.x, y = player.y + world.y, z = player.z + world.z, yaw = yaw)
    }

    private fun bob(settings: AttachSettings, tick: Long): Double =
        settings.bobAmplitude * sin(2 * PI * Math.floorMod(tick, settings.bobPeriodTicks.toLong()) / settings.bobPeriodTicks)
}

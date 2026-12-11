package btcrenaud.cosmetics.attach

import btcrenaud.cosmetics.entries.AttachDependencyKind
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.AttachModelSource
import btcrenaud.cosmetics.entries.BoneTurn
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry

/** The bounds of the attach settings. The editor annotations of the entries repeat them as Int, so the lower bound of a fractional range is floored there. */
internal object AttachBounds {
    val OFFSET = -3.0..3.0
    val SCALE = 0.1..4.0
    val BOB_AMPLITUDE = 0.0..1.0
    val BOB_PERIOD_TICKS = 10..400
    val ORBIT_RADIUS = 0.0..3.0
    val ORBIT_PERIOD_TICKS = 10..400
    val FOLLOW_AHEAD = -3.0..3.0
    val FOLLOW_SIDE = -3.0..3.0
    val FOLLOW_COMFORT_RADIUS = 1.0..8.0
    val FOLLOW_MIN_DISTANCE = 0.0..3.0
    val FOLLOW_MAX_SPEED = 0.05..2.0
    val FOLLOW_SMOOTH_TICKS = 1.0..40.0
    val FOLLOW_TELEPORT_DISTANCE = 4.0..48.0
    val MAX_ATTACHED_ENTITIES = 1..32
    val VIEW_RADIUS = 16..128
    val SEND_EVERY_TICKS = 1..20
    val VIEWER_SYNC_SAFETY_NET_TICKS = 20..1200
    val OWNERSHIP_RECHECK_TICKS = 1..200
    val VIEWER_SYNC_MIN_INTERVAL_TICKS = 1..40
    val VIEW_HYSTERESIS = 0..16
    val FOLLOW_MIN_MOVE_MILLIBLOCKS = 0..500
    val FOLLOW_MIN_TURN_DEGREES = 0..45
    val JUMP_DISTANCE = 2..64

}

/** A point or a vector of the world or of the player's local frame. */
internal data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)

    val isZero: Boolean get() = x == 0.0 && y == 0.0 && z == 0.0

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
    }
}

/**
 * The tunables of an attached category, read once from its entry and brought inside the bounds of [AttachBounds]:
 * a page written by hand may hold any number, the editor annotations only guard the editor.
 */
internal data class AttachSettings(
    val offset: Vec3,
    val scale: Double,
    val bobAmplitude: Double,
    val bobPeriodTicks: Int,
    val followAhead: Double,
    val followSide: Double,
    val followComfortRadius: Double,
    val followMinDistance: Double,
    val followMaxSpeed: Double,
    val followSmoothTicks: Double,
    val followTeleportDistance: Double,
    val orbitRadius: Double = 0.8,
    val orbitPeriodTicks: Int = 80,
    val boneTurn: BoneTurn = BoneTurn.HEAD,
) {
    companion object {
        fun of(category: CosmeticCategoryEntry) = AttachSettings(
            offset = Vec3(
                category.offsetX.coerceIn(AttachBounds.OFFSET),
                category.offsetY.coerceIn(AttachBounds.OFFSET),
                category.offsetZ.coerceIn(AttachBounds.OFFSET),
            ),
            scale = category.scale.coerceIn(AttachBounds.SCALE),
            bobAmplitude = category.bobAmplitude.coerceIn(AttachBounds.BOB_AMPLITUDE),
            bobPeriodTicks = category.bobPeriodTicks.coerceIn(AttachBounds.BOB_PERIOD_TICKS),
            followAhead = category.followAhead.coerceIn(AttachBounds.FOLLOW_AHEAD),
            followSide = category.followSide.coerceIn(AttachBounds.FOLLOW_SIDE),
            followComfortRadius = category.followComfortRadius.coerceIn(AttachBounds.FOLLOW_COMFORT_RADIUS),
            followMinDistance = category.followMinDistance.coerceIn(AttachBounds.FOLLOW_MIN_DISTANCE),
            followMaxSpeed = category.followMaxSpeed.coerceIn(AttachBounds.FOLLOW_MAX_SPEED),
            followSmoothTicks = category.followSmoothTicks.coerceIn(AttachBounds.FOLLOW_SMOOTH_TICKS),
            followTeleportDistance = category.followTeleportDistance.coerceIn(AttachBounds.FOLLOW_TELEPORT_DISTANCE),
            orbitRadius = category.orbitRadius.coerceIn(AttachBounds.ORBIT_RADIUS),
            orbitPeriodTicks = category.orbitPeriodTicks.coerceIn(AttachBounds.ORBIT_PERIOD_TICKS),
            boneTurn = category.boneTurn,
        )
    }
}

/** Why an attached category is refused at load. */
internal enum class AttachProblem {
    /** ORBIT, FLOAT and FOLLOW place a model: without one there is nothing to place. */
    MODEL_REQUIRED,

    /** A COSMETIC dependency on the category itself could never be met. */
    DEPENDS_ON_ITSELF,

    /** A COSMETIC dependency that designates no category. */
    NO_DEPENDENCY_TARGET,
}

/** The problem that makes this category unusable, or null. A NONE category keeps the historical behaviour and is never refused. */
internal fun CosmeticCategoryEntry.attachProblem(): AttachProblem? = when {
    attachMode == AttachMode.NONE -> null
    attachMode != AttachMode.BONE && modelSource == AttachModelSource.NONE -> AttachProblem.MODEL_REQUIRED
    dependency == AttachDependencyKind.COSMETIC && dependencyCategory.id.isBlank() -> AttachProblem.NO_DEPENDENCY_TARGET
    dependency == AttachDependencyKind.COSMETIC && dependencyCategory.id == key -> AttachProblem.DEPENDS_ON_ITSELF
    else -> null
}

/** The developer log line that names the refused category and what is wrong with it. */
internal fun CosmeticCategoryEntry.attachProblemMessage(problem: AttachProblem): String {
    val reason = when (problem) {
        AttachProblem.MODEL_REQUIRED -> "attachMode $attachMode needs a model but modelSource is $modelSource"
        AttachProblem.DEPENDS_ON_ITSELF -> "its COSMETIC dependency designates the category itself"
        AttachProblem.NO_DEPENDENCY_TARGET -> "its COSMETIC dependency designates no category"
    }
    return "[Cosmetics] Category '$key' ($name) is refused: $reason. Its cosmetics are not drawn."
}

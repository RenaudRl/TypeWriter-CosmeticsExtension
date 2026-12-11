package btcrenaud.cosmetics.attach

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Which positions of a moving model are worth sending: a FOLLOW companion that creeps by less than [minMove] blocks and
 * [minTurn] degrees is left where it was sent (the difference is measured from the last position sent, so small steps add
 * up and are sent once they matter), and a model that moved more than [jumpDistance] blocks since the last position sent is
 * placed there instead of gliding across the gap. The defaults filter nothing.
 */
internal data class SendFilter(
    val minMove: Double = 0.0,
    val minTurn: Double = 0.0,
    val jumpDistance: Double = Double.MAX_VALUE,
) {
    /** Whether [next] is so close to [sent], in place and in yaw, that sending it would change nothing the player can see. */
    fun isNegligible(sent: AttachPoint, next: AttachPoint): Boolean =
        distance(sent, next) <= minMove && abs(yawGap(sent.yaw, next.yaw)) <= minTurn

    /** Whether going from [sent] to [next] is a jump, which the display must not glide over. */
    fun isJump(sent: AttachPoint, next: AttachPoint): Boolean = distance(sent, next) > jumpDistance

    private fun distance(a: AttachPoint, b: AttachPoint): Double {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    private fun yawGap(from: Float, to: Float): Double = (((to - from + 180.0) % 360.0 + 360.0) % 360.0) - 180.0

    companion object {
        /** The filter of the editor values: the minimum move in thousandths of a block, the minimum turn in degrees and the jump in blocks, each brought inside its bounds. */
        fun of(minMoveMilliblocks: Int, minTurnDegrees: Int, jumpBlocks: Int) = SendFilter(
            minMove = minMoveMilliblocks.coerceIn(AttachBounds.FOLLOW_MIN_MOVE_MILLIBLOCKS) / 1000.0,
            minTurn = minTurnDegrees.coerceIn(AttachBounds.FOLLOW_MIN_TURN_DEGREES).toDouble(),
            jumpDistance = jumpBlocks.coerceIn(AttachBounds.JUMP_DISTANCE).toDouble(),
        )
    }
}
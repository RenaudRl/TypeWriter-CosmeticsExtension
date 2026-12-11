package btcrenaud.cosmetics.modelengine

/** Where a ModelEngine model is drawn: the place and body yaw its dummy is given. */
internal data class GlidePoint(val x: Double, val y: Double, val z: Double, val yaw: Float)

/**
 * The glide a display entity does on the client over its teleport duration, done on the server for a ModelEngine model.
 * ModelEngine draws its bones as passengers of an area_effect_cloud that it moves by position packets, which the client
 * takes at once: a model sent a position every N ticks would be drawn in N-tick jumps. Here the dummy is moved a share
 * of the way left at each tick instead, so ModelEngine sends a small step every tick.
 */
internal data class Glide(val at: GlidePoint, val target: GlidePoint, val ticksLeft: Int) {
    val isMoving: Boolean get() = ticksLeft > 0

    /** Glides from where the model is drawn now to [target] over [ticks] ticks; 0 places it there at once. */
    fun toward(target: GlidePoint, ticks: Int): Glide =
        if (ticks <= 0) at(target) else Glide(at, target, ticks)

    /** Where the model is drawn [elapsedTicks] ticks later. */
    fun step(elapsedTicks: Int): Glide {
        if (!isMoving) return this
        if (elapsedTicks >= ticksLeft) return at(target)
        val share = elapsedTicks.coerceAtLeast(0).toDouble() / ticksLeft
        val next = GlidePoint(
            x = at.x + (target.x - at.x) * share,
            y = at.y + (target.y - at.y) * share,
            z = at.z + (target.z - at.z) * share,
            yaw = (at.yaw + shortestTurn(at.yaw, target.yaw) * share).toFloat(),
        )
        return Glide(next, target, ticksLeft - elapsedTicks)
    }

    companion object {
        private const val FULL_TURN = 360.0
        private const val HALF_TURN = 180.0

        /** A model at rest at [point]. */
        fun at(point: GlidePoint) = Glide(point, point, 0)

        // The signed turn in (-180, 180] from [from] to [to], so a model facing back does not spin the long way round.
        private fun shortestTurn(from: Float, to: Float): Double {
            val turn = (to - from).toDouble().mod(FULL_TURN)
            return if (turn > HALF_TURN) turn - FULL_TURN else turn
        }
    }
}

package btcrenaud.cosmetics.attach

/**
 * How one particle spawn of a cosmetic is sent: [emissions] calls, each of [packetCount] particles with [spread] as the
 * offset argument of the particle packet. With a count of 0 the packet carries a direction instead of a spread: the
 * client then spawns one particle that moves along [spread] times the particle speed.
 */
internal data class ParticleBurst(val emissions: Int, val packetCount: Int, val spread: Vec3)

internal object ParticleEmission {
    /**
     * The burst for a particle of [count] with a [direction] (zero = none). Without a direction the particles are sent
     * together with no spread, which for a vanilla particle means no velocity: a smoke puff hangs where it is spawned.
     * With one, each particle is sent on its own along the direction, which an attached cosmetic gives in the frame of its
     * model (X left, Y up, Z forward) and [frameYaw] turns into world axes; a legacy cosmetic has no frame ([frameYaw] null).
     */
    fun of(count: Int, direction: Vec3, frameYaw: Float?): ParticleBurst {
        if (direction.isZero) return ParticleBurst(emissions = 1, packetCount = count, spread = Vec3.ZERO)
        val world = if (frameYaw == null) direction else AttachPose.rotated(frameYaw, direction)
        return ParticleBurst(emissions = count.coerceAtLeast(1), packetCount = 0, spread = world)
    }
}

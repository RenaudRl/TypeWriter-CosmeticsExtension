package btcrenaud.cosmetics.attach

import org.bukkit.GameMode
import org.bukkit.entity.Player
import java.util.UUID

/**
 * What decides whether the attached cosmetics of a player are drawn. [inFlight] is whether they are held
 * back for a flight: see [FlightHold], which also covers the return delay after the landing.
 */
internal data class PlayerAttachState(
    val online: Boolean,
    val dead: Boolean,
    val invisible: Boolean,
    val spectator: Boolean,
    val inFlight: Boolean = false,
) {
    companion object {
        /** Reads the state from the player; call it on the player's own thread. */
        fun of(player: Player, inFlight: Boolean = false) = PlayerAttachState(
            online = player.isOnline,
            dead = player.isDead,
            invisible = player.isInvisible,
            spectator = player.gameMode == GameMode.SPECTATOR,
            inFlight = inFlight,
        )

        /** Gliding with elytra, or creative flight: a jump or a fall is not a flight. Call it on the player's own thread. */
        fun isFlying(player: Player): Boolean = player.isGliding || player.isFlying
    }
}

/** the pure decisions of the lifecycle table. */
internal object AttachVisibility {
    /** Drawn while the player is online, alive, visible, not a spectator and not flying; a respawn, the end of the effect, of the mode or of the flight draws them again. */
    fun drawn(state: PlayerAttachState): Boolean = state.online && !state.dead && !state.invisible && !state.spectator && !state.inFlight

    /** A session built in another world than the player's current one is removed, then rebuilt in the new world. */
    fun isStale(sessionWorld: UUID, currentWorld: UUID): Boolean = sessionWorld != currentWorld

    /**
     * Whether a viewer is shown the cosmetics of an owner standing at [owner]: within [radius] blocks of space, the radius
     * being brought back inside [AttachBounds.VIEW_RADIUS]. An owner whose position is not published yet is not drawn.
     * [margin] widens the radius for a cosmetic that is already shown (its owner leaves it only beyond radius + margin),
     * brought back inside [AttachBounds.VIEW_HYSTERESIS]. Both positions are values read on their own player's thread, so
     * this never touches a player.
     */
    fun inViewRadius(owner: Vec3?, viewer: Vec3, radius: Int, margin: Int = 0): Boolean {
        if (owner == null) return false
        val reach = (radius.coerceIn(AttachBounds.VIEW_RADIUS) + margin.coerceIn(AttachBounds.VIEW_HYSTERESIS)).toDouble()
        val dx = owner.x - viewer.x
        val dy = owner.y - viewer.y
        val dz = owner.z - viewer.z
        return dx * dx + dy * dy + dz * dz <= reach * reach
    }
}

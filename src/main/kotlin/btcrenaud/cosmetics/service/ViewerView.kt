package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.attach.AttachVisibility
import btcrenaud.cosmetics.attach.Vec3
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import java.util.UUID

/**
 * What one viewer can be shown, at one tick: his world, where he stands, the radius of view and the margin beyond it that
 * keeps what he already sees. Built on the viewer's own thread; the owners are only read through what they published
 * ([ActiveCosmetic.ownerPosition]). [seen] says whether a session is already shown to him, which decides which of the two
 * radii applies (see [shows]); it is only asked when the view is built, a few times a second, not at each tick.
 */
internal class ViewerView(
    private val viewerId: UUID,
    private val world: UUID,
    private val position: Vec3,
    private val viewRadius: Int,
    private val hysteresis: Int = 0,
    private val seen: (ownerId: UUID, session: ActiveCosmetic) -> Boolean = { _, _ -> false },
) {
    /**
     * The owner always sees its own; an attached category is not shown to a viewer beyond the radius (the legacy ones keep
     * their rule). A category that is already shown stays until its owner is beyond the radius plus the margin: two players
     * at the edge of the radius do not make it appear and disappear at each step.
     */
    fun shows(ownerId: UUID, active: ActiveCosmetic): Boolean {
        val inRange = ownerId == viewerId || active.rig == null ||
            AttachVisibility.inViewRadius(active.ownerPosition, position, viewRadius, if (seen(ownerId, active)) hysteresis else 0)
        return active.worldId == world && inRange
    }

    /**
     * The fingerprint of the entities shown to this viewer, which changes when an owner comes or goes, equips or takes
     * off a cosmetic, changes world, crosses the radius, or when a worn model gets a rebuilt tracker ([trackerGeneration]).
     * It walks every session and allocates (the generation is a call by name), so the gate lets it run a few times a
     * second, not at each tick.
     */
    fun fingerprint(sessions: CosmeticSessions, trackerGeneration: (FakeEntity) -> Int): Long {
        val fingerprint = ViewerFingerprint()
        sessions.forEach { ownerId, active ->
            if (shows(ownerId, active)) {
                active.entities.forEach { entity -> fingerprint.add(entity.entityId, if (active.ridesOwner) trackerGeneration(entity) else 0) }
            }
        }
        return fingerprint.value
    }
}
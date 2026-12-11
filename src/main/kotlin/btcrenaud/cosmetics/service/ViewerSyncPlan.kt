package btcrenaud.cosmetics.service

import com.typewritermc.engine.paper.entry.entity.FakeEntity
import java.util.UUID

/** One entity of a session, keyed for one viewer. */
internal data class ViewerKey(val ownerId: UUID, val entityId: Int)

/** One entity of a session, as one viewer sees it. */
internal class ViewedEntity(val active: ActiveCosmetic, val entity: FakeEntity)

/**
 * What one sync of one viewer does, in this order: [removed] are taken from him, [added] are shown to him (their
 * spawn packets leave at once), then each vehicle of [mounts] is sent its whole passenger list (queued after them).
 * A vehicle is listed when one of its riders is in view or has just left it, so a client that lost the list (a model
 * respawned to it) gets it back at the next sync.
 */
internal class ViewerSyncPlan(
    val removed: Map<ViewerKey, ViewedEntity>,
    val added: Map<ViewerKey, ViewedEntity>,
    val mounts: Map<Int, IntArray>,
) {
    companion object {
        /** From what the viewer is shown ([current]) to what he should be ([desired]); the riders are named by [riderIds] ([WornModelBridge.riderIds]). */
        fun of(
            current: Map<ViewerKey, ViewedEntity>,
            desired: Map<ViewerKey, ViewedEntity>,
            riderIds: (FakeEntity) -> IntArray,
        ): ViewerSyncPlan {
            val removed = current.filterKeys { it !in desired }
            val added = desired.filterKeys { it !in current }
            val shown = current - removed.keys + added
            val vehicles = (removed.values + desired.values).filter { it.active.ridesOwner }.map { it.active.vehicleEntityId }.toSet()
            val mounts = vehicles.associateWith { vehicle ->
                shown.values
                    .filter { it.active.ridesOwner && it.active.vehicleEntityId == vehicle }
                    .flatMap { riderIds(it.entity).asList() }
                    .toIntArray()
            }
            return ViewerSyncPlan(removed, added, mounts)
        }
    }
}

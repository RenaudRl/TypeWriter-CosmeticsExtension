package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.entries.RotationMode
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * What a worn model drawn by client entities of its own (a BetterModel model: its id is its hitbox, its bones are
 * display entities) is asked by name, as [ViewerBridge] does: Cosmetics does not compile against BetterModelExtension.
 * An entity without these calls is drawn by the entity that holds its id (EntityExtension) and needs none of them; a
 * BetterModel entity without them (an older BetterModelExtension), or whose call fails, is reported once to [warn]
 * with what the player will see, and the cosmetic goes on as well as it can.
 */
internal class WornModelBridge(private val warn: (String) -> Unit) {
    private val methods = ConcurrentHashMap<Pair<Class<*>, String>, Optional<Method>>()
    private val reported = ConcurrentHashMap.newKeySet<String>()

    /** Takes every clickable box away from [entity], for every viewer; false when it has no such call. */
    fun dropHitboxes(entity: FakeEntity): Boolean =
        call(entity, DROP_HITBOXES, "its hitbox stays on the wearer and catches his right clicks")

    /** Readies [entity] to be carried by its owner (it then turns with his look, see [turnWithBody]); false when it has no such call. */
    fun rideOwner(entity: FakeEntity): Boolean =
        call(entity, RIDE_OWNER, "it does not ride its owner and is moved by position, a step behind him")

    /** Makes [entity] play its idle animation only, for good (an ORBIT or FLOAT model, sent a position every few ticks); false when it has no such call. */
    fun holdIdle(entity: FakeEntity): Boolean =
        call(entity, HOLD_IDLE, "its walk animation, if it has one, may flap with its idle one")

    /**
     * Readies a FOLLOW [entity] to ride its owner while it keeps walking on its own (a ModelEngine model, whose moves the
     * client does not smooth otherwise); false when it has no such call, which needs no warning: it is then moved by
     * position, as a display model always is.
     */
    fun walkBesideOwner(entity: FakeEntity): Boolean {
        val method = find(entity, WALK_BESIDE_OWNER) ?: return false
        return try {
            method.invoke(entity)
            true
        } catch (failure: InvocationTargetException) {
            report(entity, "$WALK_BESIDE_OWNER failed", "$WALK_BESIDE_OWNER() of ${entity.javaClass.name} failed, the companion is moved by position: ${failure.cause}")
            false
        }
    }

    /** Makes [entity], once readied by [rideOwner], turn with the body of its owner instead of his look; false when it has no such call. */
    fun turnWithBody(entity: FakeEntity): Boolean =
        call(entity, TURN_WITH_BODY, "it turns with the look of its owner, not with his body")

    /** [rideOwner] for a legacy cosmetic that rides its owner ([RotationMode.RELATIVE_TO_BODY]), so it turns with his body too. */
    fun readyLegacy(entity: FakeEntity, rotationMode: RotationMode): Boolean {
        if (rotationMode != RotationMode.RELATIVE_TO_BODY || !rideOwner(entity)) return false
        turnWithBody(entity)
        return true
    }

    /**
     * The ids a passenger packet must name to carry [entity]: the entities that draw it. Asked at each send, since a
     * BetterModel model gets new displays when its tracker is rebuilt. A failing call carries nothing (its hitbox id
     * would mount an invisible box), rather than stopping the sync of the other cosmetics.
     */
    fun riderIds(entity: FakeEntity): IntArray {
        val method = find(entity, DISPLAY_IDS) ?: return intArrayOf(entity.entityId)
        return try {
            method.invoke(entity) as? IntArray ?: IntArray(0)
        } catch (failure: InvocationTargetException) {
            report(entity, "$DISPLAY_IDS failed", "$DISPLAY_IDS() of ${entity.javaClass.name} failed, the model rides nothing: ${failure.cause}")
            IntArray(0)
        }
    }

    /**
     * How many times the tracker of [entity] was built: it changes when the displays that [riderIds] names do, which is
     * how the sync knows without listing them. 0 for an entity without the call (it keeps its displays for good).
     */
    fun trackerGeneration(entity: FakeEntity): Int {
        val method = find(entity, TRACKER_GENERATION) ?: return 0
        return try {
            method.invoke(entity) as? Int ?: 0
        } catch (failure: InvocationTargetException) {
            report(entity, "$TRACKER_GENERATION failed", "$TRACKER_GENERATION() of ${entity.javaClass.name} failed, a rebuilt tracker is mounted again at the next safety-net sync only: ${failure.cause}")
            0
        }
    }

    private fun call(entity: FakeEntity, name: String, consequence: String): Boolean {
        val method = find(entity, name)
        if (method == null) {
            if (entity.isBetterModel()) report(entity, name, "${entity.javaClass.name} has no $name(), $consequence: update BetterModelExtension.")
            return false
        }
        return try {
            method.invoke(entity)
            true
        } catch (failure: InvocationTargetException) {
            report(entity, "$name failed", "$name() of ${entity.javaClass.name} failed, $consequence: ${failure.cause}")
            false
        }
    }

    private fun find(entity: FakeEntity, name: String): Method? =
        methods.computeIfAbsent(entity.javaClass to name) { (type, method) ->
            Optional.ofNullable(runCatching { type.getMethod(method) }.getOrNull())
        }.orElse(null)

    private fun report(entity: FakeEntity, what: String, message: String) {
        if (reported.add("${entity.javaClass.name}|$what")) warn(message)
    }

    private fun FakeEntity.isBetterModel(): Boolean =
        generateSequence<Class<*>>(javaClass) { it.superclass }.any { it.simpleName.contains(BETTER_MODEL) }

    companion object {
        const val DROP_HITBOXES = "dropHitboxes"
        const val RIDE_OWNER = "rideOwner"
        const val TURN_WITH_BODY = "turnWithBody"
        const val HOLD_IDLE = "holdIdle"
        const val WALK_BESIDE_OWNER = "walkBesideOwner"
        const val DISPLAY_IDS = "displayIds"
        const val TRACKER_GENERATION = "trackerGeneration"

        // Matches BetterModelEntity and NamedBetterModelEntity; the named one delegates the calls above to its inner entity.
        private const val BETTER_MODEL = "BetterModel"
    }
}

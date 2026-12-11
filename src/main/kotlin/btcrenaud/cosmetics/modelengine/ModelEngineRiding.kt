package btcrenaud.cosmetics.modelengine

import btcrenaud.cosmetics.attach.AttachPose
import btcrenaud.cosmetics.attach.Vec3
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.plugin.Plugin
import org.joml.Vector3f
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * The ModelEngine calls a BONE model needs to ride its owner the way a BetterModel one does, bound by reflection like
 * [ModelEngineApi] (checked against R4.1.0). A ModelEngine model is drawn by item displays riding its pivot, an
 * area_effect_cloud: Cosmetics mounts that pivot on the owner ([pivotId]), so the client carries the model at each frame.
 *
 * The client puts a rider of the owner at the top of his head and the bones half a block above the cloud, where
 * ModelEngine expects its pivot at the eye height of the model above the dummy. [shift] moves every bone of a riding
 * model by the difference (see [riderShift]), through ModelEngine's BoneTransformReadEvent: ModelEngine has no
 * translation for a whole model. The event is fired on ModelEngine's worker threads, hence the concurrent map.
 *
 * Construction fails when one of the calls is missing (another ModelEngine): the BONE model is then moved by position.
 */
internal class ModelEngineRiding(
    private val loader: ClassLoader,
    /** The plugin the bone listener is registered under, asked at the first riding model only. */
    private val plugin: () -> Plugin,
) {
    private fun type(name: String): Class<*> = Class.forName(name, false, loader)

    private val activeType = type("com.ticxo.modelengine.api.model.ActiveModel")
    private val displayRendererType = type("com.ticxo.modelengine.api.model.render.DisplayRenderer")
    private val pivotType = type("com.ticxo.modelengine.api.model.render.DisplayRenderer\$Pivot")
    private val boneType = type("com.ticxo.modelengine.api.model.bone.ModelBone")
    private val blueprintType = type("com.ticxo.modelengine.api.generator.blueprint.ModelBlueprint")
    private val hitboxType = type("com.ticxo.modelengine.api.entity.Hitbox")
    private val dataType = type("com.ticxo.modelengine.api.entity.data.IEntityData")
    private val readEventType = type("com.ticxo.modelengine.api.events.BoneTransformReadEvent").asSubclass(Event::class.java)

    private val modelRenderer = activeType.getMethod("getModelRenderer")
    private val pivot = displayRendererType.getMethod("getPivot")
    private val pivotEntityId = pivotType.getMethod("getId")
    private val blueprint = activeType.getMethod("getBlueprint")
    private val mainHitbox = blueprintType.getMethod("getMainHitbox")
    private val eyeHeight = hitboxType.getMethod("getEyeHeight")
    private val shadowVisible = activeType.getMethod("setShadowVisible", Boolean::class.javaPrimitiveType)
    private val dummyData = type("com.ticxo.modelengine.api.entity.Dummy").getMethod("getData")
    private val cullSetters = listOf("setVerticalCull", "setBackCull", "setBlockedCull").map { dataType.getMethod(it, java.lang.Boolean::class.java) }
    private val eventBone = readEventType.getMethod("getModelBone")
    private val eventPosition = readEventType.getMethod("getPosition")
    private val boneModel = boneType.getMethod("getActiveModel")

    // The riding models, by their ActiveModel, and how far their bones are moved; read on ModelEngine's worker threads.
    private val shifts = ConcurrentHashMap<Any, Vector3f>()
    private val listener = object : Listener {}
    @Volatile private var registered = false

    /**
     * The entity id of the pivot the bones of [model] ride, or null before ModelEngine has built its renderer (its first
     * tick after the spawn). It is the id a passenger packet must name to carry the model.
     */
    fun pivotId(model: ModelEngineApi.Model): Int? {
        val renderer = modelRenderer.invoke(model.active)?.takeIf(displayRendererType::isInstance) ?: return null
        val built = pivot.invoke(renderer) ?: return null
        return pivotEntityId.invoke(built) as Int
    }

    /**
     * Readies [model], on [dummy], to ride its owner: no shadow of its own, and no culling, which ModelEngine would
     * measure from the dummy, left where the model spawned while the client carries the model.
     */
    fun prepare(dummy: Any, model: ModelEngineApi.Model) {
        shadowVisible.invoke(model.active, false)
        val data = dummyData.invoke(dummy)
        cullSetters.forEach { it.invoke(data, false) }
    }

    /** The eye height of the blueprint of [model], before its scale: where ModelEngine puts the pivot above the dummy. */
    fun eyeHeight(model: ModelEngineApi.Model): Double = eyeHeight.invoke(mainHitbox.invoke(blueprint.invoke(model.active))) as Double

    /** Moves every bone of [model] by [shift] (model frame: X left, Y up, Z forward) from now on, until [release]. */
    fun shift(model: ModelEngineApi.Model, shift: Vec3) {
        shifts[model.active] = Vector3f(shift.x.toFloat(), shift.y.toFloat(), shift.z.toFloat())
        listen()
    }

    fun release(model: ModelEngineApi.Model) {
        shifts.remove(model.active)
    }

    /** Stops listening to ModelEngine; the riding models left keep their bones where ModelEngine puts them. */
    @Synchronized
    fun unregister() {
        HandlerList.unregisterAll(listener)
        shifts.clear()
        registered = false
    }

    @Synchronized
    private fun listen() {
        if (registered) return
        val owner = plugin()
        owner.server.pluginManager.registerEvent(readEventType, listener, EventPriority.NORMAL, { _, event -> onRead(event) }, owner)
        registered = true
    }

    // Every bone of every ModelEngine model passes here at each of its reads: the common case (no rider) returns first.
    private fun onRead(event: Event) {
        if (shifts.isEmpty() || !readEventType.isInstance(event)) return
        try {
            val shift = shifts[boneModel.invoke(eventBone.invoke(event))] ?: return
            // The event hands a copy of the bone's position, which ModelEngine then turns and sends: adding to it moves the bone.
            (eventPosition.invoke(event) as Vector3f).add(shift)
        } catch (failure: ReflectiveOperationException) {
            // Once, rather than at each bone of each tick: the riding models then sit where ModelEngine puts them.
            shifts.clear()
            logger.warn("[Cosmetics] ModelEngine bone read failed, riding ModelEngine cosmetics lose their offset: {}", failure.toString())
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ModelEngineRiding::class.java)

        /**
         * How high above an area_effect_cloud its riders sit: the height of the cloud, which ModelEngine also takes off
         * when it places its pivot (NetworkUtils.createPivotTeleport, 0.5 for clients since 1.20.2).
         */
        const val CLOUD_RIDER_HEIGHT = 0.5
    }
}

/**
 * The riding calls of [binding], or the failure that keeps the model from riding: thrown out of `rideOwner`, it is
 * reported once by WornModelBridge and the BONE model is moved by position instead.
 */
internal fun requireRiding(binding: Result<ModelEngineRiding>): ModelEngineRiding =
    binding.getOrElse { failure -> throw UnsupportedOperationException("this ModelEngine lacks a call to carry a model on its owner: $failure", failure) }

/**
 * Where [at] (a FOLLOW model walking beside its owner) is seen from the origin of its owner's riders (the top of his
 * head), in the model frame of its own yaw, which ModelEngine turns its bones by: the offset that draws it there.
 */
internal fun besideOffset(at: GlidePoint, originX: Double, originY: Double, originZ: Double): Vec3 =
    AttachPose.rotated(-at.yaw, Vec3(at.x - originX, at.y - originY, at.z - originZ))

/**
 * How far the bones of a riding model are moved so that its origin sits at the top of the owner's head plus [offset]
 * (the BONE offset, model frame), as a BetterModel passenger does. Riding, the bones sit [ModelEngineRiding.CLOUD_RIDER_HEIGHT]
 * above the top of the head, and ModelEngine lowers them by the eye height of the blueprint times the [scale].
 */
internal fun riderShift(offset: Vec3, eyeHeight: Double, scale: Double): Vec3 =
    Vec3(offset.x, offset.y + eyeHeight * scale - ModelEngineRiding.CLOUD_RIDER_HEIGHT, offset.z)

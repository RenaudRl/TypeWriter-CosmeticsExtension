package btcrenaud.cosmetics.modelengine

import com.typewritermc.engine.paper.TypewriterPaperPlugin
import org.bukkit.Location
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.entity.Player
import org.slf4j.LoggerFactory
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The ModelEngine 4 calls a worn model needs, bound by reflection to the classes of the running ModelEngine (checked
 * against R4.1.0): Cosmetics does not compile against it. Every call is looked up once, in [bound]; a ModelEngine that
 * lacks one (another major version) binds to nothing, and its cosmetics draw their fallback item.
 *
 * The model is a `Dummy`: a virtual base entity that exists for no client, carrying a `ModeledEntity` whose bones are
 * the display entities ModelEngine sends. It tracks no player by itself ([spawnModel] turns that off), only the ones
 * it is forced to show to ([show]).
 */
internal class ModelEngineApi private constructor(private val loader: ClassLoader) {
    /** A model shown on a dummy: what [scale] and [destroy] act on. */
    class Model internal constructor(internal val modeled: Any, internal val active: Any)

    private fun type(name: String): Class<*> = Class.forName(name, false, loader)

    private val api = type(ModelEngineProbe.API_CLASS)
    private val dummyType = type("com.ticxo.modelengine.api.entity.Dummy")
    private val baseEntityType = type("com.ticxo.modelengine.api.entity.BaseEntity")
    private val modeledType = type("com.ticxo.modelengine.api.model.ModeledEntity")
    private val activeType = type("com.ticxo.modelengine.api.model.ActiveModel")
    private val handlerType = type("com.ticxo.modelengine.api.animation.handler.AnimationHandler")
    private val defaultPropertyType = type("com.ticxo.modelengine.api.animation.handler.AnimationHandler\$DefaultProperty")
    private val modelStateType = type("com.ticxo.modelengine.api.animation.ModelState")

    private val newDummy: Constructor<*> = dummyType.getConstructor()
    private val entityId = dummyType.getMethod("getEntityId")
    private val uuid = dummyType.getMethod("getUUID")
    private val syncLocation = dummyType.getMethod("syncLocation", Location::class.java)
    private val detectingPlayers = dummyType.getMethod("setDetectingPlayers", Boolean::class.javaPrimitiveType)
    private val forceViewing = dummyType.getMethod("setForceViewing", Player::class.java, Boolean::class.javaPrimitiveType)
    private val walking = dummyType.getMethod("setWalking", Boolean::class.javaPrimitiveType)
    private val removed = dummyType.getMethod("setRemoved", Boolean::class.javaPrimitiveType)

    private val getBlueprint = api.getMethod("getBlueprint", String::class.java)
    private val createModeledEntity = api.getMethod("createModeledEntity", baseEntityType)
    private val createActiveModel = api.getMethod("createActiveModel", String::class.java)

    private val addModel = modeledType.getMethod("addModel", activeType, Boolean::class.javaPrimitiveType)
    private val destroyModeled = modeledType.getMethod("destroy")

    private val setScale = activeType.getMethod("setScale", Double::class.javaPrimitiveType)
    private val hitboxVisible = activeType.getMethod("setHitboxVisible", Boolean::class.javaPrimitiveType)
    private val canHurt = activeType.getMethod("setCanHurt", Boolean::class.javaPrimitiveType)
    private val animationHandler = activeType.getMethod("getAnimationHandler")

    private val getDefaultProperty = handlerType.getMethod("getDefaultProperty", modelStateType)
    private val setDefaultProperty = handlerType.getMethod("setDefaultProperty", defaultPropertyType)
    private val newDefaultProperty = defaultPropertyType.getConstructor(
        modelStateType, String::class.java, Double::class.javaPrimitiveType, Double::class.javaPrimitiveType, Double::class.javaPrimitiveType,
    )
    private val propertyAnimation = defaultPropertyType.getMethod("getAnimation")
    private val lerpIn = defaultPropertyType.getMethod("getLerpIn")
    private val lerpOut = defaultPropertyType.getMethod("getLerpOut")
    private val speed = defaultPropertyType.getMethod("getSpeed")
    private val stateOf = modelStateType.getMethod("valueOf", String::class.java)

    /** The calls a BONE model needs to ride its owner; a failure names the call this ModelEngine lacks. */
    private val ridingCalls = lazy { runCatching { ModelEngineRiding(loader) { JavaPlugin.getPlugin(TypewriterPaperPlugin::class.java) } } }
    val riding: Result<ModelEngineRiding> by ridingCalls

    fun hasBlueprint(blueprintId: String): Boolean = getBlueprint.invoke(null, blueprintId) != null

    /** A new dummy, not yet carrying a model nor shown to anyone; its entity id is allocated by ModelEngine. */
    fun newDummy(): Any = newDummy.newInstance()

    fun entityId(dummy: Any): Int = entityId.invoke(dummy) as Int

    fun uuid(dummy: Any): UUID = uuid.invoke(dummy) as UUID

    /** Moves [dummy] to [location] and turns its body and head to its yaw at once. */
    fun place(dummy: Any, location: Location) {
        syncLocation.invoke(dummy, location)
    }

    fun setWalking(dummy: Any, isWalking: Boolean) {
        walking.invoke(dummy, isWalking)
    }

    /** Shows [dummy] to [viewer], or hides it from him: the only players who see it are the ones shown it. */
    fun show(dummy: Any, viewer: Player, visible: Boolean) {
        forceViewing.invoke(dummy, viewer, visible)
    }

    /**
     * Puts the model of [look] on [dummy], already placed: never clickable nor hurt (a worn model must not catch its
     * wearer's clicks), at [scale], with its idle and walk animations renamed before ModelEngine first ticks it.
     */
    fun spawnModel(dummy: Any, look: ModelEngineLook, scale: Double): Model {
        detectingPlayers.invoke(dummy, false)
        val active = createActiveModel.invoke(null, look.blueprintId)
        setScale.invoke(active, scale)
        hitboxVisible.invoke(active, false)
        canHurt.invoke(active, false)
        val handler = animationHandler.invoke(active)
        rename(handler, IDLE_STATE, look.idleAnimation)
        rename(handler, WALK_STATE, look.walkAnimation)
        val modeled = createModeledEntity.invoke(null, dummy)
        addModel.invoke(modeled, active, true)
        return Model(modeled, active)
    }

    fun scale(model: Model, scale: Double) {
        setScale.invoke(model.active, scale)
    }

    /** Takes the model away from every viewer and lets ModelEngine forget [dummy]. */
    fun destroy(dummy: Any, model: Model?) {
        model?.let { destroyModeled.invoke(it.modeled) }
        removed.invoke(dummy, true)
    }

    // Keeps the blend and speed ModelEngine configured for the state; a blank name keeps its animation too.
    private fun rename(handler: Any, state: String, animation: String) {
        if (animation.isBlank()) return
        val modelState = stateOf.invoke(null, state)
        val current = getDefaultProperty.invoke(handler, modelState) ?: return
        if (propertyAnimation.invoke(current) == animation) return
        setDefaultProperty.invoke(handler, newDefaultProperty.newInstance(modelState, animation, lerpIn.invoke(current), lerpOut.invoke(current), speed.invoke(current)))
    }

    companion object {
        private const val IDLE_STATE = "IDLE"
        private const val WALK_STATE = "WALK"

        private val logger = LoggerFactory.getLogger(ModelEngineApi::class.java)
        private val bindings = ConcurrentHashMap<Class<*>, Optional<ModelEngineApi>>()

        /**
         * The calls of the ModelEngine whose API class is [apiClass], bound once per loaded ModelEngine (a reloaded one
         * has a new class); null when one is missing, which is logged once with the call that was not found.
         */
        fun bound(apiClass: Class<*>): ModelEngineApi? =
            bindings.computeIfAbsent(apiClass) { type ->
                Optional.ofNullable(
                    runCatching { ModelEngineApi(type.classLoader) }
                        .onFailure { error -> logger.warn("[Cosmetics] ModelEngine found but its API does not match ModelEngine 4, ModelEngine cosmetics draw their fallback item: {}", error.toString()) }
                        .getOrNull(),
                )
            }.orElse(null)

        /** Stops every ModelEngine listener the riding models registered; called when Cosmetics shuts down. */
        fun releaseHooks() {
            bindings.values.forEach { binding -> binding.ifPresent { api -> if (api.ridingCalls.isInitialized()) api.riding.getOrNull()?.unregister() } }
        }
    }
}

/** What a ModelEngine cosmetic shows: its blueprint, size and the animations it plays standing and walking. */
internal data class ModelEngineLook(val blueprintId: String, val scale: Double, val idleAnimation: String, val walkAnimation: String)

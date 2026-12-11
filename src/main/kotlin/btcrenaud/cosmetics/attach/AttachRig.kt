package btcrenaud.cosmetics.attach

import btcrenaud.cosmetics.entries.AttachMode
import com.typewritermc.core.utils.point.World
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import com.typewritermc.engine.paper.entry.entity.PositionProperty
import com.typewritermc.engine.paper.entry.entries.EntityProperty

/**
 * An entity that is built but not spawned, with the properties its definition gives it. They are consumed after the
 * spawn: a BetterModel entity has no tracker before it, so it drops what it is given earlier, and the entity then
 * remembers having had it and ignores it when it is sent again.
 */
internal class UnspawnedEntity(val entity: FakeEntity, private val properties: List<EntityProperty> = emptyList()) {
    /** Spawns the entity at [location], then gives it its properties. */
    fun spawn(location: PositionProperty) {
        entity.spawn(location)
        if (properties.isNotEmpty()) entity.consumeProperties(properties)
    }
}

/**
 * How a rig gets its entity: [newModel] builds it (not yet spawned), [applyStyle] dresses a spawned
 * model, and [rideOwner] makes a BONE model, before its spawn, ready to be carried as a passenger of its owner, or
 * answers false when it cannot be: the client entities that draw it must be the ones the passenger packet names.
 * [holdIdle] makes an ORBIT or FLOAT model, before its spawn, play its idle animation only, or answers false when it has no animation (a plain item, which the rig then turns or sways itself), and [glide] sets how many ticks
 * the display of a spawned model glides over to each position it is sent (0 places it at once, for a jump).
 * [walkBeside] makes a FOLLOW model, before its spawn, ride its owner while it still walks where it is sent (a model
 * whose moves the client would not smooth otherwise), or answers false when it is moved by position.
 */
internal class AttachEntityFactory(
    val newModel: () -> UnspawnedEntity,
    val applyStyle: (FakeEntity, AttachStyle) -> Unit,
    val rideOwner: (FakeEntity) -> Boolean = { true },
    val holdIdle: (FakeEntity) -> Boolean = { true },
    val glide: (FakeEntity, Int) -> Unit = { _, _ -> },
    val walkBeside: (FakeEntity) -> Boolean = { false },
)

/**
 * The entities of one attached category of one player: its models. The rig owns them from [spawn] to [dispose] and
 * moves them by [AttachPose]; it knows nothing of viewers.
 */
internal class AttachRig private constructor(
    val mode: AttachMode,
    private val settings: AttachSettings,
    private val world: World,
    val models: List<FakeEntity>,
    private var modelPoint: AttachPoint,
    /** The tick of the last [tick]: the task that ticks the rig may run every few ticks, and FOLLOW moves per tick. */
    private var lastTick: Long,
    /**
     * Whether the models are passengers of the owner, which the client places and rotates: BONE, ORBIT or FLOAT with an
     * animated model, and a FOLLOW model that walks beside its owner (it is still sent where it walks).
     */
    private val rides: Boolean,
    /**
     * The positions of the models are sent every this many ticks instead of every tick, and the display glides over as
     * many ticks to each (see [AttachStyle.teleportTicks]). 1 = every tick.
     */
    private val sendEveryTicks: Int,
    private val filter: SendFilter,
    /** The glide of the display to each position (the style's teleport ticks), which [glide] puts back after a jump. */
    private val glideTicks: Int,
    private val glide: (FakeEntity, Int) -> Unit,
    /** ORBIT or FLOAT with a model that has no animation of its own: the rig turns or sways it (see [AttachPose.at]). */
    private val selfMoved: Boolean = false,
) {
    // A BONE model that cannot ride (its displays are not the entity that holds its id) is moved like the other modes,
    // from the top of the owner's head, which is where a passenger would be.
    private val heldUp: Boolean = mode == AttachMode.BONE && !rides
    private val moves: Boolean = (mode.teleports && !rides) || heldUp

    // FOLLOW only: whether the companion is walking and how fast (see [FollowState]); its place is [modelPoint].
    private var followMotion = FollowState(modelPoint)

    // The ticks since the models were last placed, which [sendEveryTicks] waits for.
    private var ticksSincePlaced = 0L

    // The last position sent to the models: what [filter] measures the next one from.
    private var sentPoint: AttachPoint = modelPoint

    // BONE only: the height at which the passengers of the owner ride at the last tick, which the pose of the model does not say.
    private var ridingHeight: Double = PlayerPose.STANDING_HEIGHT

    val entities: List<FakeEntity> get() = models

    /** Whether the models are passengers of the owner, which the client places and rotates. */
    val ridesOwner: Boolean get() = rides

    /**
     * Where the first model really is, for the particles of the cosmetic. A passenger rides at the top of the owner's
     * head, so for BONE that is the pose raised by the owner's height; the yaw is the frame of the model.
     */
    val particlePoint: AttachPoint get() = when {
        !ridesOwner || mode == AttachMode.FOLLOW -> modelPoint
        // A riding ORBIT or FLOAT pose is from the feet of a standing owner (see [AttachStyle.riding]).
        mode == AttachMode.BONE -> modelPoint.copy(y = modelPoint.y + ridingHeight)
        else -> modelPoint.copy(y = modelPoint.y + ridingHeight - PlayerPose.STANDING_HEIGHT)
    }

    /** Moves each model to its pose of [tick] (none for a passenger), then ticks every entity. */
    fun tick(player: PlayerPose, tick: Long) {
        val elapsed = (tick - lastTick).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        lastTick = tick
        ridingHeight = player.height
        ticksSincePlaced += elapsed
        when (mode) {
            AttachMode.FOLLOW -> followStep(player, elapsed)
            AttachMode.NONE, AttachMode.BONE, AttachMode.ORBIT, AttachMode.FLOAT -> teleportToPose(player, tick)
        }
        entities.forEach(FakeEntity::tick)
    }

    private fun teleportToPose(player: PlayerPose, tick: Long) {
        if (ticksSincePlaced < sendEveryTicks) return
        ticksSincePlaced = 0
        modelPoint = placed(mode, heldUp, settings, player, tick, 0, selfMoved)
        if (!moves) return
        sendModels(modelPoint)
    }

    // The companion is the one stateful mode: [modelPoint] is where it stands, and the session (this rig) is its owner.
    private fun followStep(player: PlayerPose, elapsedTicks: Int) {
        val next = AttachPose.follow(settings, player, followMotion, elapsedTicks)
        followMotion = next
        modelPoint = next.point
        if (ticksSincePlaced < sendEveryTicks) return
        // Nothing is sent while it rests, nor for a step too small to see: BetterModel counts the ticks without a position to go back to its idle animation (MovementIdleRule).
        // Once it has stopped, the exact place where it stopped is sent if it is not where the last send left it, so it never rests offset by the threshold.
        if (next.point == sentPoint) return
        if (next.walking && filter.isNegligible(sentPoint, next.point)) return
        ticksSincePlaced = 0
        sendModels(next.point)
    }

    /** Sends [point] to the models; a jump is placed at once, then the display glides again. */
    private fun sendModels(point: AttachPoint) {
        val jump = filter.isJump(sentPoint, point)
        sentPoint = point
        models.forEach { place(it, point, jump) }
    }

    private fun place(entity: FakeEntity, point: AttachPoint, jump: Boolean) {
        if (jump) glide(entity, 0)
        entity.consumeProperties(point.toProperty(world))
        if (jump) glide(entity, glideTicks)
    }

    fun dispose() = entities.forEach(FakeEntity::dispose)

    companion object {
        /**
         * Creates and spawns the entities of a category of [mode] around [player]. If one of them cannot be built, the
         * ones already created are disposed before the failure is rethrown: nothing is left spawned without an owner.
         */
        fun spawn(
            mode: AttachMode,
            settings: AttachSettings,
            style: AttachStyle,
            player: PlayerPose,
            worldId: String,
            tick: Long,
            factory: AttachEntityFactory,
            sendEveryTicks: Int = 1,
            filter: SendFilter = SendFilter(),
        ): AttachRig {
            require(mode != AttachMode.NONE) { "NONE is not an attach mode" }
            val world = World(worldId)
            val models = mutableListOf<FakeEntity>()
            var rides = false
            var heldUp = false
            var dressing = style
            var selfMoved = false
            try {
                val pending = factory.newModel()
                models += pending.entity
                if (AttachPlan.holdsIdle(mode)) selfMoved = !factory.holdIdle(pending.entity)
                if (mode == AttachMode.BONE) {
                    rides = factory.rideOwner(pending.entity)
                    heldUp = !rides
                    if (heldUp) dressing = style.heldUp()
                } else if (AttachPlan.holdsIdle(mode) && !selfMoved) {
                    // Its turning or sway is an animation of the model: carried by the client, it keeps up with its owner at each frame.
                    rides = factory.rideOwner(pending.entity)
                    if (rides) dressing = style.riding(settings.offset)
                } else if (mode == AttachMode.FOLLOW) {
                    rides = factory.walkBeside(pending.entity)
                }
                pending.spawn(placed(mode, heldUp, settings, player, tick, 0, selfMoved = selfMoved).toProperty(world))
                // After the spawn: BetterModel ignores any property given to an entity it has not spawned yet.
                factory.applyStyle(pending.entity, dressing)
            } catch (failure: Throwable) {
                models.forEach(FakeEntity::dispose)
                throw failure
            }
            val start = placed(mode, heldUp, settings, player, tick, 0, selfMoved = selfMoved)
            return AttachRig(mode, settings, world, models, start, tick, rides, sendEveryTicks.coerceAtLeast(1), filter, dressing.teleportTicks, factory.glide, selfMoved)
        }
    }
}

/** The pose of model [index], raised by the height of the owner when [heldUp]: the offset of BONE is from the top of his head. */
private fun placed(
    mode: AttachMode,
    heldUp: Boolean,
    settings: AttachSettings,
    player: PlayerPose,
    tick: Long,
    index: Int,
    selfMoved: Boolean = false,
): AttachPoint = AttachPose.at(mode, settings, player, tick, index, selfMoved).let { if (heldUp) it.copy(y = it.y + player.height) else it }

private fun AttachPoint.toProperty(world: World) = PositionProperty(world, x, y, z, yaw, 0f)

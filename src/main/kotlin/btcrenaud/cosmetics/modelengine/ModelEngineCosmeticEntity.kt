package btcrenaud.cosmetics.modelengine

import com.typewritermc.engine.paper.entry.entity.EntityIdentity
import com.typewritermc.engine.paper.entry.entity.EntityState
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import com.typewritermc.engine.paper.entry.entity.PositionProperty
import com.typewritermc.engine.paper.entry.entries.EntityProperty
import com.typewritermc.engine.paper.utils.item.Item
import com.typewritermc.engine.paper.utils.toBukkitLocation
import com.typewritermc.entity.entries.data.minecraft.display.InterpolationDurationProperty
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.BoneTurn
import com.typewritermc.entity.entries.data.minecraft.display.Scale3DProperty
import com.typewritermc.entity.entries.data.minecraft.display.TranslationProperty
import com.typewritermc.entity.entries.data.minecraft.display.item.ItemProperty
import com.typewritermc.entity.entries.entity.minecraft.ItemDisplayEntity
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player
import java.util.UUID

/**
 * A ModelEngine model worn as a cosmetic, driven through [ModelEngineApi]. It answers the calls the display service makes
 * by name: `addViewer`/`removeViewer` ([btcrenaud.cosmetics.service.ViewerBridge]), and `holdIdle`, `rideOwner`,
 * `turnWithBody`, `displayIds`, `trackerGeneration` ([btcrenaud.cosmetics.service.WornModelBridge]). Its id belongs to no client entity:
 * a BONE cosmetic rides its owner by the pivot of its model ([rideOwner]), or, on a ModelEngine without the calls for
 * it, is moved by position from the top of the owner's head, like the other modes.
 *
 * ModelEngine moves the model by position packets the client does not smooth, so the teleport duration a display would
 * glide over is done here, a step per tick ([Glide]).
 *
 * Positions and properties arrive on the owner's thread (his entity scheduler); ModelEngine ticks the model on its own.
 */
internal class ModelEngineCosmeticEntity(
    player: Player,
    private val api: ModelEngineApi,
    private val look: ModelEngineLook,
) : FakeEntity(player) {
    private val dummy: Any = api.newDummy()

    override val identity = EntityIdentity(api.entityId(dummy), api.uuid(dummy))
    override val state = EntityState()

    @Volatile private var model: ModelEngineApi.Model? = null

    // The scale of the attach style (scale3d_data), on top of the entry's own.
    private var styleScale = 1.0
    private var previous: Location? = null
    private var walking = false
    private var ticksSincePosition = 0

    // The teleport duration of the attach style (interpolation_duration_data), done by [glide] since ModelEngine has none.
    private var glideTicks = 0
    private var glide: Glide? = null
    private var lastTickLived = 0

    // Set by holdIdle: an ORBIT or FLOAT model, sent a position every few ticks, never plays its walk animation.
    @Volatile private var idleOnly = false

    // Set by rideOwner, before the spawn: the model rides its owner (BONE). Read by the viewers' threads (displayIds).
    @Volatile private var riding: ModelEngineRiding? = null

    // Which yaw of its owner a riding model turns with: his look, unless turnWithBody says otherwise (KO 6 of bench 6).
    @Volatile private var turn = BoneTurn.HEAD

    // Set by walkBesideOwner: a FOLLOW model that rides its owner but is drawn where it walks, by the offset of its bones.
    private var besideOwner = false

    // Riding: the BONE offset of the attach style (translation_data), where the dummy stays, and what it was last given.
    private var styleOffset = Vec3(0.0, 0.0, 0.0)
    private var anchor: Location? = null
    private var anchorSent: Location? = null
    private var yawSent = Float.NaN

    override fun applyProperties(properties: List<EntityProperty>) {
        properties.forEach { property ->
            when (property) {
                is PositionProperty -> place(property)
                is Scale3DProperty -> {
                    styleScale = property.scale.x
                    model?.let { api.scale(it, look.scale * styleScale) }
                    shiftRider()
                }
                is InterpolationDurationProperty -> glideTicks = (property.duration.toMillis() / MILLIS_PER_TICK).toInt()
                is TranslationProperty -> {
                    styleOffset = property.vector.let { Vec3(it.x, it.y, it.z) }
                    shiftRider()
                }
                else -> Unit
            }
        }
    }

    override fun spawn(location: PositionProperty) {
        if (model != null) return
        val at = location.toBukkitLocation(player.world)
        api.place(dummy, at)
        glide = Glide.at(at.toGlidePoint())
        lastTickLived = player.ticksLived
        val spawned = api.spawnModel(dummy, look, look.scale * styleScale)
        model = spawned
        riding?.let { calls ->
            calls.prepare(dummy, spawned)
            anchor = at
            shiftRider()
        }
        api.show(dummy, player, true)
        super.spawn(location)
    }

    /**
     * Readies the model, before its spawn, to be carried by its owner (a BONE cosmetic): the display service then mounts
     * its pivot ([displayIds]) on him, as it does the displays of a BetterModel model. Called by name from
     * [btcrenaud.cosmetics.service.WornModelBridge]; it fails on a ModelEngine without the riding calls, and the
     * model is then moved by position, as before.
     */
    fun rideOwner() {
        riding = requireRiding(api.riding)
    }

    /**
     * A riding model turns with the body of its owner instead of with his look, which the body of a player only joins up
     * to 50 degrees late. Called by name from [btcrenaud.cosmetics.service.WornModelBridge], only when the category asks for the body.
     */
    fun turnWithBody() {
        turn = BoneTurn.BODY
    }

    /**
     * Readies a FOLLOW model, before its spawn, to ride its owner as [rideOwner] does, while it is still drawn where it
     * walks: the way from the owner to where it is goes into the offset of its bones, which the client smooths, where
     * the position of its pivot would jump from tick to tick. Called by name from [btcrenaud.cosmetics.service.WornModelBridge].
     */
    fun walkBesideOwner() {
        rideOwner()
        besideOwner = true
    }

    /**
     * The id a passenger packet must name to carry this model: its pivot, which ModelEngine builds at its first tick
     * after the spawn. Empty before, or when the model does not ride. Read on the viewers' threads at each send.
     */
    fun displayIds(): IntArray = pivotId()?.let { intArrayOf(it) } ?: IntArray(0)

    /** Changes when [displayIds] does (the pivot is built, or rebuilt by ModelEngine), so the sync mounts it again. */
    fun trackerGeneration(): Int = pivotId() ?: 0

    private fun pivotId(): Int? {
        val calls = riding ?: return null
        val spawned = model ?: return null
        return calls.pivotId(spawned)
    }

    // The bones of a riding model are moved to sit at the top of the owner's head plus the BONE offset (see riderShift).
    private fun shiftRider() {
        val calls = riding ?: return
        val spawned = model ?: return
        val offset = if (besideOwner) walkOffset() ?: return else styleOffset
        calls.shift(spawned, riderShift(offset, calls.eyeHeight(spawned), look.scale * styleScale))
    }

    // Where a FOLLOW model walking beside its owner is drawn, from the top of his head, in the frame of its own yaw.
    private fun walkOffset(): Vec3? {
        val at = glide?.at ?: return null
        val here = player.location
        return besideOffset(at, here.x, here.y + player.height, here.z)
    }

    /**
     * A riding model is carried by the client: its dummy stays at [anchor], so ModelEngine sends no position for the
     * pivot (a position sent to a passenger fights with the client's), and only turns with the owner's look (or his body,
     * see [turnWithBody]), which ModelEngine passes to the bones. It moves to the owner's world when he changes it.
     * Runs on the owner's thread, which is where his location is read.
     */
    private fun followBody() {
        val here = player.location
        if (besideOwner) {
            // It walks on its own: it turns the way it walks, and its steps (not its owner's) make it walk (see [place]).
            turnAnchor(here, glide?.at?.yaw ?: return)
            shiftRider()
            return
        }
        turnAnchor(here, turn.yaw(headYaw = here.yaw, bodyYaw = player.bodyYaw))
        // The owner's own steps make the model walk, as the positions of a teleported one do.
        val last = previous
        previous = here
        if (!idleOnly && last != null && moved(last, here)) {
            ticksSincePosition = 0
            setWalking(true)
        }
    }

    // The dummy stays at [anchor] (in the owner's world) and only turns to [yaw]; nothing is sent while neither changes.
    private fun turnAnchor(here: Location, yaw: Float) {
        val at = anchor?.takeIf { it.world == here.world } ?: here.also { anchor = it }
        if (at === anchorSent && yaw == yawSent) return
        api.place(dummy, Location(at.world, at.x, at.y, at.z, yaw, 0f))
        anchorSent = at
        yawSent = yaw
    }

    // The dummy reaches the position over the glide, a step at each tick (see [Glide]); without a glide it is placed at once.
    private fun place(position: PositionProperty) {
        // A riding model's place is the client's: a position sent to its pivot would only fight with it. A model walking
        // beside its owner still glides to where it is sent, but through the offset of its bones (see [followBody]).
        if (riding != null && !besideOwner) return
        val location = position.toBukkitLocation(player.world)
        val target = location.toGlidePoint()
        val next = glide?.toward(target, glideTicks) ?: Glide.at(target)
        if (!next.isMoving && riding == null) moveDummy(next)
        glide = next
        val last = previous
        previous = location
        ticksSincePosition = 0
        if (!idleOnly && last != null && moved(last, location)) setWalking(true)
    }

    override fun tick() {
        val now = player.ticksLived
        val elapsed = (now - lastTickLived).coerceAtLeast(1)
        lastTickLived = now
        glide?.takeIf { it.isMoving }?.step(elapsed)?.let { next ->
            glide = next
            if (riding == null) moveDummy(next)
        }
        // After the step: a model walking beside its owner is drawn where the glide has just brought it.
        if (riding != null && model != null) followBody()
        if (!walking) return
        ticksSincePosition++
        if (ticksSincePosition >= IDLE_AFTER_TICKS) setWalking(false)
    }

    private fun moveDummy(glide: Glide) {
        val at = glide.at
        api.place(dummy, Location(player.world, at.x, at.y, at.z, at.yaw, 0f))
    }

    private fun Location.toGlidePoint() = GlidePoint(x, y, z, yaw)

    private fun setWalking(isWalking: Boolean) {
        if (walking == isWalking) return
        walking = isWalking
        api.setWalking(dummy, isWalking)
    }

    /** Shows the model to a player other than its owner. Called by name from [btcrenaud.cosmetics.service.ViewerBridge]. */
    fun addViewer(viewerId: UUID) {
        viewer(viewerId)?.let { api.show(dummy, it, true) }
    }

    /** Takes the model away from a viewer added by [addViewer]. */
    fun removeViewer(viewerId: UUID) {
        viewer(viewerId)?.let { api.show(dummy, it, false) }
    }

    // The owner always sees his own model; a viewer who left has nothing to be shown or hidden.
    private fun viewer(viewerId: UUID): Player? = if (viewerId == player.uniqueId) null else Bukkit.getPlayer(viewerId)

    /** The model plays its idle animation for good. Called by name from [btcrenaud.cosmetics.service.WornModelBridge]. */
    fun holdIdle() {
        idleOnly = true
        setWalking(false)
    }

    override fun addPassenger(entity: FakeEntity) {}

    override fun removePassenger(entity: FakeEntity) {}

    override fun contains(entityId: Int): Boolean = entityId == this.entityId

    override fun dispose() {
        model?.let { spawned -> riding?.release(spawned) }
        api.destroy(dummy, model)
        model = null
        super.dispose()
    }

    private companion object {
        // Technical values, as in BetterModelExtension's MovementIdleRule: a step below 1 cm is not a walk, and
        // 3 ticks without a position is a stop, not the gap between two sends.
        const val MOVE_THRESHOLD = 0.01
        const val IDLE_AFTER_TICKS = 3

        // A game tick: the teleport duration of a display is given in milliseconds and counted in ticks.
        const val MILLIS_PER_TICK = 50L

        fun moved(from: Location, to: Location): Boolean {
            val dx = to.x - from.x
            val dz = to.z - from.z
            return dx * dx + dz * dz > MOVE_THRESHOLD * MOVE_THRESHOLD
        }
    }
}

/**
 * The item_display that stands for a ModelEngine cosmetic that cannot be drawn (see [FallbackReason]): it shows [item]
 * from its spawn, then takes the data of its definition like any item_display.
 */
internal class FallbackItemDisplay(player: Player, val item: Item) : ItemDisplayEntity(player) {
    override fun spawn(location: PositionProperty) {
        super.spawn(location)
        consumeProperties(ItemProperty(item))
    }
}

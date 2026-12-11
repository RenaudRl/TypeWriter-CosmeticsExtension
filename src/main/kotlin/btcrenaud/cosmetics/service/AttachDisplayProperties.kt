package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.attach.AttachStyle
import btcrenaud.cosmetics.entries.BoneTurn
import com.typewritermc.core.utils.point.Vector
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import com.typewritermc.engine.paper.entry.entries.EntityProperty
import com.typewritermc.entity.entries.entity.WrapperFakeEntity
import com.typewritermc.entity.entries.data.minecraft.display.InterpolationDurationProperty
import com.typewritermc.entity.entries.data.minecraft.display.Scale3DProperty
import com.typewritermc.entity.entries.data.minecraft.display.TranslationProperty
import java.time.Duration

/**
 * Turns an [AttachStyle] into the display properties of EntityExtension. Kept apart so that only this file needs the
 * extension: a server without it loses the styling, not the cosmetics (the caller guards the call).
 */
internal object AttachDisplayProperties {
    // A tick is 50 ms: the display's teleport duration is stored in ticks and read back from the duration.
    private const val MILLIS_PER_TICK = 50L

    /**
     * Whether [entity] is drawn on the client entity that holds its id, so that SetPassengers on that id carries it. A
     * BetterModel model is not: its id is its hitbox, and its bones are separate display entities.
     */
    fun canBeMounted(entity: FakeEntity): Boolean = runCatching { entity is WrapperFakeEntity }.getOrDefault(false)

    /**
     * [AttachEntityFactory.rideOwner][btcrenaud.cosmetics.attach.AttachEntityFactory.rideOwner]: an EntityExtension
     * model rides as it is; a BetterModel or ModelEngine model rides by its displays once told to (see
     * [WornModelBridge.riderIds]), and turns with the look of its owner unless [turn] asks for his body.
     */
    fun rideOwner(entity: FakeEntity, worn: WornModelBridge, turn: BoneTurn = BoneTurn.HEAD): Boolean {
        if (canBeMounted(entity)) return true
        if (!worn.rideOwner(entity)) return false
        if (turn == BoneTurn.BODY) worn.turnWithBody(entity)
        return true
    }

    /** Sets the teleport duration of [entity] to [ticks] (0 = a position is taken at once, no glide); a failure keeps the glide it had. */
    fun glide(entity: FakeEntity, ticks: Int) {
        runCatching { entity.consumeProperties(InterpolationDurationProperty(Duration.ofMillis(ticks.coerceAtLeast(0) * MILLIS_PER_TICK))) }
    }

    fun of(style: AttachStyle): List<EntityProperty> = buildList {
        if (style.scale != 1.0) add(Scale3DProperty(Vector(style.scale, style.scale, style.scale)))
        style.translation?.let { add(TranslationProperty(Vector(it.x, it.y, it.z))) }
        if (style.teleportTicks > 0) add(InterpolationDurationProperty(Duration.ofMillis(style.teleportTicks * MILLIS_PER_TICK)))
    }
}

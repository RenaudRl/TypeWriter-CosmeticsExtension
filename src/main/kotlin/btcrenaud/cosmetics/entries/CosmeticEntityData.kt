package btcrenaud.cosmetics.entries

import btcrenaud.cosmetics.service.CosmeticDisplayService
import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.entries.emptyRef
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.core.utils.point.Vector
import com.typewritermc.engine.paper.entry.entries.EntityData
import com.typewritermc.engine.paper.entry.entries.EntityDefinitionEntry
import com.typewritermc.engine.paper.entry.entries.EntityProperty
import com.typewritermc.engine.paper.entry.entity.SinglePropertyCollectorSupplier
import org.bukkit.entity.Player
import java.util.Optional
import kotlin.reflect.KClass

/**
 * EntityData entry that allows attaching cosmetics to entity definitions.
 * Can be used with EntityExtension entities or BetterModel entities to display
 * cosmetics attached to them (like backpacks, wings, halos, etc.).
 */
@Entry(
    "cosmetic_entity_data",
    "Attach cosmetics to an entity definition",
    Colors.ORANGE,
    "mdi:tshirt-crew"
)
@Tags("cosmetic_entity_data", "entity_data")
class CosmeticEntityData(
    override val id: String = "",
    override val name: String = "",
    
    @Help("Reference to the cosmetic definition to display on this entity")
    val cosmetic: Ref<CosmeticDefinitionEntry> = emptyRef(),
    
    @Help("Override the offset position for this specific entity attachment")
    val offsetOverride: Vector? = null,
    
    @Help("Override the rotation offset for this specific entity attachment")
    val rotationOverride: Vector? = null,
    
    @Help("Override the rotation mode for this specific entity attachment")
    val rotationModeOverride: RotationMode? = null,
    
    override val priorityOverride: Optional<Int> = Optional.empty(),
) : EntityData<CosmeticAttachmentProperty> {
    
    override fun type(): KClass<CosmeticAttachmentProperty> = CosmeticAttachmentProperty::class
    
    override fun build(player: Player): CosmeticAttachmentProperty {
        val cosmeticDef = cosmetic.get()
        return CosmeticAttachmentProperty(
            cosmeticRef = cosmetic,
            cosmeticId = cosmeticDef?.id ?: "",
            offset = offsetOverride ?: cosmeticDef?.offset ?: Vector.ZERO,
            rotationOffset = rotationOverride ?: cosmeticDef?.rotationOffset ?: Vector.ZERO,
            rotationMode = rotationModeOverride ?: cosmeticDef?.rotationMode ?: RotationMode.RELATIVE_TO_BODY
        )
    }
}

/**
 * Property that holds cosmetic attachment data for an entity.
 */
data class CosmeticAttachmentProperty(
    val cosmeticRef: Ref<CosmeticDefinitionEntry>,
    val cosmeticId: String,
    val offset: Vector,
    val rotationOffset: Vector,
    val rotationMode: RotationMode
) : EntityProperty {
    companion object : SinglePropertyCollectorSupplier<CosmeticAttachmentProperty>(CosmeticAttachmentProperty::class)
}

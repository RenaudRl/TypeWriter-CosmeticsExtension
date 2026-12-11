package btcrenaud.cosmetics.entries

import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.entries.Query
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.entries.emptyRef
import com.typewritermc.core.extension.annotations.Colored
import com.typewritermc.core.extension.annotations.Default
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Max
import com.typewritermc.core.extension.annotations.Min
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.core.utils.point.Vector
import com.typewritermc.engine.paper.entry.Criteria
import com.typewritermc.engine.paper.entry.ManifestEntry
import com.typewritermc.engine.paper.entry.entries.EntityDefinitionEntry
import com.typewritermc.engine.paper.utils.item.Item
import com.typewritermc.engine.paper.utils.item.SerializedItem
import org.bukkit.Material
import org.bukkit.Particle

@Entry(
    "cosmetic_definition",
    "Define a 3D Cosmetic",
    Colors.ORANGE,
    "mdi:tshirt-crew"
)
@Tags("cosmetics", "definition")
class CosmeticDefinitionEntry(
    override val id: String = "",
    override val name: String = "",

    @Help("Name of the cosmetic shown to players. Blank = the entry name (a snake_case id) is shown.")
    val displayName: String = "",

    @Help("Unique cosmetic identifier")
    val cosmeticId: String = "",
    
    @Help(
        "The player owns this cosmetic while they hold this permission. " +
            "Empty = no ownership through a permission (it is not 'free for everyone').",
    )
    val permission: String = "",

    @Help("Rarity tier of this cosmetic, used for display and for the shop price grid.")
    val rarity: CosmeticRarity = CosmeticRarity.COMMON,

    @Help("Theme family this cosmetic belongs to (free text, e.g. 'metal', 'bornia', 'tier'). Empty = none.")
    val family: String = "",

    @Help(
        "Group key shared by the colour variants of one cosmetic, so the menu can gather them (e.g. 'epee_bornia'). " +
            "Empty = not grouped. Each variant stays its own definition: the group has no effect on ownership.",
    )
    val variantGroup: String = "",

    @Help(
        "How a player obtains this cosmetic, shown by the menu (e.g. 'Blacksmith quest', 'Shop'). " +
            "Free text, MiniMessage allowed. Empty = nothing is shown.",
    )
    @Colored
    val acquisition: String = "",

    @Help(
        "The player owns this cosmetic while all of these criteria are met. " +
            "Empty = no ownership through criteria.",
    )
    val unlockCriteria: List<Criteria> = emptyList(),

    @Help("Display priority in menu (lower = displayed first)")
    val priority: Int = 0,
    
    @Help(
        "Category entry (cosmetic_category) of this cosmetic, used for menu grouping. A page still holding the old text " +
            "(e.g. 'epee') is read as the category 'cosmetic_cat_epee'. Empty or unknown: this cosmetic is refused, with a log naming it.",
    )
    val category: Ref<CosmeticCategoryEntry> = emptyRef(),
    
    @Help("The 3D model entity to display.")
    val model: Ref<EntityDefinitionEntry> = emptyRef(),

    @Help(
        "Optional 1.21.4+ item_model key. When set with applicable items, this cosmetic " +
            "replaces the model on the real ItemStack instead of spawning an entity.",
    )
    val itemModel: String = "",

    @Help("Item types that can receive itemModel. An empty list keeps this definition as a free cosmetic.")
    val applicableItems: List<Item> = emptyList(),

    /**
     * CraftEngine item ids this cosmetic applies to, e.g. `armors:enderite_helmet`.
     *
     * **Why this exists next to [applicableItems] instead of reusing it.** An `Item` of the engine
     * describes an item to *build*; matching a worn one is a side effect of that description. A
     * CraftEngine item is not identified by its material or its components — it is identified by
     * **its id**, and nothing else on the stack is reliably its own. Recognising it through an
     * engine `Item` therefore compares the wrong thing, and does it silently: the cosmetic simply
     * stops applying, with no error to notice.
     *
     * The two lists are read together, this one first. Leaving it empty keeps the previous
     * behaviour exactly, so no existing page changes meaning.
     */
    @Help("CraftEngine item ids that can receive itemModel, e.g. `armors:enderite_helmet`. Checked before applicableItems.")
    val applicableCraftEngineIds: List<String> = emptyList(),

    /**
     * The WORN appearance, distinct from the model held in the hand.
     *
     * ## Why [itemModel] was not enough
     *
     * `item_model` only decides the rendering **in the hand and in the inventory**. What is seen on a
     * player's body comes from a different component altogether: `minecraft:equippable`, and its
     * `asset-id`, which designates the textures of `assets/<ns>/textures/entity/equipment/`.
     *
     * Without this field, a cosmetic applied to a diamond helmet changed its appearance in the
     * inventory and **not on the head**: the opposite of the intended effect, and the kind of defect
     * that only shows once equipped.
     *
     * The value is the one `armors.yml` declares under `equipment.asset-id` — `armors:enderite`,
     * `armors:void` — that is, the MATERIAL, not the piece: one asset dresses the helmet, the
     * chestplate, the leggings and the boots. Leaving it empty does not touch the equipment, which is
     * the right default for a weapon, which is not worn.
     */
    @Help("Worn appearance key (equippable component), e.g. `armors:enderite`. Empty = does not touch the equipment.")
    val equipmentAssetId: String = "",
    
    @Help("Rotation mode for the cosmetic.")
    val rotationMode: RotationMode = RotationMode.RELATIVE_TO_BODY,
    
    @Help("Offset from the player's position.")
    val offset: Vector = Vector.ZERO,

    @Help("Rotation offset (X=Pitch, Y=Yaw, Z=Roll) applied to the cosmetic.")
    val rotationOffset: Vector = Vector.ZERO,
    
    @Help("Particle effects attached to this cosmetic.")
    val particles: List<CosmeticParticleConfig> = emptyList(),
    
    @Help("Item representation in the menu.")
    val menuIcon: Item = SerializedItem(material = Material.PAPER),
    
    @Help("Custom data for specific implementations.")
    val customData: Map<String, String> = emptyMap(),
) : ManifestEntry {
    /** The name players read: [displayName], or the entry [name] while a legacy entry has none. */
    val label: String get() = displayName.ifBlank { name }

    /** The category entry of this definition, or null when [category] is empty or designates nothing. [findById] looks an entry up by id. */
    fun categoryEntry(findById: (String) -> CosmeticCategoryEntry? = ::findCategoryById): CosmeticCategoryEntry? =
        CosmeticCategoryMigration.resolve(category.id, findById)

    /** The key of [categoryEntry], or the raw reference of a broken definition (which the catalogue refuses anyway). */
    fun categoryKey(findById: (String) -> CosmeticCategoryEntry? = ::findCategoryById): String =
        categoryEntry(findById)?.key ?: category.id

    /** [categoryKey] as a property, for the readers that used the string `category` before it became a reference. */
    val categoryId: String get() = categoryKey()

    /**
     * True for armor/tool cosmetics rendered through the real ItemStack item_model component.
     *
     * ⚠ **[applicableCraftEngineIds] counts here exactly like [applicableItems]**, and forgetting it
     * would not have produced a simple non-application. This property is what routes everything
     * else: `CosmeticItemModelService` discards the definitions that make it false, and
     * `CosmeticDisplayService` then treats the definition as an **entity** cosmetic — it would make
     * a floating 3D model appear instead of replacing the model of the item. The defect would have
     * shown in game as a "broken" cosmetic, with no error pointing to this line.
     */
    val isItemModelCosmetic: Boolean
        get() = (itemModel.isNotBlank() || equipmentAssetId.isNotBlank()) &&
            (applicableItems.isNotEmpty() || applicableCraftEngineIds.isNotEmpty())

    /**
     * True when the cosmetic is displayed by an entity that follows the player. A cosmetic without a model (nameplate,
     * name outline) is rendered elsewhere: treating it as an entity failed every tick, with a warning.
     */
    val isEntityCosmetic: Boolean
        get() = !isItemModelCosmetic && model.isSet
}

// The KClass overload, not the inline reified one: it stays valid when called from a scheduler task (see CosmeticsSettingsEntry.read).
private fun findCategoryById(id: String): CosmeticCategoryEntry? = Query.findById(CosmeticCategoryEntry::class, id)

enum class RotationMode {
    @Help("Cosmetic rotates with the player's body (useful for backpacks, wings).")
    RELATIVE_TO_BODY,
    @Help("Cosmetic rotates with the player's head (useful for hats, glasses).")
    RELATIVE_TO_HEAD,
    @Help("Cosmetic rotation is fixed (does not rotate with player).")
    FIXED,
}

enum class CosmeticRarity {
    @Help("Common tier (lowest).")
    COMMON,
    @Help("Uncommon tier.")
    UNCOMMON,
    @Help("Rare tier.")
    RARE,
    @Help("Epic tier.")
    EPIC,
    @Help("Legendary tier.")
    LEGENDARY,
    @Help("Mythic tier (highest). Shown with the label and colour of the Mythic rarity field of the cosmetics settings.")
    MYTHIC,
}

data class CosmeticParticleConfig(
    @Help("Type of particle.")
    val type: Particle = Particle.FLAME,
    @Help("Offset from the cosmetic's center.")
    val offset: Vector = Vector.ZERO,
    @Help(
        "Direction in which the particles leave, multiplied by their speed in blocks per tick (a campfire smoke rises at 0.07). " +
            "For an attached cosmetic it is given in the frame of the model (X left, Y up, Z forward) and turns with it, so (0, 1, -0.3) " +
            "rises and drifts behind it whichever way the player faces. Zero (the default): no direction, the particles do not move " +
            "by themselves. A directed particle is sent one by one, so Count is then the number of particles per spawn. " +
            "With a speed of 0 a direction does not move the particles: give a Speed too."
    )
    val direction: Vector = Vector.ZERO,
    @Help("Number of particles to spawn per interval (0 to 50).")
    @Min(0)
    @Max(50)
    @Default("1")
    val count: Int = 1,
    @Help("Speed of the particles. With a direction: blocks per tick along it.")
    val speed: Double = 0.0,
    @Help("Interval in ticks between particle spawns.")
    val interval: Int = 5,
)

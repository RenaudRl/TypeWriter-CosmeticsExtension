package btcrenaud.cosmetics.entries

import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.entries.emptyRef
import com.typewritermc.core.extension.annotations.Default
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Max
import com.typewritermc.core.extension.annotations.Min
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.engine.paper.entry.ManifestEntry
import com.typewritermc.engine.paper.utils.item.Item
import com.typewritermc.engine.paper.utils.item.SerializedItem
import org.bukkit.Material
import org.bukkit.inventory.EquipmentSlot

@Entry(
    "cosmetic_category",
    "Definition of a cosmetic category (e.g. Hats, Capes)",
    Colors.CYAN,
    "mdi:shape"
)
@Tags("cosmetics", "category")
class CosmeticCategoryEntry(
    override val id: String = "",
    override val name: String = "",

    @Help("Name of the category shown to players. Empty = the entry name (snake_case identifier) is shown.")
    val displayName: String = "",

    @Help("Icon of the category in the main menu")
    val icon: Item = SerializedItem(material = Material.PAPER),

    @Help("Display order of the category")
    val priority: Int = 0,

    @Help(
        "Let the cosmetics of this category create the item's equippable component when it has none of its own. " +
            "Turn it on for elytra: a vanilla elytra is worn through a component its item data does not carry, so " +
            "without it the worn appearance is never written. Vanilla armour pieces (helmet, chestplate, leggings, boots) " +
            "do not need it: their component is created with the slot of their material anyway. Leave it off everywhere " +
            "else: creating one makes an item equippable that never was."
    )
    @Default("false")
    val createsEquippable: Boolean = false,

    // --- Attached categories. NONE keeps the behaviour every existing category has. ---

    @Help(
        "Attach mode of the cosmetics of this category. NONE = default behaviour, all attach settings are ignored. " +
            "Other than NONE, the offset and rotation of the cosmetic definition are ignored: those of the category are used.",
    )
    val attachMode: AttachMode = AttachMode.NONE,

    @Help("Where the model comes from. ENTITY = the model of the cosmetic definition; NONE = particles only (refused with ORBIT, FLOAT and FOLLOW).")
    val modelSource: AttachModelSource = AttachModelSource.ENTITY,

    @Help("Condition for the category to be drawn: a worn item, or another equipped category. Read on one level only.")
    val dependency: AttachDependencyKind = AttachDependencyKind.NONE,

    @Help("COSMETIC dependency: the category that must have an equipped cosmetic. Refused if it is this category itself or if it is empty.")
    val dependencyCategory: Ref<CosmeticCategoryEntry> = emptyRef(),

    @Help("WORN_ITEM dependency: the equipment slot where the item must be.")
    val dependencySlot: EquipmentSlot = EquipmentSlot.CHEST,

    @Help(
        "WORN_ITEM dependency: accepted CraftEngine ids (e.g. `armors:enderite_chestplate`) or materials (e.g. `diamond_chestplate`). " +
            "Empty list = any item in the slot.",
    )
    val dependencyItems: List<String> = emptyList(),

    @Help(
        "Offset to the player's left, in blocks (from -3 to 3). BONE and ORBIT: player frame " +
            "(X = left, Y = up, Z = forward; BONE: measured from the top of the head, where the model is placed; ORBIT: places the pivot of the model, " +
            "the centre of the orbit its animation describes, in the frame of the player's body; keep X and Z close to 0 for ORBIT: a crown centred on the head, " +
            "whose Y sets the height from the feet, does not cut through the player when turning around, whereas an offset pivot crosses the head on a half turn); " +
            "FLOAT: player frame for an animated model, which rides the player and turns with the body (Y from the feet); world axes for a plain item. " +
            "Out of range, the value is clamped into the range.",
    )
    @Min(-3)
    @Max(3)
    @Default("0.0")
    val offsetX: Double = 0.0,

    @Help("Upward offset, in blocks (from -3 to 3). Same frame as the leftward offset.")
    @Min(-3)
    @Max(3)
    @Default("0.0")
    val offsetY: Double = 0.0,

    @Help("Forward offset, in blocks (from -3 to 3). Same frame as the leftward offset.")
    @Min(-3)
    @Max(3)
    @Default("0.0")
    val offsetZ: Double = 0.0,

    @Help("Scale of the model, from 0.1 to 4. 1 = size of the entity definition, left as is.")
    @Min(0)
    @Max(4)
    @Default("1.0")
    val scale: Double = 1.0,

    @Help(
        "BONE: which yaw of the player the carried model turns with. HEAD (default) = his look, the model is never behind his head; " +
            "BODY = his body, which the game keeps up to 50 degrees behind the head (the model then looks askew from outside when he stands still after a half-turn). " +
            "The other modes ignore this setting.",
    )
    val boneTurn: BoneTurn = BoneTurn.HEAD,

    @Help(
        "FLOAT with a plain item: amplitude of the vertical sway, in blocks (from 0 to 1). 0 = no sway. " +
            "A BetterModel or ModelEngine model in FLOAT sways by its own animation and ignores this setting.",
    )
    @Min(0)
    @Max(1)
    @Default("0.1")
    val bobAmplitude: Double = 0.1,

    @Help("FLOAT with a plain item: duration of one full sway, in ticks (from 10 to 400; 20 ticks = 1 second).")
    @Min(10)
    @Max(400)
    @Default("60")
    val bobPeriodTicks: Int = 60,

    @Help(
        "ORBIT with a plain item: radius of the circle around the centre set by the offsets, in blocks (from 0 to 3). " +
            "A BetterModel or ModelEngine model in ORBIT turns by its own animation and ignores this setting.",
    )
    @Min(0)
    @Max(3)
    @Default("0.8")
    val orbitRadius: Double = 0.8,

    @Help("ORBIT with a plain item: duration of one full turn, in ticks (from 10 to 400; 20 ticks = 1 second).")
    @Min(10)
    @Max(400)
    @Default("80")
    val orbitPeriodTicks: Int = 80,

    @Help(
        "FOLLOW: resting place of the companion, in blocks (from -3 to 3), along the direction of the player's gaze. " +
            "Positive = a bit in front of the player, so it can be seen; negative = behind.",
    )
    @Min(-3)
    @Max(3)
    @Default("0.6")
    val followAhead: Double = 0.6,

    @Help("FOLLOW: resting place of the companion, in blocks (from -3 to 3), to the side. Positive = to the player's right, negative = to the left.")
    @Min(-3)
    @Max(3)
    @Default("0.8")
    val followSide: Double = 0.8,

    @Help(
        "FOLLOW: radius of the comfort zone, in blocks (from 1 to 8). As long as the companion stays in this zone around the player " +
            "(and beyond the minimum distance), it does not move: it plays its idle animation. Keep it below the teleport distance.",
    )
    @Min(1)
    @Max(8)
    @Default("3.0")
    val followComfortRadius: Double = 3.0,

    @Help(
        "FOLLOW: minimum distance to the player, in blocks (from 0 to 3). Closer than this, the companion gets in the player's way: " +
            "it moves to its resting place. Keep it below the distance of its resting place. 0 = never.",
    )
    @Min(0)
    @Max(3)
    @Default("0.8")
    val followMinDistance: Double = 0.8,

    @Help("FOLLOW: maximum speed of the companion, in blocks per tick (from 0.05 to 2; 0.4 = 8 blocks per second). Keep it above the player's sprint speed (0.28).")
    @Min(0)
    @Max(2)
    @Default("0.4")
    val followMaxSpeed: Double = 0.4,

    @Help(
        "FOLLOW: smoothing time of the companion, in ticks (from 1 to 40). Once it has set off, it heads to its resting place, speeding up and slowing down " +
            "gently, without stopping while the player runs. The higher the value, the more gently it starts and the more it lags behind a running player " +
            "(roughly this duration multiplied by the player's speed); 1 = almost no smoothing.",
    )
    @Min(1)
    @Max(40)
    @Default("8.0")
    val followSmoothTicks: Double = 8.0,

    @Help("FOLLOW: beyond this distance from its resting place, in blocks (from 4 to 48), the companion is placed back there directly instead of walking.")
    @Min(4)
    @Max(48)
    @Default("12.0")
    val followTeleportDistance: Double = 12.0,
) : ManifestEntry {
    /** The name players read: [displayName], or the entry [name] while a legacy entry has none. */
    val label: String get() = displayName.ifBlank { name }

    /** The key cosmetics are grouped and equipped under: the entry id, or its name when it has no id. */
    val key: String get() = id.ifBlank { name }

    companion object {
        /** Prefix of the category ids (`cosmetic_cat_<type>`); the migration of an old category string builds on it. */
        const val ID_PREFIX = "cosmetic_cat_"
    }
}

/** Reads the `category` reference of a cosmetic definition, including the old plain-string form of pages written before it was a reference. */
object CosmeticCategoryMigration {
    /**
     * The category [reference] designates: the entry whose id is [reference], else the entry whose id is
     * `cosmetic_cat_<reference in lower case>` (the old string `Misc` is `cosmetic_cat_misc`). Null when the reference
     * is blank or designates nothing, which refuses the definition.
     */
    fun <C : Any> resolve(reference: String, findById: (String) -> C?): C? {
        if (reference.isBlank()) return null
        return findById(reference) ?: findById(CosmeticCategoryEntry.ID_PREFIX + reference.trim().lowercase())
    }
}

package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import org.bukkit.inventory.EquipmentSlot

/** Marks, in [OriginalAppearance.equipmentModel], an item that had no worn appearance before the cosmetic. */
internal const val NO_EQUIPMENT = ""

/**
 * Marks, in [OriginalAppearance.equipmentModel], an item that had no `equippable` component of its own before the
 * cosmetic created one (an elytra), so that the removal takes the component away instead of leaving it without model.
 * "!" is not a valid namespaced key, so it can never be confused with a real model.
 */
internal const val NO_COMPONENT = "!"

/**
 * Whether a cosmetic may create the `equippable` component an item lacks. A vanilla elytra is worn through a
 * component that comes from the item prototype and is absent from the item's own data: without creating it, the
 * worn appearance of an elytra cosmetic would never be written. Everywhere else the component also carries the
 * slot, and creating one would make an item equippable that never was.
 */
internal enum class EquippableWrite { ONLY_EXISTING, CREATE_WHEN_ABSENT }

/** The write a cosmetic of [category] may do: its [CosmeticCategoryEntry.createsEquippable] flag decides, never its id. */
internal fun equippableWriteOf(category: CosmeticCategoryEntry?): EquippableWrite =
    if (category?.createsEquippable == true) EquippableWrite.CREATE_WHEN_ABSENT else EquippableWrite.ONLY_EXISTING

/** The slots of worn armour: an item that goes there is equippable by nature, so a skin may create the component it lacks. */
internal val ARMOUR_SLOTS = setOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)

/**
 * The write allowed on one item: the category's [fromCategory] (elytra), or creation for an item whose material goes in an
 * armour slot ([materialSlot], `Material.getEquipmentSlot`). A vanilla armour piece takes its `equippable` component from the
 * item prototype, so its meta reports none, and without this its worn appearance would never be written.
 */
internal fun equippableWriteFor(fromCategory: EquippableWrite, materialSlot: EquipmentSlot?): EquippableWrite =
    if (fromCategory == EquippableWrite.CREATE_WHEN_ABSENT || materialSlot in ARMOUR_SLOTS) EquippableWrite.CREATE_WHEN_ABSENT
    else EquippableWrite.ONLY_EXISTING

/** The slot of a component created for an item of [materialSlot]: its own armour slot, else CHEST (the elytra rule). */
internal fun createdComponentSlot(materialSlot: EquipmentSlot?): EquipmentSlot =
    materialSlot?.takeIf { it in ARMOUR_SLOTS } ?: EquipmentSlot.CHEST

/** What an item shows: its item model, and its worn appearance when it has an `equippable` component at all. */
internal data class Appearance(val itemModel: String?, val hasEquippable: Boolean, val equipmentModel: String?)

/**
 * What to put back. [itemModel] is always the model the item had, so a cosmetic that only changes the worn
 * appearance cannot erase the item's own model on removal. [equipmentModel] null = the cosmetic did not
 * touch the worn appearance, [NO_EQUIPMENT] = it had none, [NO_COMPONENT] = it had no component at all.
 */
internal data class OriginalAppearance(val itemModel: String?, val equipmentModel: String?)

/**
 * Whether the cosmetic's appearance is already on this item, so that a refresh has nothing to write. The
 * worn appearance counts only for an item that can wear one ([write] says whether it may be created): a sword
 * never will, and must not be rewritten at every refresh for that.
 */
internal fun Appearance.shows(
    itemModel: String?,
    equipmentModel: String?,
    write: EquippableWrite = EquippableWrite.ONLY_EXISTING,
): Boolean {
    val wearsAppearance = hasEquippable || write == EquippableWrite.CREATE_WHEN_ABSENT
    return (itemModel == null || this.itemModel == itemModel) &&
        (equipmentModel == null || !wearsAppearance || this.equipmentModel == equipmentModel)
}

/**
 * This appearance with the cosmetic on it, and what [restored] needs to undo it. The worn appearance is
 * only replaced where the item already has the component, unless [write] allows creating it.
 */
internal fun Appearance.dressed(
    itemModel: String?,
    equipmentModel: String?,
    write: EquippableWrite = EquippableWrite.ONLY_EXISTING,
): Pair<Appearance, OriginalAppearance> {
    val touchesEquipment = equipmentModel != null && (hasEquippable || write == EquippableWrite.CREATE_WHEN_ABSENT)
    val original = OriginalAppearance(
        itemModel = this.itemModel,
        equipmentModel = when {
            !touchesEquipment -> null
            !hasEquippable -> NO_COMPONENT
            else -> this.equipmentModel ?: NO_EQUIPMENT
        },
    )
    val dressed = copy(
        itemModel = itemModel ?: this.itemModel,
        hasEquippable = hasEquippable || touchesEquipment,
        equipmentModel = if (touchesEquipment) equipmentModel else this.equipmentModel,
    )
    return dressed to original
}

/** This appearance with [original] put back. */
internal fun Appearance.restored(original: OriginalAppearance): Appearance {
    if (original.equipmentModel == NO_COMPONENT) {
        return copy(itemModel = original.itemModel, hasEquippable = false, equipmentModel = null)
    }
    val equipment = when {
        original.equipmentModel == null || !hasEquippable -> equipmentModel
        original.equipmentModel == NO_EQUIPMENT -> null
        else -> original.equipmentModel
    }
    return copy(itemModel = original.itemModel, equipmentModel = equipment)
}

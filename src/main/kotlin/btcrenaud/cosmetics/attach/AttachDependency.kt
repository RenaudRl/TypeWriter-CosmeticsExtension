package btcrenaud.cosmetics.attach

import btcrenaud.cosmetics.entries.AttachDependencyKind
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.service.CraftEngineItemBridge
import org.bukkit.entity.Player
import org.bukkit.inventory.EquipmentSlot

/** What the dependency check reads of a worn item: its CraftEngine id (null when it is not one) and its material key, e.g. `diamond_chestplate`. */
internal data class WornItem(val customId: String?, val materialKey: String) {
    fun matches(wanted: String): Boolean {
        val id = wanted.trim()
        return customId.equals(id, ignoreCase = true) || materialKey == id.removePrefix("minecraft:").lowercase()
    }
}

/** The worn item in [slot], or null for an empty slot. Read on the player's own thread. */
internal fun Player.wornItem(slot: EquipmentSlot): WornItem? {
    val item = inventory.getItem(slot)
    if (item.type.isAir) return null
    return WornItem(CraftEngineItemBridge.idOf(item), item.type.key.key)
}

/** whether the dependency of an attached category holds. */
internal object AttachDependency {
    /**
     * Whether [category] may be drawn. A COSMETIC dependency is met as soon as the designated category has an equipped
     * cosmetic ([equippedCategoryKeys]), whatever that category itself depends on: one level is read, so two categories
     * that need each other cannot loop. A WORN_ITEM dependency with no listed item is met by any item in the slot.
     */
    fun isMet(category: CosmeticCategoryEntry, worn: (EquipmentSlot) -> WornItem?, equippedCategoryKeys: Set<String>): Boolean =
        when (category.dependency) {
            AttachDependencyKind.NONE -> true
            AttachDependencyKind.COSMETIC -> category.dependencyCategory.id in equippedCategoryKeys
            AttachDependencyKind.WORN_ITEM -> worn(category.dependencySlot)?.let { item ->
                category.dependencyItems.isEmpty() || category.dependencyItems.any(item::matches)
            } == true
        }
}

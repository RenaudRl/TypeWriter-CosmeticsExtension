package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachDependency
import btcrenaud.cosmetics.attach.WornItem
import btcrenaud.cosmetics.entries.AttachDependencyKind
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import com.typewritermc.core.entries.Ref
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.bukkit.inventory.EquipmentSlot

/** the dependency of an attached category, read on one level only. */
class AttachDependencySpec : FunSpec({
    fun worn(vararg items: Pair<EquipmentSlot, WornItem>): (EquipmentSlot) -> WornItem? = items.toMap()::get

    fun wornItem(material: String, customId: String? = null) = WornItem(customId, material)

    fun needing(slot: EquipmentSlot, vararg items: String) = CosmeticCategoryEntry(
        id = "capes", attachMode = AttachMode.BONE, dependency = AttachDependencyKind.WORN_ITEM,
        dependencySlot = slot, dependencyItems = items.toList(),
    )

    fun needingCategory(id: String, target: String) = CosmeticCategoryEntry(
        id = id, attachMode = AttachMode.BONE, dependency = AttachDependencyKind.COSMETIC,
        dependencyCategory = Ref(target, CosmeticCategoryEntry::class),
    )

    test("a category without a dependency is always met") {
        AttachDependency.isMet(CosmeticCategoryEntry(attachMode = AttachMode.BONE), worn(), emptySet()) shouldBe true
    }

    test("WORN_ITEM is met by a CraftEngine id in the slot, whatever its case") {
        val category = needing(EquipmentSlot.CHEST, "armors:enderite_chestplate")

        AttachDependency.isMet(category, worn(EquipmentSlot.CHEST to wornItem("netherite_chestplate", "Armors:Enderite_Chestplate")), emptySet()) shouldBe true
    }

    test("WORN_ITEM is met by a material in the slot, with or without the minecraft namespace") {
        val diamond = worn(EquipmentSlot.CHEST to wornItem("diamond_chestplate"))

        AttachDependency.isMet(needing(EquipmentSlot.CHEST, "diamond_chestplate"), diamond, emptySet()) shouldBe true
        AttachDependency.isMet(needing(EquipmentSlot.CHEST, "minecraft:DIAMOND_CHESTPLATE"), diamond, emptySet()) shouldBe true
    }

    test("WORN_ITEM is not met by another item, an empty slot, or the right item in another slot") {
        val category = needing(EquipmentSlot.CHEST, "armors:enderite_chestplate", "diamond_chestplate")

        AttachDependency.isMet(category, worn(EquipmentSlot.CHEST to wornItem("iron_chestplate")), emptySet()) shouldBe false
        AttachDependency.isMet(category, worn(), emptySet()) shouldBe false
        AttachDependency.isMet(category, worn(EquipmentSlot.LEGS to wornItem("diamond_chestplate")), emptySet()) shouldBe false
    }

    test("WORN_ITEM with an empty list is met by any worn item and only by one") {
        val category = needing(EquipmentSlot.HEAD)

        AttachDependency.isMet(category, worn(EquipmentSlot.HEAD to wornItem("carved_pumpkin")), emptySet()) shouldBe true
        AttachDependency.isMet(category, worn(), emptySet()) shouldBe false
    }

    test("COSMETIC is met while the designated category has an equipped cosmetic") {
        val category = needingCategory("capes", "hats")

        AttachDependency.isMet(category, worn(), setOf("hats")) shouldBe true
        AttachDependency.isMet(category, worn(), setOf("boots")) shouldBe false
        AttachDependency.isMet(category, worn(), emptySet()) shouldBe false
    }

    test("COSMETIC reads one level: the designated category counts as soon as it has an equipped cosmetic, whatever it depends on") {
        // capes needs hats, hats needs boots, and nothing is worn on the boots: capes is still met.
        AttachDependency.isMet(needingCategory("capes", "hats"), worn(), setOf("hats")) shouldBe true
        // Two categories that need each other are both met once both are equipped: no cycle to resolve.
        AttachDependency.isMet(needingCategory("a", "b"), worn(), setOf("a", "b")) shouldBe true
        AttachDependency.isMet(needingCategory("b", "a"), worn(), setOf("a", "b")) shouldBe true
    }
})

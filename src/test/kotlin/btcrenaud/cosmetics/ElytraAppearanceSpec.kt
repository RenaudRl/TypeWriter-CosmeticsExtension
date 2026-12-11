package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.service.Appearance
import btcrenaud.cosmetics.service.EquippableWrite
import btcrenaud.cosmetics.service.dressed
import btcrenaud.cosmetics.service.equippableWriteOf
import btcrenaud.cosmetics.service.restored
import btcrenaud.cosmetics.service.shows
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * A vanilla elytra gets its `equippable` component from the item prototype, not from its own data, so the item
 * meta reports no component at all: the worn appearance of an elytra cosmetic has to create it, and the removal
 * has to take it away again.
 */
class ElytraAppearanceSpec : FunSpec({

    val vanillaElytra = Appearance(itemModel = null, hasEquippable = false, equipmentModel = null)
    val create = EquippableWrite.CREATE_WHEN_ABSENT

    context("6.1 the worn appearance of an elytra") {
        test("6.1 a vanilla elytra gets the cosmetic's worn appearance, the component being created") {
            val (dressed, _) = vanillaElytra.dressed("example:wings_item", "example:wings_worn", create)

            dressed shouldBe Appearance("example:wings_item", hasEquippable = true, equipmentModel = "example:wings_worn")
        }

        test("6.1 a vanilla elytra does not yet show the cosmetic, so a refresh dresses it") {
            vanillaElytra.shows("example:wings_item", "example:wings_worn", create) shouldBe false
        }

        test("6.1 once dressed, the elytra shows the cosmetic and a refresh writes nothing") {
            val (dressed, _) = vanillaElytra.dressed("example:wings_item", "example:wings_worn", create)

            dressed.shows("example:wings_item", "example:wings_worn", create) shouldBe true
        }

        test("6.1 an item that is not allowed the component keeps the previous rule: no worn appearance is invented") {
            val sword = Appearance(itemModel = null, hasEquippable = false, equipmentModel = null)

            val (dressed, _) = sword.dressed("example:sword", "example:wings_worn", EquippableWrite.ONLY_EXISTING)

            dressed shouldBe Appearance("example:sword", hasEquippable = false, equipmentModel = null)
            sword.shows("example:sword", "example:wings_worn", EquippableWrite.ONLY_EXISTING) shouldBe false
        }

        test("6.1 an elytra that already has its own component only gets its model replaced") {
            val ownComponent = Appearance(itemModel = "wings:elytra", hasEquippable = true, equipmentModel = "wings:base")

            val (dressed, _) = ownComponent.dressed(null, "example:wings_worn", create)

            dressed shouldBe Appearance("wings:elytra", hasEquippable = true, equipmentModel = "example:wings_worn")
        }
    }

    context("the category, not its id, decides whether the component may be created") {
        test("a category that creates the equippable component lets its cosmetics create it, whatever its id") {
            val wings = CosmeticCategoryEntry(id = "any_wings_category", createsEquippable = true)

            equippableWriteOf(wings) shouldBe EquippableWrite.CREATE_WHEN_ABSENT
        }

        test("a category with the old elytra id but without the flag only touches an existing component") {
            val legacyId = CosmeticCategoryEntry(id = "cosmetic_cat_elytre")

            equippableWriteOf(legacyId) shouldBe EquippableWrite.ONLY_EXISTING
        }

        test("a cosmetic without a category never creates the component") {
            equippableWriteOf(null) shouldBe EquippableWrite.ONLY_EXISTING
        }
    }

    context("6.2 the removal of the cosmetic") {
        test("6.2 a vanilla elytra gets its original appearance back and no component is left behind") {
            val (dressed, original) = vanillaElytra.dressed("example:wings_item", "example:wings_worn", create)

            dressed.restored(original) shouldBe vanillaElytra
        }

        test("6.2 an elytra with its own component gets its own worn model back") {
            val ownComponent = Appearance(itemModel = "wings:elytra", hasEquippable = true, equipmentModel = "wings:base")

            val (dressed, original) = ownComponent.dressed("example:wings_item", "example:wings_worn", create)

            dressed.restored(original) shouldBe ownComponent
        }

        test("6.2 an elytra whose own component had no model keeps a component without model") {
            val bare = Appearance(itemModel = null, hasEquippable = true, equipmentModel = null)

            val (dressed, original) = bare.dressed("example:wings_item", "example:wings_worn", create)

            dressed.restored(original) shouldBe bare
        }

        test("6.2 removing the cosmetic of an elytra that lost its component meanwhile leaves it without") {
            val (_, original) = vanillaElytra.dressed(null, "example:wings_worn", create)
            val strippedByAnotherPlugin = Appearance(itemModel = null, hasEquippable = false, equipmentModel = null)

            strippedByAnotherPlugin.restored(original) shouldBe vanillaElytra
        }
    }
})

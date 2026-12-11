package btcrenaud.cosmetics

import btcrenaud.cosmetics.service.Appearance
import btcrenaud.cosmetics.service.EquippableWrite
import btcrenaud.cosmetics.service.createdComponentSlot
import btcrenaud.cosmetics.service.dressed
import btcrenaud.cosmetics.service.equippableWriteFor
import btcrenaud.cosmetics.service.restored
import btcrenaud.cosmetics.service.shows
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.bukkit.inventory.EquipmentSlot

/**
 * A vanilla armour piece takes its `equippable` component from the item prototype, so its meta reports none: the worn
 * appearance of a skin has to create it with the slot of the piece, and the removal has to leave the piece as it was.
 */
class ArmourEquippableSpec : FunSpec({

    val armourSlots = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
    val vanillaPiece = Appearance(itemModel = null, hasEquippable = false, equipmentModel = null)

    context("the component may be created for each armour slot, whatever the category says") {
        armourSlots.forEach { slot ->
            test("$slot: a vanilla piece of this slot lets the skin create the component") {
                equippableWriteFor(EquippableWrite.ONLY_EXISTING, slot) shouldBe EquippableWrite.CREATE_WHEN_ABSENT
            }

            test("$slot: the created component takes this slot, not CHEST") {
                createdComponentSlot(slot) shouldBe slot
            }
        }
    }

    context("an item that is not worn as armour keeps the previous rule") {
        listOf(null, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND).forEach { slot ->
            test("$slot: no component is invented") {
                equippableWriteFor(EquippableWrite.ONLY_EXISTING, slot) shouldBe EquippableWrite.ONLY_EXISTING
            }
        }

        test("a category that creates the component still does, for an elytra or any other item, with the CHEST slot") {
            equippableWriteFor(EquippableWrite.CREATE_WHEN_ABSENT, null) shouldBe EquippableWrite.CREATE_WHEN_ABSENT
            equippableWriteFor(EquippableWrite.CREATE_WHEN_ABSENT, EquipmentSlot.HAND) shouldBe EquippableWrite.CREATE_WHEN_ABSENT
            createdComponentSlot(null) shouldBe EquipmentSlot.CHEST
            createdComponentSlot(EquipmentSlot.HAND) shouldBe EquipmentSlot.CHEST
        }
    }

    context("the skin of a vanilla piece, then its removal") {
        armourSlots.forEach { slot ->
            val write = equippableWriteFor(EquippableWrite.ONLY_EXISTING, slot)

            test("$slot: the worn appearance is written, then a refresh finds nothing to write") {
                val (dressed, _) = vanillaPiece.dressed("minecraft:golden_item", "cos55:ruby", write)

                dressed shouldBe Appearance("minecraft:golden_item", hasEquippable = true, equipmentModel = "cos55:ruby")
                vanillaPiece.shows("minecraft:golden_item", "cos55:ruby", write) shouldBe false
                dressed.shows("minecraft:golden_item", "cos55:ruby", write) shouldBe true
            }

            test("$slot: the round trip gives the piece back intact, no component left") {
                val (dressed, original) = vanillaPiece.dressed("minecraft:golden_item", "cos55:ruby", write)

                dressed.restored(original) shouldBe vanillaPiece
            }

            test("$slot: a piece with its own item model and no component gets both back") {
                val modelled = vanillaPiece.copy(itemModel = "pack:own_model")
                val (dressed, original) = modelled.dressed(null, "cos55:ruby", write)

                dressed.restored(original) shouldBe modelled
            }

            test("$slot: a piece that already has its own component only gets its worn model replaced and back") {
                val own = Appearance(itemModel = null, hasEquippable = true, equipmentModel = "minecraft:iron")
                val (dressed, original) = own.dressed(null, "cos55:ruby", write)

                dressed shouldBe own.copy(equipmentModel = "cos55:ruby")
                dressed.restored(original) shouldBe own
            }
        }

        test("a skin with no worn appearance (item model only) creates nothing on a vanilla piece") {
            val write = equippableWriteFor(EquippableWrite.ONLY_EXISTING, EquipmentSlot.HEAD)
            val (dressed, original) = vanillaPiece.dressed("minecraft:golden_helmet", null, write)

            dressed shouldBe Appearance("minecraft:golden_helmet", hasEquippable = false, equipmentModel = null)
            dressed.restored(original) shouldBe vanillaPiece
        }
    }
})

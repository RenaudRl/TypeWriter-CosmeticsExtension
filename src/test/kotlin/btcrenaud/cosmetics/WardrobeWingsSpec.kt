package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.service.EquipPlan
import btcrenaud.cosmetics.service.FittingSlot
import btcrenaud.cosmetics.service.ItemFacts
import btcrenaud.cosmetics.service.isWardrobeWings
import btcrenaud.cosmetics.service.planEquip
import btcrenaud.cosmetics.service.refreshTargets
import btcrenaud.cosmetics.service.wingsNotice
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** The PDC keys of a worn item, as a wardrobe plugin leaves them: a test double that sets the marker, not the wardrobe's own class. */
private fun wardrobeWingsChestPiece() = setOf(WINGS_KEY, "typewriter:cosmetic_id")

private const val WINGS_KEY = "myplugin:wings"

private fun plainChestPiece() = setOf("typewriter:cosmetic_id")

class WardrobeWingsSpec : FunSpec({

    val settings = CosmeticsSettingsEntry(wardrobeWingsMarkerKey = WINGS_KEY)

    context("6.3 the wardrobe wings marker") {
        test("6.3 the marker key is a field, blank by default so nothing is protected unless configured") {
            CosmeticsSettingsEntry().wardrobeWingsMarkerKey shouldBe ""
        }

        test("6.3 a chest piece that carries the marker is recognised") {
            isWardrobeWings(wardrobeWingsChestPiece(), settings.wardrobeWingsMarkerKey) shouldBe true
        }

        test("6.3 a chest piece without the marker is not") {
            isWardrobeWings(plainChestPiece(), settings.wardrobeWingsMarkerKey) shouldBe false
        }

        test("6.3 the key is read from the field: another key protects another marker") {
            isWardrobeWings(setOf("other:wings"), "other:wings") shouldBe true
            isWardrobeWings(setOf(WINGS_KEY), "other:wings") shouldBe false
        }

        test("6.3 a blank key protects nothing") {
            isWardrobeWings(wardrobeWingsChestPiece(), "") shouldBe false
        }

        test("6.3 a refresh never writes to a chest piece that carries the marker, even when it holds a cosmetic mark") {
            val items = listOf(
                ItemFacts(slot = 38, cosmeticMark = "cos_chest", carriesWings = true),
                ItemFacts(slot = 2, cosmeticMark = "cos_sword", carriesWings = false),
            )

            refreshTargets(items).map { it.slot } shouldBe listOf(2)
        }

        test("6.3 equipping a chest cosmetic with only wings to wear leaves the wings alone") {
            val plan = planEquip(listOf(FittingSlot(38, wardrobeWings = true)), chosenSlot = null, hiddenByWornWings = false)

            plan shouldBe EquipPlan(slot = null, maskedByWings = true)
        }

        test("6.3 the wings the player chose are not swapped for another chest piece behind their back") {
            val fitting = listOf(FittingSlot(38, wardrobeWings = true), FittingSlot(9, wardrobeWings = false))

            planEquip(fitting, chosenSlot = 38, hiddenByWornWings = false) shouldBe EquipPlan(slot = null, maskedByWings = true)
        }

        test("6.3 a plain chest piece in the inventory is still dressed when the wings were not the choice") {
            val fitting = listOf(FittingSlot(38, wardrobeWings = true), FittingSlot(9, wardrobeWings = false))

            planEquip(fitting, chosenSlot = 9, hiddenByWornWings = false) shouldBe EquipPlan(slot = 9, maskedByWings = false)
        }

        test("6.3 with nothing that fits, nothing is targeted and nothing is masked") {
            planEquip(emptyList(), chosenSlot = null, hiddenByWornWings = false) shouldBe EquipPlan(slot = null, maskedByWings = false)
        }
    }

    context("6.4 the message that warns the player") {
        test("6.4 a cosmetic masked by wings sends the text of the field") {
            val plan = EquipPlan(slot = null, maskedByWings = true)

            wingsNotice(plan, CosmeticsSettingsEntry(wingsMaskedMessage = "first <cosmetic>")) shouldBe "first <cosmetic>"
        }

        test("6.4 changing the field changes the message") {
            val plan = EquipPlan(slot = null, maskedByWings = true)

            wingsNotice(plan, CosmeticsSettingsEntry(wingsMaskedMessage = "second")) shouldBe "second"
        }

        test("6.4 an elytra cosmetic worn under wings is dressed and the player is warned all the same") {
            val plan = planEquip(listOf(FittingSlot(5, wardrobeWings = false)), chosenSlot = 5, hiddenByWornWings = true)

            plan shouldBe EquipPlan(slot = 5, maskedByWings = true)
            wingsNotice(plan, settings) shouldBe settings.wingsMaskedMessage
        }

        test("6.4 a cosmetic that is not masked sends nothing") {
            wingsNotice(EquipPlan(slot = 3, maskedByWings = false), settings) shouldBe null
        }

        test("6.4 a blank field says nothing") {
            wingsNotice(EquipPlan(slot = null, maskedByWings = true), CosmeticsSettingsEntry(wingsMaskedMessage = "")) shouldBe null
        }

        test("6.4 the default text names the cosmetic through the placeholder") {
            settings.wingsMaskedMessage.contains("<cosmetic>") shouldBe true
        }
    }

    context("6.6 the cosmetic follows the item, not the outfit") {
        test("6.6 after an outfit change, the item that comes back carries its cosmetic and the new one gets none") {
            val before = listOf(ItemFacts(slot = 38, cosmeticMark = "cos_chest", carriesWings = false))
            // The wardrobe swaps the worn chest piece for another one that was never marked.
            val after = listOf(ItemFacts(slot = 38, cosmeticMark = null, carriesWings = false))
            val stashedComesBack = listOf(ItemFacts(slot = 12, cosmeticMark = "cos_chest", carriesWings = false))

            refreshTargets(before).map { it.cosmeticId } shouldBe listOf("cos_chest")
            refreshTargets(after) shouldBe emptyList()
            refreshTargets(stashedComesBack).map { it.cosmeticId } shouldBe listOf("cos_chest")
        }

        test("6.6 an unmarked item of the same kind is not dressed by a refresh") {
            refreshTargets(listOf(ItemFacts(slot = 38, cosmeticMark = null, carriesWings = false))) shouldBe emptyList()
        }
    }
})

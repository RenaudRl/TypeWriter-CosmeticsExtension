package btcrenaud.cosmetics

import btcrenaud.cosmetics.service.FittingSlot
import btcrenaud.cosmetics.service.ItemFacts
import btcrenaud.cosmetics.service.MarkedItem
import btcrenaud.cosmetics.service.RefreshPlan
import btcrenaud.cosmetics.service.activeWithoutMarkedItem
import btcrenaud.cosmetics.service.planEquip
import btcrenaud.cosmetics.service.refreshPlan
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ItemMarkLifecycleSpec : FunSpec({

    context("a. a mark whose definition can no longer be used") {
        test("a. the mark is taken off and the original model restored, the usable ones are applied") {
            val items = listOf(
                ItemFacts(slot = 1, cosmeticMark = "gone", carriesWings = false),
                ItemFacts(slot = 2, cosmeticMark = "kept", carriesWings = false),
            )

            refreshPlan(items) { it == "kept" } shouldBe RefreshPlan(
                apply = listOf(MarkedItem(2, "kept")),
                strip = listOf(MarkedItem(1, "gone")),
            )
        }

        test("a. a wardrobe wings piece is never stripped, even with an orphan mark") {
            val items = listOf(ItemFacts(slot = 38, cosmeticMark = "gone", carriesWings = true))

            refreshPlan(items) { false } shouldBe RefreshPlan(apply = emptyList(), strip = emptyList())
        }

        test("a. an item without a mark is left alone") {
            val items = listOf(ItemFacts(slot = 3, cosmeticMark = null, carriesWings = false))

            refreshPlan(items) { false } shouldBe RefreshPlan(apply = emptyList(), strip = emptyList())
        }
    }

    context("c. 4.18 a mark whose cosmetic the holder owns but no longer has active") {
        val sword = ItemFacts(slot = 1, cosmeticMark = "cos_sword", carriesWings = false)

        test("c. an owned cosmetic that is not active takes its mark off and gives the original model back") {
            refreshPlan(listOf(sword), active = emptySet(), owns = { true }) { true } shouldBe RefreshPlan(
                apply = emptyList(),
                strip = listOf(MarkedItem(1, "cos_sword")),
            )
        }

        test("c. a cosmetic the holder does not own keeps its mark, the item is shown as vanilla (Q-C1)") {
            refreshPlan(listOf(sword), active = emptySet(), owns = { false }) { true } shouldBe RefreshPlan(
                apply = listOf(MarkedItem(1, "cos_sword")),
                strip = emptyList(),
            )
        }

        test("c. the active cosmetic keeps its mark, owned or not") {
            refreshPlan(listOf(sword), active = setOf("cos_sword"), owns = { true }) { true } shouldBe
                RefreshPlan(apply = listOf(MarkedItem(1, "cos_sword")), strip = emptyList())
            refreshPlan(listOf(sword), active = setOf("cos_sword"), owns = { false }) { true } shouldBe
                RefreshPlan(apply = listOf(MarkedItem(1, "cos_sword")), strip = emptyList())
        }

        test("c. only the dormant item of two marked ones is stripped") {
            val helmet = ItemFacts(slot = 2, cosmeticMark = "cos_helmet", carriesWings = false)

            refreshPlan(listOf(sword, helmet), active = setOf("cos_helmet"), owns = { true }) { true } shouldBe RefreshPlan(
                apply = listOf(MarkedItem(2, "cos_helmet")),
                strip = listOf(MarkedItem(1, "cos_sword")),
            )
        }

        test("c. a wardrobe wings piece is never stripped for being dormant") {
            val wings = ItemFacts(slot = 38, cosmeticMark = "cos_sword", carriesWings = true)

            refreshPlan(listOf(wings), active = emptySet(), owns = { true }) { true } shouldBe RefreshPlan(emptyList(), emptyList())
        }
    }

    context("b. an active cosmetic that no item carries yet") {
        test("b. an active cosmetic with no marked item is to be put on an item") {
            activeWithoutMarkedItem(active = listOf("cos_sword", "cos_helmet"), markedIds = setOf("cos_helmet")) shouldBe listOf("cos_sword")
        }

        test("b. an active cosmetic that already has a marked item is not marked again") {
            activeWithoutMarkedItem(active = listOf("cos_sword"), markedIds = setOf("cos_sword")) shouldBe emptyList()
        }

        test("b. the same cosmetic listed twice is marked once") {
            activeWithoutMarkedItem(active = listOf("cos_sword", "cos_sword"), markedIds = emptySet()) shouldBe listOf("cos_sword")
        }

        test("b. when several items fit, only the first one is marked, never all") {
            val fitting = listOf(FittingSlot(4, wardrobeWings = false), FittingSlot(9, wardrobeWings = false))

            planEquip(fitting, chosenSlot = null, hiddenByWornWings = false).slot shouldBe 4
        }
    }
})

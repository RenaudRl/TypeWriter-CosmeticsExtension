package btcrenaud.cosmetics

import btcrenaud.cosmetics.service.Appearance
import btcrenaud.cosmetics.service.ItemAction
import btcrenaud.cosmetics.service.ItemFacts
import btcrenaud.cosmetics.service.MarkedItem
import btcrenaud.cosmetics.service.NO_EQUIPMENT
import btcrenaud.cosmetics.service.RefreshPlan
import btcrenaud.cosmetics.service.refreshPlan
import btcrenaud.cosmetics.service.dressed
import btcrenaud.cosmetics.service.itemActionFor
import btcrenaud.cosmetics.service.pickTargetSlot
import btcrenaud.cosmetics.service.renderableActive
import btcrenaud.cosmetics.service.restored
import btcrenaud.cosmetics.service.shows
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ItemRenderPolicySpec : FunSpec({

    context("use-time control of an item that carries the mark") {
        test("4.10 a holder who does not own the cosmetic sees the original model") {
            itemActionFor(owned = false, rendered = true) shouldBe ItemAction.SHOW_ORIGINAL
        }

        test("4.10 a holder who does not own it and already sees the original model changes nothing") {
            itemActionFor(owned = false, rendered = false) shouldBe ItemAction.KEEP
        }

        test("4.11 a holder who owns the cosmetic sees it on an item somebody else marked") {
            itemActionFor(owned = true, rendered = false) shouldBe ItemAction.RENDER
        }

        test("an item already showing the cosmetic is not rewritten") {
            itemActionFor(owned = true, rendered = true) shouldBe ItemAction.KEEP
        }

        test("4.8 an item whose model another plugin changed is corrected at the next refresh") {
            val changedByOtherPlugin = Appearance(itemModel = "other:model", hasEquippable = false, equipmentModel = null)

            changedByOtherPlugin.shows("example:cosmetic_sword", null) shouldBe false
            itemActionFor(owned = true, rendered = changedByOtherPlugin.shows("example:cosmetic_sword", null)) shouldBe ItemAction.RENDER
        }

        test("4.12 a holder who does not own the cosmetic sees the original model, and the item keeps its mark") {
            val marked = listOf(ItemFacts(slot = 4, cosmeticMark = "cos_sword", carriesWings = false))

            // The plan has no ownership input: a usable definition keeps the item in `apply`, never in `strip`...
            refreshPlan(marked) { true } shouldBe RefreshPlan(apply = listOf(MarkedItem(4, "cos_sword")), strip = emptyList())
            // ...and what `apply` does to a non-owner is a change of appearance, not a removal.
            itemActionFor(owned = false, rendered = true) shouldBe ItemAction.SHOW_ORIGINAL
        }

        test("4.12 only a definition that can no longer be used ends the mark") {
            val marked = listOf(ItemFacts(slot = 4, cosmeticMark = "cos_sword", carriesWings = false))

            refreshPlan(marked) { false } shouldBe RefreshPlan(apply = emptyList(), strip = listOf(MarkedItem(4, "cos_sword")))
        }
    }

    context("3.3 a revocation") {
        test("3.3 takes the cosmetic off an item at the next refresh, and gives it back when it is owned again") {
            itemActionFor(owned = true, rendered = true) shouldBe ItemAction.KEEP
            itemActionFor(owned = false, rendered = true) shouldBe ItemAction.SHOW_ORIGINAL
            itemActionFor(owned = true, rendered = false) shouldBe ItemAction.RENDER
        }

        test("3.3 takes an entity cosmetic out of the render, the others stay") {
            val active = mapOf("hat" to "cos_hat", "backpack" to "cos_backpack")
            renderableActive(active) { it != "cos_hat" } shouldBe mapOf("backpack" to "cos_backpack")
        }

        test("3.3 an entity cosmetic the player owns stays in the render") {
            val active = mapOf("hat" to "cos_hat")
            renderableActive(active) { true } shouldBe active
        }
    }

    context("OBJ-1 a permission lost by the holder") {
        val worn = listOf(ItemFacts(slot = 4, cosmeticMark = "cos_sword", carriesWings = false))
        val wornPlan = { permitted: Boolean -> refreshPlan(worn, active = setOf("cos_sword"), owns = { permitted }) { true } }

        test("OBJ-1 the next refresh shows the original model of the worn cosmetic, the mark stays, and a regained permission dresses it again") {
            val kept = RefreshPlan(apply = listOf(MarkedItem(4, "cos_sword")), strip = emptyList())

            wornPlan(true) shouldBe kept
            itemActionFor(owned = true, rendered = true) shouldBe ItemAction.KEEP

            wornPlan(false) shouldBe kept
            itemActionFor(owned = false, rendered = true) shouldBe ItemAction.SHOW_ORIGINAL

            itemActionFor(owned = true, rendered = false) shouldBe ItemAction.RENDER
        }

        test("OBJ-1 a cosmetic that is not worn and no longer owned is shown as the original model and keeps its mark") {
            refreshPlan(worn, active = emptySet(), owns = { false }) { true } shouldBe
                RefreshPlan(apply = listOf(MarkedItem(4, "cos_sword")), strip = emptyList())
        }
    }

    context("4.13 the mark goes on the chosen item only") {
        test("two fitting swords: the chosen one alone is targeted") {
            pickTargetSlot(fittingSlots = listOf(3, 7), chosenSlot = 7) shouldBe 7
        }

        test("without a usable choice a single fitting item is targeted, never all of them") {
            pickTargetSlot(fittingSlots = listOf(3, 7), chosenSlot = null) shouldBe 3
            pickTargetSlot(fittingSlots = listOf(3, 7), chosenSlot = 12) shouldBe 3
        }

        test("nothing fits, nothing is targeted") {
            pickTargetSlot(fittingSlots = emptyList(), chosenSlot = 5) shouldBe null
        }
    }

    context("4.14 removing a cosmetic restores the original appearance") {
        test("a sword gets its original model back, and no worn appearance is invented") {
            val sword = Appearance(itemModel = null, hasEquippable = false, equipmentModel = null)

            val (dressed, original) = sword.dressed("example:sword_gold", "example:armor_gold")

            dressed.itemModel shouldBe "example:sword_gold"
            dressed.equipmentModel shouldBe null
            dressed.restored(original) shouldBe sword
        }

        test("a helmet gets its original item model and its original worn appearance back") {
            val helmet = Appearance(itemModel = "armors:iron_helmet", hasEquippable = true, equipmentModel = "armors:iron")

            val (dressed, original) = helmet.dressed("example:helmet_gold", "example:armor_gold")

            dressed shouldBe Appearance("example:helmet_gold", true, "example:armor_gold")
            dressed.restored(original) shouldBe helmet
        }

        test("a worn item that had no worn appearance has none again after the removal") {
            val plain = Appearance(itemModel = "armors:plain", hasEquippable = true, equipmentModel = null)

            val (dressed, original) = plain.dressed("example:helmet_gold", "example:armor_gold")

            original.equipmentModel shouldBe NO_EQUIPMENT
            dressed.restored(original) shouldBe plain
        }

        test("a cosmetic that only changes the worn appearance leaves the item model alone, also on removal") {
            val helmet = Appearance(itemModel = "armors:iron_helmet", hasEquippable = true, equipmentModel = "armors:iron")

            val (dressed, original) = helmet.dressed(itemModel = null, equipmentModel = "example:armor_gold")

            dressed.itemModel shouldBe "armors:iron_helmet"
            dressed.restored(original) shouldBe helmet
        }

        test("an item showing the cosmetic is recognised, including one that cannot wear an appearance") {
            val sword = Appearance("example:sword_gold", hasEquippable = false, equipmentModel = null)
            sword.shows("example:sword_gold", "example:armor_gold") shouldBe true

            val helmet = Appearance("example:helmet_gold", hasEquippable = true, equipmentModel = "armors:iron")
            helmet.shows("example:helmet_gold", "example:armor_gold") shouldBe false
        }
    }
})

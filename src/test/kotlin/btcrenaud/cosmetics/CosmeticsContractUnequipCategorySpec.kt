package btcrenaud.cosmetics

import btcrenaud.cosmetics.contract.CosmeticsContract
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** the "remove by category" write of the contract takes off what is worn in that category and nothing else. */
class CosmeticsContractUnequipCategorySpec : FunSpec({
    useInMemoryPersistence()

    val service = CosmeticsPersistenceService
    val declared = listOf("cosmetic_cat_epee", "cosmetic_cat_casque", "cosmetic_cat_cape")

    test("removing the sword category removes the worn sword and keeps the worn helmet") {
        val player = playerHolding()
        service.equipCosmetic(player, "cosmetic_cat_epee", "epee_a")
        service.equipCosmetic(player, "cosmetic_cat_casque", "casque_a")

        CosmeticsContract.unequipCategory(player, "cosmetic_cat_epee", declared) shouldBe true

        service.getActiveCosmetics(player) shouldBe mapOf("cosmetic_cat_casque" to "casque_a")
    }

    test("the category id is matched without regard to case") {
        val player = playerHolding()
        service.equipCosmetic(player, "cosmetic_cat_epee", "epee_a")

        CosmeticsContract.unequipCategory(player, "COSMETIC_CAT_EPEE", declared) shouldBe true

        service.getActiveCosmetics(player) shouldBe emptyMap()
    }

    test("a declared category where nothing is worn changes nothing") {
        val player = playerHolding()
        service.equipCosmetic(player, "cosmetic_cat_casque", "casque_a")

        CosmeticsContract.unequipCategory(player, "cosmetic_cat_cape", declared) shouldBe false

        service.getActiveCosmetics(player) shouldBe mapOf("cosmetic_cat_casque" to "casque_a")
    }

    test("a category the catalogue does not declare changes nothing, even if an old choice is stored under it") {
        val player = playerHolding()
        service.equipCosmetic(player, "epee_old_key", "epee_a")

        CosmeticsContract.unequipCategory(player, "epee_old_key", declared) shouldBe false

        service.getActiveCosmetics(player) shouldBe mapOf("epee_old_key" to "epee_a")
    }
})

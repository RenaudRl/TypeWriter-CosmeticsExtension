package btcrenaud.cosmetics

import btcrenaud.cosmetics.contract.CosmeticsContract
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** the "remove" write of the contract takes off one worn cosmetic, and only if it is the one worn. */
class CosmeticsContractUnequipSpec : FunSpec({
    useInMemoryPersistence()

    val service = CosmeticsPersistenceService

    test("removing the worn cosmetic takes it off, and the player still owns it") {
        val player = playerHolding()
        service.unlockCosmetic(player.uniqueId, "epee_a")
        service.equipCosmetic(player, "cosmetic_cat_epee", "epee_a")

        CosmeticsContract.unequipIfWorn(player, "epee_a", "cosmetic_cat_epee") shouldBe true

        service.getActiveCosmetics(player) shouldBe emptyMap()
        service.getUnlockedCosmetics(player.uniqueId) shouldBe setOf("epee_a")
    }

    test("removing a cosmetic that is not the one worn in its category changes nothing") {
        val player = playerHolding()
        service.equipCosmetic(player, "cosmetic_cat_epee", "epee_a")

        CosmeticsContract.unequipIfWorn(player, "epee_b", "cosmetic_cat_epee") shouldBe false

        service.getActiveCosmetics(player) shouldBe mapOf("cosmetic_cat_epee" to "epee_a")
    }

    test("removing a cosmetic leaves what is worn in the other categories") {
        val player = playerHolding()
        service.equipCosmetic(player, "cosmetic_cat_epee", "epee_a")
        service.equipCosmetic(player, "cosmetic_cat_casque", "casque_a")

        CosmeticsContract.unequipIfWorn(player, "epee_a", "cosmetic_cat_epee") shouldBe true

        service.getActiveCosmetics(player) shouldBe mapOf("cosmetic_cat_casque" to "casque_a")
    }
})

package btcrenaud.cosmetics

import btcrenaud.cosmetics.contract.CosmeticsContract
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.service.CosmeticOwnership
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import com.typewritermc.engine.paper.utils.sendMiniWithResolvers
import io.mockk.just
import io.mockk.Runs
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import org.bukkit.entity.Player

/** The "equip" write of the contract wears an owned cosmetic and refuses an unowned one with the configured message. */
class CosmeticsContractEquipSpec : FunSpec({
    useInMemoryPersistence()

    // The engine's MiniMessage needs PacketEvents, which only a server provides: the message is checked where it is handed over.
    val engineMessages = "com.typewritermc.engine.paper.utils.MiniMessagesKt"
    beforeSpec { mockkStatic(engineMessages) }
    afterSpec { unmockkStatic(engineMessages) }

    val sword = definitionIn("epee_a", "cosmetic_cat_epee")
    val helmet = definitionIn("casque_a", "cosmetic_cat_casque", permission = "cosmetic.casque_a")

    fun equip(
        player: Player,
        definition: CosmeticDefinitionEntry,
        settings: CosmeticsSettingsEntry = CosmeticsSettingsEntry(),
        notify: Boolean = true,
    ) = CosmeticOwnership.tryEquip(player, definition, settings, categoryKey = definition.category.id, notify = notify)

    test("equipping a cosmetic the player does not own is refused and nothing is worn") {
        val player = playerHolding()
        every { player.sendMiniWithResolvers(any(), *anyVararg()) } just Runs

        equip(player, sword) shouldBe false

        CosmeticsPersistenceService.getActiveCosmetics(player) shouldBe emptyMap()
    }

    test("the refusal is the configured message, with the cosmetic name") {
        val player = playerHolding()
        val sent = slot<String>()
        every { player.sendMiniWithResolvers(capture(sent), *anyVararg()) } just Runs

        equip(player, sword, CosmeticsSettingsEntry(equipRefusedMessage = "Not yours: <cosmetic>"))

        sent.captured shouldBe "Not yours: <cosmetic>"
    }

    test("a blank refusal message says nothing") {
        val player = playerHolding()

        equip(player, sword, CosmeticsSettingsEntry(equipRefusedMessage = "")) shouldBe false

        verify(exactly = 0) { player.sendMiniWithResolvers(any(), *anyVararg()) }
    }

    test("a menu equip (notify = false) is refused without writing anything in the chat") {
        val player = playerHolding()

        equip(player, sword, notify = false) shouldBe false

        verify(exactly = 0) { player.sendMiniWithResolvers(any(), *anyVararg()) }
        CosmeticsPersistenceService.getActiveCosmetics(player) shouldBe emptyMap()
    }

    test("an unlocked cosmetic is worn in its category") {
        val player = playerHolding()
        CosmeticsPersistenceService.unlockCosmetic(player.uniqueId, sword.id)

        equip(player, sword) shouldBe true

        CosmeticsPersistenceService.getActiveCosmetics(player) shouldBe mapOf("cosmetic_cat_epee" to "epee_a")
    }

    test("a cosmetic owned through its permission is worn, and the other categories keep what they wear") {
        val player = playerHolding(setOf("cosmetic.casque_a"))
        CosmeticsPersistenceService.unlockCosmetic(player.uniqueId, sword.id)
        equip(player, sword)

        equip(player, helmet) shouldBe true

        CosmeticsPersistenceService.getActiveCosmetics(player).values shouldContainExactly listOf("epee_a", "casque_a")
    }

    test("the contract refuses an id that is not in the catalogue") {
        CosmeticsContract.findDefinition("nope", listOf(sword, helmet)) shouldBe null
        CosmeticsContract.findDefinition("casque_a", listOf(sword, helmet)) shouldBe helmet
    }
})

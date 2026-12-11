package btcrenaud.cosmetics

import btcrenaud.cosmetics.commands.CommandReply
import btcrenaud.cosmetics.commands.equipRefused
import btcrenaud.cosmetics.commands.equipped
import btcrenaud.cosmetics.commands.unequipped
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank

class CosmeticsEquipCommandSpec : FunSpec({
    val settings = CosmeticsSettingsEntry(
        equipMessage = "equipped", equipFailedMessage = "equip failed",
        unequipMessage = "unequipped", unequipFailedMessage = "unequip failed",
    )
    val values = mapOf("cosmetic" to "Wings", "player" to "Bot1")

    test("equip answers with its success text when the cosmetic is now worn, its failure text otherwise") {
        settings.equipped("Wings", "Bot1", success = true) shouldBe CommandReply("equipped", values)
        settings.equipped("Wings", "Bot1", success = false) shouldBe CommandReply("equip failed", values)
    }

    // A player who equips a cosmetic he does not own read the admin text "<player> does not own ..." (bench 07/12).
    test("a player refused on himself reads the player-facing refusal, not the admin text") {
        val refusal = CosmeticsSettingsEntry(equipRefusedMessage = "you do not own it", equipFailedMessage = "admin text")

        refusal.equipRefused("Wings") shouldBe CommandReply("you do not own it", mapOf("cosmetic" to "Wings"))
    }

    test("unequip answers with its success text when something was removed, its failure text otherwise") {
        settings.unequipped("Wings", "Bot1", success = true) shouldBe CommandReply("unequipped", values)
        settings.unequipped("Wings", "Bot1", success = false) shouldBe CommandReply("unequip failed", values)
    }

    test("the four new replies have a non-blank default") {
        val defaults = CosmeticsSettingsEntry()
        listOf(defaults.equipMessage, defaults.equipFailedMessage, defaults.unequipMessage, defaults.unequipFailedMessage)
            .forEach { it.shouldNotBeBlank() }
    }
})
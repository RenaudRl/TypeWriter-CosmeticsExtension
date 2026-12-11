package btcrenaud.cosmetics

import btcrenaud.cosmetics.commands.CommandReply
import btcrenaud.cosmetics.commands.cosmeticLabel
import btcrenaud.cosmetics.commands.cosmeticNotFound
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.commands.denied
import btcrenaud.cosmetics.commands.given
import btcrenaud.cosmetics.commands.givenAll
import btcrenaud.cosmetics.commands.playerNotFound
import btcrenaud.cosmetics.commands.received
import btcrenaud.cosmetics.commands.removed
import btcrenaud.cosmetics.commands.removedAll
import btcrenaud.cosmetics.commands.reset
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank

class CosmeticsCommandRepliesSpec : FunSpec({
    test("every command reply is the text of its own settings field, so editing a field changes that reply only") {
        val settings = CosmeticsSettingsEntry(
            commandDeniedMessage = "denied",
            commandPlayerNotFoundMessage = "no player",
            cosmeticNotFoundMessage = "no cosmetic",
            giveMessage = "given",
            giveReceivedMessage = "received",
            removeMessage = "removed",
            resetMessage = "reset",
            giveAllMessage = "all given",
            removeAllMessage = "all removed",
        )

        settings.denied().template shouldBe "denied"
        settings.playerNotFound().template shouldBe "no player"
        settings.cosmeticNotFound("x").template shouldBe "no cosmetic"
        settings.given("Wings", "Ana").template shouldBe "given"
        settings.received("Wings").template shouldBe "received"
        settings.removed("wings_id", "Ana").template shouldBe "removed"
        settings.reset("Ana").template shouldBe "reset"
        settings.givenAll(3, "Ana").template shouldBe "all given"
        settings.removedAll(3, "Ana").template shouldBe "all removed"
    }

    test("replies carry their values as placeholders, never spliced into the template") {
        val settings = CosmeticsSettingsEntry()

        settings.given("Wings", "Ana") shouldBe CommandReply(settings.giveMessage, mapOf("cosmetic" to "Wings", "player" to "Ana"))
        settings.received("Wings") shouldBe CommandReply(settings.giveReceivedMessage, mapOf("cosmetic" to "Wings"))
        settings.cosmeticNotFound("x") shouldBe CommandReply(settings.cosmeticNotFoundMessage, mapOf("cosmetic" to "x"))
        settings.removed("w", "Ana") shouldBe CommandReply(settings.removeMessage, mapOf("cosmetic" to "w", "player" to "Ana"))
        settings.reset("Ana") shouldBe CommandReply(settings.resetMessage, mapOf("player" to "Ana"))
        settings.givenAll(280, "Ana") shouldBe CommandReply(settings.giveAllMessage, mapOf("count" to "280", "player" to "Ana"))
    }

    // take answered "Cosmetic cosmetics_demo_cosm_star removed" (bench 07/12): replies name a cosmetic by what players read.
    test("a cosmetic is named by its display name, or by the id typed when no cosmetic has it") {
        val star = CosmeticDefinitionEntry(id = "demo_star", name = "demo_star", displayName = "Orbiting Star")
        val find = { id: String -> star.takeIf { it.id == id } }

        cosmeticLabel("demo_star", find) shouldBe "Orbiting Star"
        cosmeticLabel("typo", find) shouldBe "typo"
    }

    test("the defaults of the new fields are not blank") {
        val settings = CosmeticsSettingsEntry()
        listOf(
            settings.cosmeticNotFoundMessage, settings.giveMessage, settings.giveReceivedMessage,
            settings.removeMessage, settings.resetMessage,
        ).forEach { it.shouldNotBeBlank() }
    }
})

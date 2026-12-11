package btcrenaud.cosmetics

import btcrenaud.cosmetics.commands.CommandReply
import btcrenaud.cosmetics.commands.openMenu
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.menu.OmniGuiMenuHooks
import btcrenaud.cosmetics.menu.OmniGuiProbe
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.bukkit.entity.Player

/**
 * OmniGUI is compileOnly, so it is absent from the test classpath exactly as on a server that does not run it: the
 * menu must be refused before any OmniGUI class is touched, with the configured message.
 */
class MenuWithoutOmniGuiSpec : FunSpec({
    test("the probe sees OmniGUI absent from a classpath that lacks it") {
        OmniGuiProbe.isPresent() shouldBe false
    }

    test("the probe sees a class that is loaded") {
        OmniGuiProbe.isPresent(marker = String::class.java.name) shouldBe true
    }

    test("opening the menu without OmniGUI sends the configured message and never looks the menu up") {
        val replies = mutableListOf<String>()
        var menuAsked = false

        openMenu(
            mockk<Player>(relaxed = true),
            settings = { CosmeticsSettingsEntry(menuUnavailableMessage = "no menu here") },
            menuOf = { menuAsked = true; null },
            reply = { reply: CommandReply -> replies += reply.template },
        )

        replies shouldContainExactly listOf("no menu here")
        menuAsked shouldBe false
    }

    test("the editor buttons are not registered, and nothing fails, when OmniGUI is absent") {
        OmniGuiMenuHooks.register()
        OmniGuiMenuHooks.unregister()
    }
})
package btcrenaud.cosmetics

import btcrenaud.cosmetics.commands.CommandTarget
import btcrenaud.cosmetics.commands.UnequipTarget
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** How `/cosmetics equip|unequip|list` read their arguments: who they act on, and what `unequip` takes off. */
class CommandTargetsSpec : FunSpec({
    context("the player a subcommand acts on") {
        test("without a player name, a player acts on himself") {
            CommandTarget.of(namedPlayer = false, senderIsPlayer = true, senderIsAdmin = false) shouldBe CommandTarget.Self
            CommandTarget.of(namedPlayer = false, senderIsPlayer = true, senderIsAdmin = true) shouldBe CommandTarget.Self
        }

        test("a player name is for admins only, the console included") {
            CommandTarget.of(namedPlayer = true, senderIsPlayer = true, senderIsAdmin = true) shouldBe CommandTarget.Other
            CommandTarget.of(namedPlayer = true, senderIsPlayer = false, senderIsAdmin = true) shouldBe CommandTarget.Other
            CommandTarget.of(namedPlayer = true, senderIsPlayer = true, senderIsAdmin = false) shouldBe CommandTarget.Denied
        }

        test("the console without a player name is asked for one") {
            CommandTarget.of(namedPlayer = false, senderIsPlayer = false, senderIsAdmin = true) shouldBe CommandTarget.NeedsPlayer
        }
    }

    context("what unequip takes off") {
        val cosmetics = setOf("cake", "hats")
        val categories = setOf("hats", "back")

        test("all, in any case, takes off everything") {
            UnequipTarget.of("all", cosmetics, categories) shouldBe UnequipTarget.All
            UnequipTarget.of("ALL", cosmetics, categories) shouldBe UnequipTarget.All
        }

        test("a cosmetic id takes off that cosmetic, and wins over a category of the same name") {
            UnequipTarget.of("cake", cosmetics, categories) shouldBe UnequipTarget.Cosmetic("cake")
            UnequipTarget.of("hats", cosmetics, categories) shouldBe UnequipTarget.Cosmetic("hats")
        }

        test("a category key takes off what is worn in it") {
            UnequipTarget.of("back", cosmetics, categories) shouldBe UnequipTarget.Category("back")
        }

        test("anything else is reported as unknown, with what was typed") {
            UnequipTarget.of("nothing", cosmetics, categories) shouldBe UnequipTarget.Unknown("nothing")
        }
    }
})

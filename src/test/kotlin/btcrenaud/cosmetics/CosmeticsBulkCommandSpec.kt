package btcrenaud.cosmetics

import btcrenaud.cosmetics.commands.BulkOutcome
import btcrenaud.cosmetics.commands.planGrantAll
import btcrenaud.cosmetics.commands.planRevokeAll
import btcrenaud.cosmetics.commands.writeAll
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class CosmeticsBulkCommandSpec : FunSpec({
    val defined = (1..280).map { "cos_$it" }

    test("grant-all without the admin permission grants nothing and is denied") {
        planGrantAll(isAdmin = false, defined = defined, unlocked = emptySet()) shouldBe BulkOutcome.Denied
    }

    test("grant-all with the admin permission unlocks every defined cosmetic") {
        val outcome = planGrantAll(isAdmin = true, defined = defined, unlocked = emptySet())
        outcome shouldBe BulkOutcome.Apply(defined)
    }

    test("grant-all skips what is already stored, ignores blank and duplicated ids, and leaves the player owning all") {
        val unlocked = setOf("cos_1", "cos_2")
        val outcome = planGrantAll(isAdmin = true, defined = defined + listOf("", "cos_3"), unlocked = unlocked)
        val ids = (outcome as BulkOutcome.Apply).ids
        ids.size shouldBe 278
        (unlocked + ids) shouldBe defined.toSet()
    }

    test("revoke-all without the admin permission removes nothing and is denied") {
        planRevokeAll(isAdmin = false, unlocked = setOf("cos_1")) shouldBe BulkOutcome.Denied
    }

    test("revoke-all with the admin permission removes every stored unlock, even one no longer defined") {
        val stored = setOf("cos_1", "removed_from_pages")
        val outcome = planRevokeAll(isAdmin = true, unlocked = stored)
        (outcome as BulkOutcome.Apply).ids.toSet() shouldBe stored
    }

    test("revoke-all on an empty store applies to nothing") {
        planRevokeAll(isAdmin = true, unlocked = emptySet()) shouldBe BulkOutcome.Apply(emptyList())
    }

    test("a grant asks for the item refresh once, after every unlock is written, so the refresh sees them all") {
        val events = mutableListOf<String>()

        BulkOutcome.Apply(listOf("cos_1", "cos_2")).writeAll({ events += "write $it" }) { events += "refresh" }

        events shouldBe listOf("write cos_1", "write cos_2", "refresh")
    }

    test("a grant that writes nothing asks for no refresh") {
        val events = mutableListOf<String>()

        BulkOutcome.Apply(emptyList()).writeAll({ events += "write $it" }) { events += "refresh" }

        events shouldBe emptyList()
    }
})

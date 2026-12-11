package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.service.CosmeticOwnership
import btcrenaud.cosmetics.service.RecentVerdicts
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.util.UUID

/** The tracking tick asks "is it still owned?" for every worn cosmetic: a stored unlock at once, the permission and criteria every recheck period. */
class OwnershipRecheckSpec : FunSpec({
    val tickNanos = 50_000_000L
    val recheck = 20 * tickNanos
    val player = UUID.nameUUIDFromBytes("player".toByteArray())

    class Checks(var criteriaMet: Boolean = true, var permission: Boolean = false) {
        var criteriaReads = 0
        val verdicts = RecentVerdicts()

        fun owns(definition: CosmeticDefinitionEntry, tick: Int, unlocked: Set<String> = emptySet(), recheckNanos: Long = recheck) = CosmeticOwnership.ownsRechecking(
            definition, unlocked, player, verdicts, tick * tickNanos, recheckNanos, hasPermission = { permission },
            criteriaMet = { criteriaReads++; criteriaMet },
        )
    }

    // A definition with criteria: the facts are only asked when the criteria are not empty and nothing else grants it.
    fun withCriteria() = CosmeticPages.decodeDefinition(
        """{"id":"frame_gold","name":"frame_gold","type":"cosmetic_definition","cosmeticId":"frame_gold","unlockCriteria":[{"fact":"titre_x","operator":">=","value":1}]}""",
    )

    test("perf: the criteria of a worn cosmetic that is not an unlock are read 10 times in 200 ticks, where they were read at every tick") {
        val checks = Checks()
        val definition = withCriteria()

        val owned = (0 until 200).map { tick -> checks.owns(definition, tick) }

        owned.all { it } shouldBe true
        checks.criteriaReads shouldBe 10
    }

    test("a recheck period of 1 tick reads them at every tick, as before") {
        val checks = Checks()
        val definition = withCriteria()

        (0 until 200).forEach { tick -> checks.owns(definition, tick, recheckNanos = tickNanos) }

        checks.criteriaReads shouldBe 200
    }

    test("a criterion that stops being met hides the cosmetic at the next recheck, not before") {
        val checks = Checks()
        val definition = withCriteria()
        checks.owns(definition, 0) shouldBe true

        checks.criteriaMet = false

        checks.owns(definition, 19) shouldBe true
        checks.owns(definition, 20) shouldBe false
    }

    test("a stored unlock is read at every tick: taking it away hides the cosmetic at once, and giving it shows it at once") {
        val checks = Checks(criteriaMet = false)
        val definition = withCriteria()

        checks.owns(definition, 0) shouldBe false
        checks.owns(definition, 1, unlocked = setOf("frame_gold")) shouldBe true
        checks.owns(definition, 2) shouldBe false
        checks.criteriaReads shouldBe 1
    }

    test("each player and each cosmetic has his own verdict, and a player who leaves is forgotten") {
        val checks = Checks()
        val definition = withCriteria()
        checks.owns(definition, 0)

        checks.verdicts.get(UUID.randomUUID(), "frame_gold", 1, recheck) { false } shouldBe false
        checks.verdicts.get(player, "other", 1, recheck) { false } shouldBe false
        checks.verdicts.get(player, "frame_gold", 1, recheck) { false } shouldBe true
        checks.verdicts.forget(player)
        checks.verdicts.get(player, "frame_gold", 2, recheck) { false } shouldBe false
    }
})

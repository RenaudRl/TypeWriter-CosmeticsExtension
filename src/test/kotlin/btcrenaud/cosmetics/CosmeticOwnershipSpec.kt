package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticUnlockOutcome
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.entries.grantOnce
import btcrenaud.cosmetics.service.CosmeticEquipOutcome
import btcrenaud.cosmetics.service.CosmeticOwnership
import io.kotest.core.spec.style.FunSpec
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe

class CosmeticOwnershipSpec : FunSpec({
    fun decide(
        stored: Boolean = false,
        permission: String = "",
        held: Set<String> = emptySet(),
        criteria: Boolean? = null, // null = no criteria configured
    ) = CosmeticOwnership.decide(
        stored = stored,
        permission = permission,
        hasPermission = { it in held },
        hasCriteria = criteria != null,
        criteriaMet = { criteria == true },
    )

    test("owns nothing by default") {
        decide() shouldBe false
    }

    test("a stored unlock is owned") {
        decide(stored = true) shouldBe true
    }

    test("a held permission is owned, a missing one is not") {
        decide(permission = "cosmetic.x", held = setOf("cosmetic.x")) shouldBe true
        decide(permission = "cosmetic.x", held = setOf("cosmetic.y")) shouldBe false
    }

    test("a blank permission never grants ownership") {
        decide(permission = "", held = setOf("")) shouldBe false
    }

    test("met criteria are owned, unmet or absent ones are not") {
        decide(criteria = true) shouldBe true
        decide(criteria = false) shouldBe false
        decide(criteria = null) shouldBe false
    }

    test("ownership is stored OR permission OR criteria: only the combination with none of the three refuses") {
        val booleans = listOf(false, true)
        for (stored in booleans) for (permission in booleans) for (criteria in booleans) {
            val owned = decide(
                stored = stored,
                permission = "cosmetic.x",
                held = if (permission) setOf("cosmetic.x") else emptySet(),
                criteria = criteria,
            )
            val expected = stored || permission || criteria
            withClue("stored=$stored permission=$permission criteria=$criteria") { owned shouldBe expected }
        }
    }

    test("criteria are not evaluated once an earlier source already says yes") {
        var evaluated = false
        CosmeticOwnership.decide(true, "", { false }, true) { evaluated = true; true } shouldBe true
        evaluated shouldBe false
    }

    test("owning one tint grants nothing on another tint: each variant is its own definition") {
        val tintA = CosmeticDefinitionEntry(id = "frame_tint_a", permission = "cosmetic.tint_a")
        val tintB = CosmeticDefinitionEntry(id = "frame_tint_b", permission = "cosmetic.tint_b")
        fun owns(definition: CosmeticDefinitionEntry, unlocked: Set<String>, held: Set<String> = emptySet()) =
            CosmeticOwnership.ownsFrom(definition, unlocked, hasPermission = { it in held }, criteriaMet = { false })

        owns(tintA, unlocked = setOf(tintA.id)) shouldBe true
        owns(tintB, unlocked = setOf(tintA.id)) shouldBe false
        owns(tintB, unlocked = emptySet(), held = setOf("cosmetic.tint_a")) shouldBe false
        owns(tintB, unlocked = setOf(tintA.id, tintB.id)) shouldBe true
    }

    test("a title cosmetic whose criteria bear on its titre_ fact is owned once the fact is set, with nothing stored and no permission") {
        val title = CosmeticPages.decodeDefinition(
            """{"id":"nameplate_cos_titre_x","name":"nameplate_cos_titre_x","type":"cosmetic_definition","cosmeticId":"nameplate_cos_titre_x",
                "unlockCriteria":[{"fact":"titre_sondeur_du_filon","operator":">=","value":1}]}""",
        )
        fun owns(factsSet: Set<String>) = CosmeticOwnership.ownsFrom(
            definition = title,
            unlocked = emptySet(),
            hasPermission = { false },
            criteriaMet = { title.unlockCriteria.all { it.fact.id in factsSet } },
        )

        title.permission shouldBe ""
        owns(emptySet()) shouldBe false
        owns(setOf("titre_autre")) shouldBe false
        owns(setOf("titre_sondeur_du_filon")) shouldBe true
    }

    test("a refused equip carries the refusal text of the settings, so changing the field changes the message") {
        CosmeticOwnership.equipOutcome(owned = true, settings = CosmeticsSettingsEntry()) shouldBe CosmeticEquipOutcome.Allowed
        CosmeticOwnership.equipOutcome(owned = false, settings = CosmeticsSettingsEntry(equipRefusedMessage = "first <cosmetic>")) shouldBe
            CosmeticEquipOutcome.Refused("first <cosmetic>")
        CosmeticOwnership.equipOutcome(owned = false, settings = CosmeticsSettingsEntry(equipRefusedMessage = "second")) shouldBe
            CosmeticEquipOutcome.Refused("second")
    }

    test("unlocking twice stores one record and the second call reports already owned") {
        val store = linkedSetOf<String>()
        var writes = 0
        suspend fun unlock(id: String) = grantOnce(alreadyOwned = id in store) { writes++; store.add(id) }

        unlock("nameplate_cos_a") shouldBe CosmeticUnlockOutcome.UNLOCKED
        unlock("nameplate_cos_a") shouldBe CosmeticUnlockOutcome.ALREADY_OWNED
        store.size shouldBe 1
        writes shouldBe 1
    }

    test("a cosmetic owned through a permission is never written") {
        var writes = 0
        grantOnce(alreadyOwned = true) { writes++; true } shouldBe CosmeticUnlockOutcome.ALREADY_OWNED
        writes shouldBe 0
    }

    test("a failed write reports failure and leaves the cosmetic grantable again") {
        val store = linkedSetOf<String>()
        grantOnce(alreadyOwned = false) { false } shouldBe CosmeticUnlockOutcome.FAILED
        store.size shouldBe 0
        grantOnce(alreadyOwned = false) { store.add("c") } shouldBe CosmeticUnlockOutcome.UNLOCKED
    }
})

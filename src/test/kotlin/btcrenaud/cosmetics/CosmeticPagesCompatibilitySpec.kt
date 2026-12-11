package btcrenaud.cosmetics

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe

/** The sample pages stay readable before and after the changes of `category` and `rarity`. */
class CosmeticPagesCompatibilitySpec : FunSpec({
    test("every cosmetic_definition of the sample decodes with the values the page writes") {
        CosmeticPages.definitionJsons.shouldNotBeEmpty()
        CosmeticPages.definitionJsons.forEach { json ->
            withClue("definition ${json["id"].asString}") {
                val entry = CosmeticPages.decodeDefinition(json)
                entry.id shouldBe json["id"].asString
                entry.cosmeticId shouldBe json["cosmeticId"].asString
                entry.rarity.name shouldBe json["rarity"].asString
                entry.itemModel shouldBe json["itemModel"]?.asString.orEmpty()
            }
        }
    }

    test("the sample holds an elytra definition and a definition of each of the 14 sample categories") {
        val categories = CosmeticPages.definitionJsons.map { it["category"].asString }.toSet()
        listOf(
            "epee", "hache", "pioche", "lance", "canne", "trident", "arc",
            "arbalete", "bouclier", "casque", "plastron", "jambieres", "bottes", "elytre",
        ).forEach { categories.contains("cosmetic_cat_$it") shouldBe true }
    }

    test("every category of the sample decodes") {
        CosmeticPages.categoryJsons.shouldNotBeEmpty()
        CosmeticPages.categoryJsons.forEach { json ->
            CosmeticPages.decodeCategory(json).id shouldBe json["id"].asString
        }
    }

    test("a legacy definition whose category is a plain string still decodes") {
        listOf("Misc", "Sword", "epee").forEach { legacy ->
            val entry = CosmeticPages.decodeDefinition(
                """{"id":"legacy_$legacy","name":"legacy","type":"cosmetic_definition","cosmeticId":"legacy_$legacy","category":"$legacy"}""",
            )
            entry.cosmeticId shouldBe "legacy_$legacy"
        }
    }

    // The extension is public: its fixtures carry no server's ids, models or names.
    test("the sample carries no server brand") {
        val brand = Regex("(?i)btc|borntocraft|bornia")

        CosmeticPages.sample.map { it.toString() }.filter(brand::containsMatchIn) shouldBe emptyList()
    }
})

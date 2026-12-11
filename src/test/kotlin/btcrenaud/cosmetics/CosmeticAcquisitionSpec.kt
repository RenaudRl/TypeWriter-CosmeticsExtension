package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** The "how to obtain" text of a definition is an entry field that the menu contract reads as it is written. */
class CosmeticAcquisitionSpec : FunSpec({
    test("a page that does not write the acquisition text decodes with an empty text") {
        val entry = CosmeticPages.decodeDefinition("""{"id":"a","type":"cosmetic_definition","cosmeticId":"a","category":"cosmetic_cat_epee"}""")

        entry.acquisition shouldBe ""
    }

    test("every definition of the sample decodes with an empty acquisition text") {
        CosmeticPages.definitionJsons.forEach { json ->
            CosmeticPages.decodeDefinition(json).acquisition shouldBe ""
        }
    }

    test("changing the field changes the text the contract reads") {
        fun read(text: String) = CosmeticPages.decodeDefinition(
            """{"id":"a","type":"cosmetic_definition","cosmeticId":"a","acquisition":"$text"}""",
        ).acquisition

        read("Blacksmith quest") shouldBe "Blacksmith quest"
        read("<gold>Shop, rank 3") shouldBe "<gold>Shop, rank 3"
    }
})

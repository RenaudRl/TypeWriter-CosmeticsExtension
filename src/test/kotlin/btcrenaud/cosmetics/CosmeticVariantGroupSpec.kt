package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** the optional `variantGroup` lets the menu gather colour variants; a page without it still decodes. */
class CosmeticVariantGroupSpec : FunSpec({
    test("a page that does not write variantGroup decodes with an empty group") {
        val entry = CosmeticPages.decodeDefinition("""{"id":"a","type":"cosmetic_definition","cosmeticId":"a","category":"cosmetic_cat_epee"}""")

        entry.variantGroup shouldBe ""
    }

    test("every definition of the bench sample, none of which writes variantGroup, decodes with an empty group") {
        CosmeticPages.definitionJsons.forEach { json ->
            json.has("variantGroup") shouldBe false
            CosmeticPages.decodeDefinition(json).variantGroup shouldBe ""
        }
    }

    test("a page that writes variantGroup keeps it, and the definitions stay distinct") {
        val red = CosmeticPages.decodeDefinition("""{"id":"epee_red","type":"cosmetic_definition","cosmeticId":"epee_red","variantGroup":"epee_example"}""")
        val blue = CosmeticPages.decodeDefinition("""{"id":"epee_blue","type":"cosmetic_definition","cosmeticId":"epee_blue","variantGroup":"epee_example"}""")

        red.variantGroup shouldBe "epee_example"
        blue.variantGroup shouldBe red.variantGroup
        red.cosmeticId shouldBe "epee_red"
        blue.cosmeticId shouldBe "epee_blue"
    }
})

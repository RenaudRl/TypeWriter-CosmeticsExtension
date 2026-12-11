package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticRarity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** the rarity scale gains MYTHIC and keeps the five values already written in pages. */
class CosmeticRaritySpec : FunSpec({
    fun decodedRarity(name: String): CosmeticRarity? =
        CosmeticPages.decodeDefinition("""{"id":"r","type":"cosmetic_definition","rarity":"$name"}""").rarity

    test("the five existing rarities read as they did") {
        listOf("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY").forEach { name ->
            decodedRarity(name)?.name shouldBe name
        }
    }

    test("MYTHIC reads") {
        decodedRarity("MYTHIC")?.name shouldBe "MYTHIC"
    }

    test("MYTHIC comes after LEGENDARY and no other value is added") {
        CosmeticRarity.entries.map { it.name } shouldBe
            listOf("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC")
    }
})

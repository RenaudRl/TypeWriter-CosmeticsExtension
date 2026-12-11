package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticRarity
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.entries.rarityLine
import btcrenaud.cosmetics.service.CosmeticRarityLines
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** a cosmetic shows its rarity on its own line and leaves the rarity and the slots of the item as they are. */
class CosmeticRarityLinesSpec : FunSpec({
    val settings = CosmeticsSettingsEntry()
    // The lines of a Common item with one slot, as the item catalogue wrote them (not produced by this extension).
    val commonItem = listOf("<#ECEFF4>Common", "Slots: 1")

    test("a Mythic cosmetic on a Common item adds one separate line and changes none of the item lines") {
        val lines = CosmeticRarityLines.appendTo(commonItem, settings.rarityLine(CosmeticRarity.MYTHIC))

        lines.size shouldBe commonItem.size + 1
        lines.take(commonItem.size) shouldBe commonItem
        lines.last() shouldBe "<color:#D08770>Mythic</color>"
    }

    test("the cosmetic line is not merged into the line of the item rarity") {
        val lines = CosmeticRarityLines.appendTo(commonItem, settings.rarityLine(CosmeticRarity.MYTHIC))

        lines.count { it.contains("Mythic") } shouldBe 1
        lines.first { it.contains("Mythic") } shouldBe lines.last()
    }

    test("an empty rarity line adds nothing") {
        CosmeticRarityLines.appendTo(commonItem, "") shouldBe commonItem
    }
})

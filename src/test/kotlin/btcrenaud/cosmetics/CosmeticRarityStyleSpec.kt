package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticRarity
import btcrenaud.cosmetics.entries.CosmeticRarityStyle
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.entries.rarityLine
import btcrenaud.cosmetics.entries.styleOf
import com.google.gson.Gson
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** the label and the colour of each rarity are entry fields, with the labels and colours of the graphic charter as defaults. */
class CosmeticRarityStyleSpec : FunSpec({
    val defaults = CosmeticsSettingsEntry()

    test("the defaults are the English labels and six colours") {
        CosmeticRarity.entries.map { defaults.styleOf(it) } shouldBe listOf(
            CosmeticRarityStyle("Common", "#ECEFF4"),
            CosmeticRarityStyle("Uncommon", "#A3BE8C"),
            CosmeticRarityStyle("Rare", "#81A1C1"),
            CosmeticRarityStyle("Epic", "#B48EAD"),
            CosmeticRarityStyle("Legendary", "#EBCB8B"),
            CosmeticRarityStyle("Mythic", "#D08770"),
        )
    }

    test("the @Default JSON of each field is the Kotlin default, so the editor and the code agree") {
        val gson = Gson()
        listOf(
            CosmeticsSettingsEntry.DEFAULT_RARITY_COMMON_JSON to CosmeticRarity.COMMON,
            CosmeticsSettingsEntry.DEFAULT_RARITY_UNCOMMON_JSON to CosmeticRarity.UNCOMMON,
            CosmeticsSettingsEntry.DEFAULT_RARITY_RARE_JSON to CosmeticRarity.RARE,
            CosmeticsSettingsEntry.DEFAULT_RARITY_EPIC_JSON to CosmeticRarity.EPIC,
            CosmeticsSettingsEntry.DEFAULT_RARITY_LEGENDARY_JSON to CosmeticRarity.LEGENDARY,
            CosmeticsSettingsEntry.DEFAULT_RARITY_MYTHIC_JSON to CosmeticRarity.MYTHIC,
        ).forEach { (json, rarity) ->
            gson.fromJson(json, CosmeticRarityStyle::class.java) shouldBe defaults.styleOf(rarity)
        }
    }

    test("the line of a rarity is built from its label and its colour") {
        defaults.rarityLine(CosmeticRarity.MYTHIC) shouldBe "<color:#D08770>Mythic</color>"
    }

    test("changing the label or the colour field changes the rendered text") {
        val renamed = CosmeticsSettingsEntry(rarityMythic = CosmeticRarityStyle("Mythical", "#112233"))
        renamed.rarityLine(CosmeticRarity.MYTHIC) shouldBe "<color:#112233>Mythical</color>"
        renamed.rarityLine(CosmeticRarity.COMMON) shouldBe defaults.rarityLine(CosmeticRarity.COMMON)
    }

    test("changing the line format changes the markup around every rarity") {
        val bracketed = CosmeticsSettingsEntry(rarityLineFormat = "<{color}>[{label}]")
        bracketed.rarityLine(CosmeticRarity.RARE) shouldBe "<#81A1C1>[Rare]"
    }
})

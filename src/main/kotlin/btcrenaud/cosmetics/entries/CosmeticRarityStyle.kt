package btcrenaud.cosmetics.entries

import com.typewritermc.core.extension.annotations.Help

/** How a rarity is worded and coloured for players: the value of one rarity field of [CosmeticsSettingsEntry]. */
data class CosmeticRarityStyle(
    @Help("Text shown for this rarity, for example \"Rare\". Accepts MiniMessage.")
    val label: String = "",
    @Help("Colour of this rarity, as hexadecimal #RRGGBB (never #FFFFFF: some resource-pack shaders reject opaque white).")
    val color: String = "",
)

/** The label and colour configured for [rarity]. Exhaustive: a new rarity must get its own field here. */
fun CosmeticsSettingsEntry.styleOf(rarity: CosmeticRarity): CosmeticRarityStyle = when (rarity) {
    CosmeticRarity.COMMON -> rarityCommon
    CosmeticRarity.UNCOMMON -> rarityUncommon
    CosmeticRarity.RARE -> rarityRare
    CosmeticRarity.EPIC -> rarityEpic
    CosmeticRarity.LEGENDARY -> rarityLegendary
    CosmeticRarity.MYTHIC -> rarityMythic
}

/** The MiniMessage line that words [rarity], from its configured style and [CosmeticsSettingsEntry.rarityLineFormat]. */
fun CosmeticsSettingsEntry.rarityLine(rarity: CosmeticRarity): String {
    val style = styleOf(rarity)
    return rarityLineFormat.replace("{label}", style.label).replace("{color}", style.color)
}

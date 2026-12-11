package btcrenaud.cosmetics.service

/**
 * Where the rarity of a cosmetic goes in the lines shown for an item that wears it.
 *
 * A cosmetic is a skin: it never writes the rarity or the rune slots of the item (the item model service only sets the
 * `item_model` and `equippable` components). Its own rarity therefore lives on a line of its own, added after the lines of
 * the item, which stay as the item catalogue wrote them.
 */
object CosmeticRarityLines {
    /** [itemLines] unchanged, then [cosmeticRarityLine] as a separate last line; a blank line adds nothing. */
    fun appendTo(itemLines: List<String>, cosmeticRarityLine: String): List<String> =
        if (cosmeticRarityLine.isBlank()) itemLines else itemLines + cosmeticRarityLine
}

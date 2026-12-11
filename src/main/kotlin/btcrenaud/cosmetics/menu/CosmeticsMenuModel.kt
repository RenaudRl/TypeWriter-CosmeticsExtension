package btcrenaud.cosmetics.menu

import btcrenaud.cosmetics.contract.CosmeticState
import btcrenaud.cosmetics.contract.CosmeticView
import btcrenaud.cosmetics.entries.AttachMode
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** The two halves of the menu: what restyles an item, and what is attached to the player (BONE, ORBIT, FLOAT, FOLLOW). */
enum class CosmeticsMenuSection {
    SKINS,
    ACCESSORIES;

    companion object {
        fun of(mode: AttachMode): CosmeticsMenuSection = if (mode == AttachMode.NONE) SKINS else ACCESSORIES
    }
}

/** One category as the menu needs it: its grouping key, its section and its order. */
data class CategoryTab(val key: String, val section: CosmeticsMenuSection, val priority: Int)

/** Where a player stands in the menu. [categoryKey] null = the first tab of [section]. */
data class CosmeticsMenuState(
    val section: CosmeticsMenuSection = CosmeticsMenuSection.SKINS,
    val categoryKey: String? = null,
    val page: Int = 0,
)

/** One page of cosmetics, with the page actually shown once clamped. */
data class CosmeticsPage(val items: List<CosmeticView>, val page: Int, val pageCount: Int)

/** What a click on a cosmetic does. */
enum class CosmeticClick { EQUIP, UNEQUIP, LOCKED }

/**
 * The buttons a cosmetics menu design can hold. The names are written into saved designs (`buttonType`) and never
 * change once released. [COSMETICS_TAB_SLOT] and [COSMETICS_ITEM_SLOT] are markers: each one is numbered and filled
 * with the next category tab or cosmetic, so their count in the design sets how many fit on a page.
 */
enum class CosmeticsButton {
    COSMETICS_SECTION_SKINS,
    COSMETICS_SECTION_ACCESSORIES,
    COSMETICS_TAB_SLOT,
    COSMETICS_ITEM_SLOT,
    COSMETICS_PREVIOUS_PAGE,
    COSMETICS_NEXT_PAGE,
    COSMETICS_UNEQUIP_CATEGORY,
    COSMETICS_FILTER,
    COSMETICS_CLOSE,
}

/** Reads the tag OmniGUI puts on a design item, whatever `buttonPrefix` the item was given. */
internal object CosmeticsButtonTags {
    const val DEFAULT_PREFIX = "cosmetics_button:"
    private const val INDEX_SEPARATOR = '#'

    /** `COSMETICS_FILTER`, `cosmetics_button:COSMETICS_FILTER` and `any:COSMETICS_ITEM_SLOT#3` all name their button; null for another extension's. */
    fun typeOf(tag: String): CosmeticsButton? {
        val type = tag.substringAfterLast(':').substringBefore(INDEX_SEPARATOR)
        return CosmeticsButton.entries.firstOrNull { it.name == type }
    }

    /** The number DynamicMarkers gave a marker (`COSMETICS_ITEM_SLOT#3` is 3), null for a plain button. */
    fun markerIndex(tag: String): Int? =
        tag.substringAfterLast(':').substringAfter(INDEX_SEPARATOR, missingDelimiterValue = "").toIntOrNull()
}

/** The pure part of the menu: no Bukkit, no entries, so every rule here is tested on its own. */
internal object CosmeticsMenuModel {
    /** The tabs of [section], by ascending priority; at most [limit], the number of tab markers of the design. */
    fun tabs(categories: List<CategoryTab>, section: CosmeticsMenuSection, limit: Int): List<CategoryTab> =
        categories.filter { it.section == section }.sortedBy { it.priority }.take(limit.coerceAtLeast(0))

    /** The section to show: the one asked for, unless it is empty and the other one is not. */
    fun section(categories: List<CategoryTab>, requested: CosmeticsMenuSection): CosmeticsMenuSection =
        if (categories.none { it.section == requested } && categories.isNotEmpty()) categories.first().section else requested

    /** The tab to show: the one asked for when it is in [tabs], else the first one; null when the section is empty. */
    fun selectTab(tabs: List<CategoryTab>, requestedKey: String?): CategoryTab? =
        tabs.firstOrNull { it.key == requestedKey } ?: tabs.firstOrNull()

    /**
     * The cosmetics of [categoryKey] kept by [filter], cut into pages of [perPage] (the number of cosmetic markers of
     * the design); [page] is clamped to the pages that exist. No marker: nothing to show, one page.
     */
    fun page(views: List<CosmeticView>, categoryKey: String?, filter: CosmeticsOwnershipFilter, page: Int, perPage: Int): CosmeticsPage {
        if (perPage <= 0) return CosmeticsPage(emptyList(), 0, 1)
        val shown = views.filter { it.categoryId == categoryKey && filter.matches(it.state != CosmeticState.LOCKED) }
        val pageCount = ((shown.size - 1) / perPage + 1).coerceAtLeast(1)
        val current = page.coerceIn(0, pageCount - 1)
        return CosmeticsPage(shown.drop(current * perPage).take(perPage), current, pageCount)
    }
    fun clickOf(state: CosmeticState): CosmeticClick = when (state) {
        CosmeticState.LOCKED -> CosmeticClick.LOCKED
        CosmeticState.OWNED -> CosmeticClick.EQUIP
        CosmeticState.EQUIPPED -> CosmeticClick.UNEQUIP
    }

    /** Fills `{name}`-style tags of a template; the values are written by admins in entries, so they are trusted MiniMessage. */
    fun fill(template: String, values: Map<String, String>): String =
        values.entries.fold(template) { text, (tag, value) -> text.replace("{$tag}", value) }
}

/** Where each player stands in the menu. Kept apart from the renderer so a quit can clear it even when OmniGUI is missing. */
internal object CosmeticsMenuStates {
    private val states = ConcurrentHashMap<UUID, CosmeticsMenuState>()

    operator fun get(playerId: UUID): CosmeticsMenuState = states[playerId] ?: CosmeticsMenuState()

    operator fun set(playerId: UUID, state: CosmeticsMenuState) {
        states[playerId] = state
    }

    fun forget(playerId: UUID) {
        states.remove(playerId)
    }
}
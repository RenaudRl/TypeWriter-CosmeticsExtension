package btcrenaud.cosmetics.contract

import btcrenaud.cosmetics.CosmeticsPersistenceService
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticRarity
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.entries.styleOf
import btcrenaud.cosmetics.menu.CosmeticsMenuCatalog
import btcrenaud.cosmetics.service.CosmeticOwnership
import com.typewritermc.core.entries.Query
import org.bukkit.entity.Player

/** Where a cosmetic stands for one player. A closed set: a `when` over it is exhaustive. */
enum class CosmeticState {
    /** The player does not own it (no unlock, no permission, criteria unmet), even if an old choice still names it. */
    LOCKED,

    /** Owned and not worn. */
    OWNED,

    /** Owned and worn in its category. */
    EQUIPPED,
}

/**
 * What a menu reads about one cosmetic, for one player. There is no price: the shop, on the menu's side, owns it.
 *
 * @property id the definition id: the key of every write operation of [CosmeticsContract].
 * @property name the name players read.
 * @property rarity the rarity tier; [rarityLabel] and [rarityColor] are its label (MiniMessage allowed) and `#RRGGBB` colour as
 * the cosmetics settings word it.
 * @property categoryId the key the category groups and equips under; [categoryLabel] is its display name.
 * @property variantGroup the group key shared by the colour variants of one cosmetic; empty when it has none. Each variant is a
 * definition of its own with its own [state].
 * @property activeVariantId the id of the variant of [variantGroup] this player wears; null when none is worn or there is no group.
 * @property acquisition how to obtain it, MiniMessage allowed (the definition's `acquisition` field); empty when not told.
 */
data class CosmeticView(
    val id: String,
    val name: String,
    val rarity: CosmeticRarity,
    val rarityLabel: String,
    val rarityColor: String,
    val categoryId: String,
    val categoryLabel: String,
    val state: CosmeticState,
    val variantGroup: String,
    val activeVariantId: String?,
    val acquisition: String,
)

/**
 * The contract between Cosmetics and the menu screens.
 *
 * A menu reads [views] and writes through the operations below instead of reaching into the definitions, the ownership
 * rule and the persistence service one by one. It is a Kotlin API consumed `compileOnly`, not a wire format: there is
 * nothing to serialize, and the shape is pinned by tests instead.
 *
 * Threading: reads use [CosmeticOwnership.owns], so call them on a thread that already reads player facts. Writes only
 * update the in-memory state and schedule one debounced save (see `CosmeticsPersistenceService`); they touch no world or entity.
 */
object CosmeticsContract {

    /**
     * Every accepted cosmetic (see [CosmeticsMenuCatalog.definitions]) as [player] sees it, in catalogue order.
     * Filtering, sorting and the ownership filter are the screen's business.
     */
    fun views(player: Player): List<CosmeticView> = viewsFrom(
        definitions = CosmeticsMenuCatalog.definitions(),
        findCategory = { Query.findById(CosmeticCategoryEntry::class, it) },
        settings = CosmeticsSettingsEntry.read(),
        owns = { CosmeticOwnership.owns(player, it) },
        active = CosmeticsPersistenceService.getActiveCosmetics(player),
    )

    /** Pure core of [views]: [active] maps a category key to the id of the cosmetic worn there. */
    internal fun viewsFrom(
        definitions: List<CosmeticDefinitionEntry>,
        findCategory: (String) -> CosmeticCategoryEntry?,
        settings: CosmeticsSettingsEntry,
        owns: (CosmeticDefinitionEntry) -> Boolean,
        active: Map<String, String>,
    ): List<CosmeticView> {
        val known = definitions.mapNotNull { definition ->
            val category = definition.categoryEntry(findCategory) ?: return@mapNotNull null
            Known(definition, category, stateOf(owns(definition), active[category.key] == definition.id))
        }
        val wornVariantByGroup = known
            .filter { it.state == CosmeticState.EQUIPPED && it.definition.variantGroup.isNotBlank() }
            .distinctBy { it.definition.variantGroup }
            .associate { it.definition.variantGroup to it.definition.id }

        return known.map { (definition, category, state) ->
            val style = settings.styleOf(definition.rarity)
            CosmeticView(
                id = definition.id,
                name = definition.label,
                rarity = definition.rarity,
                rarityLabel = style.label,
                rarityColor = style.color,
                categoryId = category.key,
                categoryLabel = category.label,
                state = state,
                variantGroup = definition.variantGroup,
                activeVariantId = wornVariantByGroup[definition.variantGroup],
                acquisition = definition.acquisition,
            )
        }
    }

    /**
     * Wears the cosmetic [cosmeticId] for [player] in its category, replacing what they wore there.
     * Refused when the player does not own it: nothing changes and they receive the refusal message of the cosmetics settings
     * (`equipRefusedMessage`), unless [notify] is false (a menu, which reports the refusal in its own message zone, not in the chat).
     * Returns whether the cosmetic is now worn; false too for an id the catalogue does not know.
     */
    fun equip(player: Player, cosmeticId: String, notify: Boolean = true): Boolean {
        val definition = findDefinition(cosmeticId, CosmeticsMenuCatalog.definitions()) ?: return false
        return CosmeticOwnership.tryEquip(player, definition, notify)
    }

    /**
     * Takes the cosmetic [cosmeticId] off [player], without revoking it: they still own it. Only the cosmetic currently worn in
     * its category is removed; true when something was removed, false when [cosmeticId] is unknown or not what is worn there.
     */
    fun unequip(player: Player, cosmeticId: String): Boolean {
        val definition = findDefinition(cosmeticId, CosmeticsMenuCatalog.definitions()) ?: return false
        return unequipIfWorn(player, definition.id, definition.categoryId)
    }

    /**
     * Takes off whatever [player] wears in the category [categoryId] (its key, case ignored), and nothing in any other category.
     * True when something was removed; false when the catalogue declares no such category or nothing is worn in it.
     */
    fun unequipCategory(player: Player, categoryId: String): Boolean =
        unequipCategory(player, categoryId, CosmeticsMenuCatalog.categories().map { it.key })

    internal fun unequipCategory(player: Player, categoryId: String, declaredCategories: Collection<String>): Boolean {
        if (declaredCategories.none { it.equals(categoryId, ignoreCase = true) }) return false
        val storedKey = CosmeticsPersistenceService.getActiveCosmetics(player).keys
            .firstOrNull { it.equals(categoryId, ignoreCase = true) } ?: return false
        CosmeticsPersistenceService.unequipCosmetic(player, storedKey)
        return true
    }

    internal fun unequipIfWorn(player: Player, cosmeticId: String, categoryKey: String): Boolean {
        if (CosmeticsPersistenceService.getActiveCosmetics(player)[categoryKey] != cosmeticId) return false
        CosmeticsPersistenceService.unequipCosmetic(player, categoryKey)
        return true
    }

    internal fun findDefinition(cosmeticId: String, definitions: List<CosmeticDefinitionEntry>): CosmeticDefinitionEntry? =
        definitions.firstOrNull { it.id == cosmeticId }

    private data class Known(val definition: CosmeticDefinitionEntry, val category: CosmeticCategoryEntry, val state: CosmeticState)

    private fun stateOf(owned: Boolean, worn: Boolean): CosmeticState = when {
        !owned -> CosmeticState.LOCKED
        worn -> CosmeticState.EQUIPPED
        else -> CosmeticState.OWNED
    }
}

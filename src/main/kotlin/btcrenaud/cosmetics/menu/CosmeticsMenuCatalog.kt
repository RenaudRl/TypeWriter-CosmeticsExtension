package btcrenaud.cosmetics.menu

import btcrenaud.cosmetics.attach.attachProblem
import btcrenaud.cosmetics.attach.attachProblemMessage
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import com.typewritermc.core.entries.Query
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The catalogue of cosmetics, as the menu sees it.
 *
 * Categories are **never hardcoded**: they come from the `cosmetic_category` entries declared
 * in a page. A cosmetic whose `category` reference is empty or designates no category is
 * **refused on its own**: it does not enter the catalogue, a log names the entry, and the other
 * cosmetics load normally.
 */
object CosmeticsMenuCatalog {
    private val logger = LoggerFactory.getLogger(CosmeticsMenuCatalog::class.java)

    // The KClass overload, not the inline reified one: it stays valid when called from a scheduler task (see CosmeticsSettingsEntry.read).
    private fun findCategory(id: String): CosmeticCategoryEntry? = Query.findById(CosmeticCategoryEntry::class, id)

    private val refusals = RefusalLog(::findCategory) { logger.warn(it) }

    private fun logRefusal(refused: CosmeticDefinitionEntry) = refusals.report(refused)

    /**
     * The cosmetics whose category exists; the others are refused and logged once.
     * Every reader that draws or grants a cosmetic goes through this or [definition], never straight to the entries.
     */
    fun definitions(): List<CosmeticDefinitionEntry> =
        accept(Query.find<CosmeticDefinitionEntry>().toList(), ::findCategory, ::logRefusal)

    /** The definition of [cosmeticId], or null when there is none or it is refused (same rule as [definitions]). */
    fun definition(cosmeticId: String): CosmeticDefinitionEntry? =
        acceptedDefinition(cosmeticId, { Query.findById(CosmeticDefinitionEntry::class, it) }, ::findCategory, ::logRefusal)

    /** The definition of [id], or null when it does not exist or is refused. */
    internal fun acceptedDefinition(
        id: String,
        findDefinition: (String) -> CosmeticDefinitionEntry?,
        findCategory: (String) -> CosmeticCategoryEntry?,
        onRefused: (CosmeticDefinitionEntry) -> Unit,
    ): CosmeticDefinitionEntry? = findDefinition(id)?.let { accept(listOf(it), findCategory, onRefused).singleOrNull() }

    /** [definitions] whose category resolves through [findCategory]; [onRefused] is told of each other one. */
    internal fun accept(
        definitions: List<CosmeticDefinitionEntry>,
        findCategory: (String) -> CosmeticCategoryEntry?,
        onRefused: (CosmeticDefinitionEntry) -> Unit,
    ): List<CosmeticDefinitionEntry> {
        val (accepted, refused) = definitions.partition { definition ->
            definition.categoryEntry(findCategory)?.let { it.attachProblem() == null } == true
        }
        refused.forEach(onRefused)
        return accepted
    }

    internal fun refusalMessage(definition: CosmeticDefinitionEntry): String {
        val reference = definition.category.id
        val designated = if (reference.isBlank()) "an empty category" else "the unknown category '$reference'"
        return "[Cosmetics] Cosmetic '${definition.id}' (${definition.name}) is refused: it references $designated."
    }

    /** Grouping key of a category: its id, or its name when it has no id. */
    fun categoryKeyOf(category: CosmeticCategoryEntry): String = category.key

    fun categories(): List<CosmeticCategoryEntry> =
        Query.find<CosmeticCategoryEntry>().sortedBy { it.priority }.toList()
}

/**
 * Says why a definition is refused, once: a broken category reference once per definition and reference, a refused
 * attached category once for the whole category (not once per cosmetic it holds), not once per menu opening.
 */
internal class RefusalLog(
    private val findCategory: (String) -> CosmeticCategoryEntry?,
    private val warn: (String) -> Unit,
) {
    private val alreadyLogged = ConcurrentHashMap.newKeySet<String>()

    fun report(refused: CosmeticDefinitionEntry) {
        val category = refused.categoryEntry(findCategory)
        val problem = category?.attachProblem()
        if (category != null && problem != null) {
            if (alreadyLogged.add("category|${category.key}")) warn(category.attachProblemMessage(problem))
            return
        }
        if (alreadyLogged.add("${refused.id}|${refused.category.id}")) warn(CosmeticsMenuCatalog.refusalMessage(refused))
    }
}

/**
 * Sort state per player: **All** or **Owned**.
 *
 * It only lives for the duration of the session — a sort is a display convenience, not a preference
 * to persist, and resetting it to "All" on reconnection prevents a player from believing they lost
 * their cosmetics because they left the filter active.
 */
enum class CosmeticsOwnershipFilter(val id: String) {
    ALL("all"),
    OWNED("owned"),
    UNOWNED("unowned");

    fun matches(owned: Boolean): Boolean = when (this) {
        ALL -> true
        OWNED -> owned
        UNOWNED -> !owned
    }

    fun next(): CosmeticsOwnershipFilter = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromId(id: String): CosmeticsOwnershipFilter? =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

object CosmeticsSortState {
    private val filters = ConcurrentHashMap<UUID, CosmeticsOwnershipFilter>()

    fun filter(player: Player): CosmeticsOwnershipFilter = filters[player.uniqueId] ?: CosmeticsOwnershipFilter.ALL

    /** Compatibility for existing classic-menu layouts that only need the owned state. */
    fun ownedOnly(player: Player): Boolean = filter(player) == CosmeticsOwnershipFilter.OWNED

    fun select(player: Player, filter: CosmeticsOwnershipFilter): CosmeticsOwnershipFilter {
        if (filter == CosmeticsOwnershipFilter.ALL) filters.remove(player.uniqueId)
        else filters[player.uniqueId] = filter
        return filter
    }

    fun select(player: Player, id: String): Boolean =
        CosmeticsOwnershipFilter.fromId(id)?.let { select(player, it); true } ?: false

    fun toggle(player: Player): CosmeticsOwnershipFilter = select(player, filter(player).next())

    fun clear(player: Player) {
        filters.remove(player.uniqueId)
    }
}

/** The sort state and the menu position do not survive a disconnection: see [CosmeticsSortState]. */
class CosmeticsSortStateCleaner : Listener {
    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        CosmeticsSortState.clear(event.player)
        CosmeticsMenuStates.forget(event.player.uniqueId)
    }
}

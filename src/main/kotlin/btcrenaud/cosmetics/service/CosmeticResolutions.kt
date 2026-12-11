package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.attach.AttachPlan
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import java.util.concurrent.ConcurrentHashMap

/** What the tick needs of an attached category, read from its entry once: the bounded settings, the order of service and the entities it costs. */
internal class ResolvedAttach(val category: CosmeticCategoryEntry, val settings: AttachSettings, val priority: Int, val cost: Int)

/** An equipped cosmetic as its entries say it: [attach] is null for an item cosmetic and for a historical (NONE) category. */
internal class ResolvedCosmetic(val definition: CosmeticDefinitionEntry, val attach: ResolvedAttach?)

/**
 * The entries of the equipped cosmetics, resolved once and kept, instead of at each tick of each player (a registry
 * lookup by reflection, a category lookup, the injection of the engine). The entries cannot change under it: an edit
 * reloads Typewriter, which unloads the extension ([clear]) and loads it again with new entries. One equipped
 * cosmetic that is taken off is [forget]ten; the rest stays until the next reload, bounded by the number of definitions. What is not found is not kept:
 * it is asked again, as a definition that is still loading or refused must be.
 */
internal class CosmeticResolutions(
    private val resolve: (cosmeticId: String) -> ResolvedCosmetic?,
    private val readSettings: () -> CosmeticsSettingsEntry,
) {
    private val resolved = ConcurrentHashMap<String, ResolvedCosmetic>()

    @Volatile
    private var settings: CosmeticsSettingsEntry? = null

    fun of(cosmeticId: String): ResolvedCosmetic? = resolved[cosmeticId] ?: resolve(cosmeticId)?.also { resolved[cosmeticId] = it }

    /** The settings entry (or its defaults), read once. */
    fun settings(): CosmeticsSettingsEntry = settings ?: readSettings().also { settings = it }

    /** [cosmeticId] is no longer worn: its resolution goes, the next wearer resolves it again. */
    fun forget(cosmeticId: String) {
        resolved.remove(cosmeticId)
    }

    /** The entries are about to be replaced (unload): nothing resolved survives. */
    fun clear() {
        resolved.clear()
        settings = null
    }

    companion object {
        /** [definition] with what its category gives; null when there is no definition. [categoryOf] and [priorityOf] read the entries. */
        fun resolveFrom(
            definition: CosmeticDefinitionEntry?,
            categoryOf: (CosmeticDefinitionEntry) -> CosmeticCategoryEntry?,
            priorityOf: (CosmeticCategoryEntry) -> Int,
        ): ResolvedCosmetic? {
            definition ?: return null
            val category = definition.takeIf { it.isEntityCosmetic }?.let(categoryOf)?.takeIf { it.attachMode != AttachMode.NONE }
                ?: return ResolvedCosmetic(definition, attach = null)
            val settings = AttachSettings.of(category)
            return ResolvedCosmetic(definition, ResolvedAttach(category, settings, priorityOf(category), AttachPlan.COST))
        }
    }
}

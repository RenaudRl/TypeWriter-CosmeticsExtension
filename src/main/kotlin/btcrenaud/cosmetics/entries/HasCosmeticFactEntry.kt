package btcrenaud.cosmetics.entries

import btcrenaud.cosmetics.service.CosmeticOwnership
import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.entries.Query
import com.typewritermc.core.entries.emptyRef
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.engine.paper.entry.entries.GroupEntry
import com.typewritermc.engine.paper.entry.entries.ReadableFactEntry
import com.typewritermc.engine.paper.facts.FactData
import org.bukkit.entity.Player

@Entry(
    "has_cosmetic_fact",
    "Checks if a player has a specific cosmetic unlocked.",
    Colors.CYAN,
    "mdi:help-circle"
)
@Tags("cosmetics", "fact")
class HasCosmeticFactEntry(
    override val id: String = "",
    override val name: String = "",
    override val comment: String = "",
    override val group: Ref<GroupEntry> = emptyRef(),
    
    @Help("ID of the cosmetic to check.")
    val cosmeticId: String = "",
    
    @Help("Reference to the player data artifact. If empty, tries to find the default one.")
    val artifact: Ref<PlayerCosmeticsArtifactEntry> = emptyRef(),
) : ReadableFactEntry {

    override fun readSinglePlayer(player: Player): FactData {
        // Same lookup as the menu: the entry id or the cosmeticId both designate a definition.
        val definition = Query.find<CosmeticDefinitionEntry>().firstOrNull { it.id == cosmeticId || it.cosmeticId == cosmeticId }
        val isOwned = if (definition != null) {
            CosmeticOwnership.owns(player, definition)
        } else {
            // No definition (stale id): keep the historical raw check on the stored unlocks.
            cosmeticId in btcrenaud.cosmetics.CosmeticsPersistenceService.getUnlockedCosmetics(player.uniqueId)
        }
        return if (isOwned) FactData(1) else FactData(0)
    }
}

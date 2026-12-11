package btcrenaud.cosmetics.entries

import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.engine.paper.entry.entries.ArtifactEntry

@Tags("cosmetics", "artifact")
@Entry(
    "player_cosmetics_artifact",
    "Stores player unlocked cosmetics",
    Colors.YELLOW,
    "mdi:tshirt-crew"
)
class PlayerCosmeticsArtifactEntry(
    override val id: String = "",
    override val name: String = "",
    @Help("Artifact identifier")
    override val artifactId: String = "",
) : ArtifactEntry

package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.PlayerCosmeticsArtifactEntry
import com.typewritermc.core.entries.Query
import com.typewritermc.engine.paper.entry.AssetManager
import com.typewritermc.engine.paper.entry.entries.ArtifactEntry
import org.koin.java.KoinJavaComponent
import java.io.IOException

/** Where the persistence service reads and writes the cosmetics artifact; replaceable by tests. */
internal interface ArtifactStore {
    /** False when the artifact entry is missing or has no generated id: nothing can be read or written. */
    fun isConfigured(): Boolean

    /** The stored content, or null when nothing was ever stored. Throws when the content exists but cannot be read. */
    suspend fun read(): String?

    /** Replaces the stored content. Throws when it cannot be written. */
    suspend fun write(content: String)
}

/** The Typewriter [AssetManager], called from the persistence IO scope and never from a game thread. */
internal object EngineArtifactStore : ArtifactStore {
    private fun entry(): ArtifactEntry? =
        Query.find<PlayerCosmeticsArtifactEntry>().firstOrNull()?.takeIf { it.artifactId.isNotBlank() }

    private fun assetManager(): AssetManager = KoinJavaComponent.get(AssetManager::class.java)

    override fun isConfigured(): Boolean = entry() != null

    override suspend fun read(): String? {
        val entry = entry() ?: throw IllegalStateException("The cosmetics artifact entry is missing or has no id")
        val assets = assetManager()
        // fetchStringAsset answers null both for "never stored" and for a failed read: only the first is a clean start.
        if (!assets.containsAsset(entry)) return null
        return assets.fetchStringAsset(entry) ?: throw IOException("The cosmetics artifact exists but could not be read")
    }

    override suspend fun write(content: String) {
        val entry = entry() ?: throw IllegalStateException("The cosmetics artifact entry is missing or has no id")
        assetManager().storeStringAsset(entry, content)
    }
}

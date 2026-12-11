package btcrenaud.cosmetics

import java.io.IOException

/** In-memory [ArtifactStore]: [cosmeticsContent] is what a read returns (null = never stored); every write is recorded. */
internal class FakeArtifactStore(
    var cosmeticsContent: String? = null,
    var failReads: Boolean = false,
) : ArtifactStore {
    val writes = mutableListOf<String>()

    override fun isConfigured(): Boolean = true

    override suspend fun read(): String? {
        if (failReads) throw IOException("simulated read failure")
        return cosmeticsContent
    }

    override suspend fun write(content: String) {
        writes += content
    }
}

package btcrenaud.cosmetics.demo

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.typewritermc.engine.paper.entry.StagingManager
import com.typewritermc.engine.paper.plugin
import com.typewritermc.loader.ExtensionLoader
import org.koin.java.KoinJavaComponent
import java.io.File

/**
 * The demo pages go through Typewriter's own staging, the store the web panel edits: a page file dropped on disk while
 * the server runs is unknown to the staging, and the next publish from the panel sweeps it away.
 */
internal class StagingDemoPageStore(
    private val staging: StagingManager = KoinJavaComponent.get(StagingManager::class.java),
) : DemoPageStore {
    override fun pageIds(): Set<String> = staging.pages.keys.toSet()

    override fun foreignDraft(): List<String> = CosmeticsDemo.foreignDraft(staging.pages, publishedPages())

    /** The page files Typewriter serves, by id; an unreadable one counts as absent, so it shows as a change: never published by surprise. */
    private fun publishedPages(): Map<String, JsonObject> =
        File(plugin.dataFolder, "pages").listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull { file ->
            runCatching { JsonParser.parseString(file.readText()).asJsonObject }.getOrNull()?.let { file.nameWithoutExtension to it }
        }.toMap()

    override fun create(page: JsonObject): Result<Unit> = staging.createPage(page).map { }

    override fun delete(pageId: String): Result<Unit> = staging.deletePage(pageId).map { }

    override suspend fun publish(): Result<Unit> = staging.publish().map { }

    companion object {
        /** Whether a loaded extension declares the entry type [type] (BetterModelExtension's `bettermodel_definition`). */
        fun declaresEntryType(type: String): Boolean = runCatching {
            KoinJavaComponent.get<ExtensionLoader>(ExtensionLoader::class.java).extensionJson.any { extension ->
                extension.takeIf { it.isJsonObject }?.asJsonObject?.getAsJsonArray("entries")
                    ?.any { it.isJsonObject && it.asJsonObject.get("id")?.asString == type } == true
            }
        }.getOrDefault(false)
    }
}

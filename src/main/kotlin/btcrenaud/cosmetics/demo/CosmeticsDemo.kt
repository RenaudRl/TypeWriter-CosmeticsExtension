package btcrenaud.cosmetics.demo

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** The pages Typewriter holds, as the demo needs them: by id, created and deleted one by one, then published at once. */
internal interface DemoPageStore {
    fun pageIds(): Set<String>

    /** The pages other than the demo's whose staged version differs from the published one: see [CosmeticsDemo.foreignDraft]. */
    fun foreignDraft(): List<String>
    fun create(page: JsonObject): Result<Unit>
    fun delete(pageId: String): Result<Unit>
    suspend fun publish(): Result<Unit>
}

/**
 * What an install or a removal did: the pages it changed, those it left, and the first error met (null when none).
 * [foreignDraft] is not empty when it refused to run because the staging holds unpublished changes to those other pages.
 */
internal data class DemoOutcome(
    val changed: List<String>,
    val untouched: List<String>,
    val error: String? = null,
    val foreignDraft: List<String> = emptyList(),
)

/** What a demo command does when the staging holds unpublished changes to other pages, which its publish would carry too. */
internal enum class ForeignDraft {
    /** Stage nothing and say which pages: the admin publishes or discards them first. The default. */
    REFUSE,

    /** Stage the demo and publish it with those changes (`--force`). */
    PUBLISH_ALONG,
}

/** What the demo adds besides its fixed pages, read from the server when the command runs. */
internal data class DemoOptions(
    /** A cosmetics artifact entry exists outside the demo: the demo then does not add its own. */
    val hasOwnArtifact: Boolean,
    /** OmniGUI is installed: without it the menu page is left out, its entries naming types no extension declares. */
    val hasOmniGui: Boolean,
    /** The model engine present: the eight [DemoModels] are added as 3D cosmetics for it. Null: the demo stays vanilla. */
    val engine: DemoEngine? = null,
)

/**
 * The demo pack: Typewriter pages (categories, nine vanilla cosmetics covering every attach mode, the eight 3D
 * [DemoModels] when a model engine runs, the OmniGUI menu design
 * when OmniGUI is installed, the data artifact) written through Typewriter's own staging, then published. Every page id starts with [PREFIX], and
 * removal deletes only the pages of [PAGE_IDS], so nothing an admin wrote is ever touched. Both are idempotent: an
 * install skips the pages already there, a removal skips those already gone.
 */
internal object CosmeticsDemo {
    const val PREFIX = "cosmetics_demo_"
    const val CONTENT_PAGE = "${PREFIX}content"
    const val MENU_PAGE = "${PREFIX}menu"
    const val DATA_PAGE = "${PREFIX}data"
    val PAGE_IDS = listOf(CONTENT_PAGE, MENU_PAGE, DATA_PAGE)

    private const val CATEGORY_TYPE = "cosmetic_category"

    // The vanilla demo cosmetics keep priority 0; the 3D ones sit above them (the demo's own content, not a gameplay value).
    private const val MODEL_PRIORITY = 10
    private const val RESOURCE_DIR = "/cosmetics-demo/"

    /** The pages to install for [options]; [read] returns the text of a resource of the jar. */
    fun pages(options: DemoOptions, read: (String) -> String = ::resource): List<JsonObject> {
        val content = parse(read("content.json"))
        options.engine?.let { content.add("entries", withModels(content.getAsJsonArray("entries"), it)) }
        return expected(options).map { pageId ->
            when (pageId) {
                CONTENT_PAGE -> content
                MENU_PAGE -> parse(read("menu.json"))
                else -> parse(read("data.json"))
            }
        }
    }

    /** The ids of the pages [pages] writes for [options], in [PAGE_IDS] order. */
    fun expected(options: DemoOptions): List<String> = PAGE_IDS.filter { pageId ->
        when (pageId) {
            MENU_PAGE -> options.hasOmniGui
            DATA_PAGE -> !options.hasOwnArtifact
            else -> true
        }
    }

    /** Stages the [pages] that are not there yet, without publishing: see [publish]. Refused by default over a foreign draft. */
    fun install(store: DemoPageStore, pages: List<JsonObject>, draft: ForeignDraft = ForeignDraft.REFUSE): DemoOutcome {
        refusal(store, draft)?.let { return it }
        val present = store.pageIds()
        val (skipped, missing) = pages.partition { it.pageId() in present }
        val created = mutableListOf<String>()
        for (page in missing) {
            store.create(page).onFailure { return DemoOutcome(created, skipped.map { it.pageId() }, it.message ?: page.pageId()) }
            created += page.pageId()
        }
        return DemoOutcome(created, skipped.map { it.pageId() })
    }

    /** Stages the deletion of the demo pages that are there, without publishing: see [publish]. Refused like [install]. */
    fun remove(store: DemoPageStore, draft: ForeignDraft = ForeignDraft.REFUSE): DemoOutcome {
        refusal(store, draft)?.let { return it }
        val present = store.pageIds()
        val (toDelete, absent) = PAGE_IDS.partition { it in present }
        val deleted = mutableListOf<String>()
        for (pageId in toDelete) {
            store.delete(pageId).onFailure { return DemoOutcome(deleted, absent, it.message ?: pageId) }
            deleted += pageId
        }
        return DemoOutcome(deleted, absent)
    }

    /**
     * Publishes what [outcome] staged, once, when it changed pages without error; returns the publish error, or null.
     * Call it LAST, with the reply already built: the publish reloads every extension and closes this jar's class
     * loader, so a class of the jar that was not loaded before it can no longer load.
     */
    suspend fun publish(store: DemoPageStore, outcome: DemoOutcome): String? {
        if (outcome.error != null || outcome.changed.isEmpty()) return null
        return store.publish().exceptionOrNull()?.let { it.message ?: "publish failed" }
    }

    /**
     * The pages, other than the demo's, that [staged] (Typewriter's staging) changes against [published] (the page files):
     * created, edited or deleted. Typewriter publishes the whole staging at once and has no publish of one page, so these
     * would go live with the demo. Each page is compared as Typewriter loads it: id taken from the file, entryPositions
     * always present.
     */
    fun foreignDraft(staged: Map<String, JsonObject>, published: Map<String, JsonObject>): List<String> =
        (staged.keys + published.keys - PAGE_IDS.toSet()).filter { id ->
            staged[id]?.asLoaded(id) != published[id]?.asLoaded(id)
        }.sorted()

    private fun refusal(store: DemoPageStore, draft: ForeignDraft): DemoOutcome? = when (draft) {
        ForeignDraft.PUBLISH_ALONG -> null
        ForeignDraft.REFUSE -> store.foreignDraft().takeIf { it.isNotEmpty() }?.let { DemoOutcome(emptyList(), emptyList(), foreignDraft = it) }
    }

    private fun JsonObject.asLoaded(id: String): JsonObject = deepCopy().apply {
        addProperty("id", id)
        if (get("entryPositions")?.isJsonObject != true) add("entryPositions", JsonObject())
    }

    /** The ids of [DemoModels] that [probe] does not know, in [DemoModels.ALL] order. */
    fun missingModels(probe: DemoModelProbe): List<String> = DemoModels.ALL.map { it.id }.filterNot(probe::isLoaded)

    /** The pages of [expected] present in [store]. */
    fun present(store: DemoPageStore, options: DemoOptions): List<String> = store.pageIds().let { ids -> expected(options).filter { it in ids } }

    /**
     * [entries] with the 3D cosmetic of every [DemoModels] added for [engine], right after the categories: the vanilla
     * cosmetics of a category come after them in the page, and their [MODEL_PRIORITY] is above the vanilla one.
     */
    private fun withModels(entries: JsonArray, engine: DemoEngine): JsonArray {
        val (categories, others) = entries.map { it.asJsonObject }.partition { it["type"].asString == CATEGORY_TYPE }
        val models = DemoModels.ALL.flatMap { listOf(modelEntry(it, engine), modelCosmetic(it)) }
        return JsonArray().apply { (categories + models + others).forEach(::add) }
    }

    private fun modelCosmetic(model: DemoModel) = JsonObject().apply {
        addProperty("id", "${PREFIX}cosm_${model.id}")
        addProperty("name", "${PREFIX}cosm_${model.id}")
        addProperty("type", "cosmetic_definition")
        addProperty("displayName", model.displayName)
        addProperty("cosmeticId", "${PREFIX}cosm_${model.id}")
        addProperty("rarity", "MYTHIC")
        addProperty("acquisition", "<gray>Demo cosmetic")
        addProperty("priority", MODEL_PRIORITY)
        addProperty("category", "${PREFIX}cat_${model.categoryKey}")
        addProperty("model", "${PREFIX}model_${model.id}")
        // Written out: a definition without menuIcon shows as an empty slot of the menu.
        add("menuIcon", materialItem(model.icon))
    }

    private fun modelEntry(model: DemoModel, engine: DemoEngine) = JsonObject().apply {
        addProperty("id", "${PREFIX}model_${model.id}")
        addProperty("name", "${PREFIX}model_${model.id}")
        when (engine) {
            DemoEngine.BETTER_MODEL -> {
                addProperty("type", "bettermodel_definition")
                addProperty("modelId", model.id)
            }
            DemoEngine.MODEL_ENGINE -> {
                addProperty("type", "modelengine_cosmetic_definition")
                addProperty("blueprint", model.id)
            }
        }
    }

    /** A Typewriter item of [material], as the web editor writes it. */
    private fun materialItem(material: String) = parse("""{"case":"custom_item","value":{"components":[{"case":"material","value":{"material":"$material"}}]}}""")

    private fun JsonObject.pageId(): String = get("id").asString

    private fun parse(text: String): JsonObject = JsonParser.parseString(text).asJsonObject

    private fun resource(name: String): String =
        checkNotNull(CosmeticsDemo::class.java.getResourceAsStream(RESOURCE_DIR + name)) { "Missing demo resource $name" }
            .use { it.readBytes().toString(Charsets.UTF_8) }
}

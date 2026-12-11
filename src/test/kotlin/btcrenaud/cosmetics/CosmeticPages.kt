package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.typewritermc.core.serialization.createDataSerializerGson
import com.typewritermc.engine.paper.loader.serializers.EntryReferenceSerializer
import com.typewritermc.engine.paper.loader.serializers.OptionalSerializer
import com.typewritermc.engine.paper.loader.serializers.VarSerializer

/**
 * A sample of real bench pages (`src/test/resources/pages/cosmetics_sample.json`) and the way the engine reads them:
 * `Library.parseEntry` calls `gson.fromJson(json, entryClass)` on the Gson built by `createDataSerializerGson`.
 * Taken from a test server's pages with only the names neutralised (ids, models and namespaces renamed `example`):
 * two definitions per bench category, the 14 bench categories, plus the nameplate and pseudo frame categories and
 * one definition of each. The field layout is the one the web editor writes.
 */
internal object CosmeticPages {
    private val gson = createDataSerializerGson(listOf(VarSerializer(), EntryReferenceSerializer(), OptionalSerializer()))

    val sample: List<JsonObject> = run {
        val stream = checkNotNull(CosmeticPages::class.java.getResourceAsStream("/pages/cosmetics_sample.json")) {
            "Missing test resource /pages/cosmetics_sample.json"
        }
        val page = stream.use { JsonParser.parseReader(it.reader(Charsets.UTF_8)).asJsonObject }
        page.getAsJsonArray("entries").map { it.asJsonObject }
    }

    val definitionJsons: List<JsonObject> = sample.filter { it["type"].asString == "cosmetic_definition" }

    val categoryJsons: List<JsonObject> = sample.filter { it["type"].asString == "cosmetic_category" }

    fun decodeDefinition(json: JsonObject): CosmeticDefinitionEntry = gson.fromJson(json, CosmeticDefinitionEntry::class.java)

    fun decodeDefinition(json: String): CosmeticDefinitionEntry = decodeDefinition(JsonParser.parseString(json).asJsonObject)

    fun decodeCategory(json: JsonObject): CosmeticCategoryEntry = gson.fromJson(json, CosmeticCategoryEntry::class.java)
}

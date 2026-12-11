package btcrenaud.cosmetics

import btcrenaud.cosmetics.demo.CosmeticsDemo
import btcrenaud.cosmetics.demo.DemoEngine
import btcrenaud.cosmetics.demo.DemoModelProbes
import btcrenaud.cosmetics.demo.DemoModels
import btcrenaud.cosmetics.demo.DemoOptions
import btcrenaud.cosmetics.demo.DemoPageStore
import btcrenaud.cosmetics.demo.ForeignDraft
import btcrenaud.cosmetics.entries.AttachMode
import com.google.gson.JsonObject
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/** An in-memory staging: pages by id, how many publishes were asked, and the other pages it holds unpublished changes to. */
private class FakePageStore(vararg existing: String, private val foreign: List<String> = emptyList()) : DemoPageStore {
    val pages = existing.associateWith { JsonObject() }.toMutableMap()
    var publishes = 0

    override fun pageIds(): Set<String> = pages.keys.toSet()
    override fun foreignDraft(): List<String> = foreign
    override fun create(page: JsonObject): Result<Unit> {
        val id = page["id"].asString
        if (id in pages) return Result.failure(IllegalStateException("Page with that id already exists"))
        pages[id] = page
        return Result.success(Unit)
    }
    override fun delete(pageId: String): Result<Unit> =
        if (pages.remove(pageId) != null) Result.success(Unit) else Result.failure(IllegalStateException("no page $pageId"))
    override suspend fun publish(): Result<Unit> {
        publishes++
        return Result.success(Unit)
    }
}

class CosmeticsDemoSpec : FunSpec({
    val noArtifact = DemoOptions(hasOwnArtifact = false, hasOmniGui = true)

    // install and remove only stage: the caller builds its reply, then publishes LAST, because the publish reloads every
    // extension and closes this jar's class loader (NoClassDefFoundError of DemoOutcome on the bench, 07/12).
    suspend fun installAndPublish(store: DemoPageStore) =
        CosmeticsDemo.install(store, CosmeticsDemo.pages(noArtifact)).also { CosmeticsDemo.publish(store, it) }

    suspend fun removeAndPublish(store: DemoPageStore) = CosmeticsDemo.remove(store).also { CosmeticsDemo.publish(store, it) }

    context("the publish comes last") {
        test("install and remove stage the pages without publishing") {
            val store = FakePageStore()

            CosmeticsDemo.install(store, CosmeticsDemo.pages(noArtifact))
            CosmeticsDemo.remove(store)

            store.publishes shouldBe 0
        }

        test("publish reports the publish error") {
            val store = object : DemoPageStore by FakePageStore() {
                override suspend fun publish(): Result<Unit> = Result.failure(IllegalStateException("staging locked"))
            }

            CosmeticsDemo.publish(store, CosmeticsDemo.install(store, CosmeticsDemo.pages(noArtifact))) shouldBe "staging locked"
        }
    }

    // Typewriter publishes the whole staging at once: a demo command must not publish an admin's half-done edits (bench 07/12,
    // a staging of 02/11 would have replaced the 10 live pages of the server).
    context("a foreign draft is never published by surprise") {
        test("install refuses, stages nothing and publishes nothing while other pages have unpublished changes") {
            val store = FakePageStore(foreign = listOf("my_quests"))

            val outcome = CosmeticsDemo.install(store, CosmeticsDemo.pages(noArtifact))
            CosmeticsDemo.publish(store, outcome)

            outcome.foreignDraft shouldBe listOf("my_quests")
            outcome.changed shouldBe emptyList()
            store.pageIds() shouldBe emptySet()
            store.publishes shouldBe 0
        }

        test("remove refuses the same way") {
            val store = FakePageStore(*CosmeticsDemo.PAGE_IDS.toTypedArray(), foreign = listOf("my_quests"))

            val outcome = CosmeticsDemo.remove(store)
            CosmeticsDemo.publish(store, outcome)

            outcome.foreignDraft shouldBe listOf("my_quests")
            store.pageIds() shouldBe CosmeticsDemo.PAGE_IDS.toSet()
            store.publishes shouldBe 0
        }

        test("with --force the demo is staged and published along with the draft") {
            val store = FakePageStore(foreign = listOf("my_quests"))

            val outcome = CosmeticsDemo.install(store, CosmeticsDemo.pages(noArtifact), ForeignDraft.PUBLISH_ALONG)
            CosmeticsDemo.publish(store, outcome)

            outcome.changed shouldContainExactlyInAnyOrder CosmeticsDemo.PAGE_IDS
            store.publishes shouldBe 1
        }

        test("the foreign draft is every other page whose staged version differs from the published one") {
            fun page(id: String, value: String) = JsonObject().apply {
                addProperty("id", id)
                addProperty("name", value)
            }
            // Typewriter adds an empty entryPositions to every page it loads: that alone is not a change.
            val stagedSame = page("same", "a").apply { add("entryPositions", JsonObject()) }
            val published = mapOf(
                "same" to page("same", "a"), "edited" to page("edited", "old"), "deleted" to page("deleted", "x"),
                CosmeticsDemo.CONTENT_PAGE to page(CosmeticsDemo.CONTENT_PAGE, "old"),
            )
            val staged = mapOf(
                "same" to stagedSame, "edited" to page("edited", "new"), "created" to page("created", "x"),
                CosmeticsDemo.CONTENT_PAGE to page(CosmeticsDemo.CONTENT_PAGE, "new"),
            )

            CosmeticsDemo.foreignDraft(staged, published) shouldBe listOf("created", "deleted", "edited")
        }
    }

    context("install and remove are idempotent") {
        test("a second install adds nothing and does not publish again") {
            val store = FakePageStore()

            installAndPublish(store).changed shouldContainExactlyInAnyOrder CosmeticsDemo.PAGE_IDS
            val again = installAndPublish(store)

            again.changed shouldBe emptyList()
            again.untouched shouldContainExactlyInAnyOrder CosmeticsDemo.PAGE_IDS
            store.publishes shouldBe 1
        }

        test("remove takes away exactly what install put, and leaves the admin's own pages") {
            val store = FakePageStore("my_cosmetics", "my_menu")

            installAndPublish(store)
            removeAndPublish(store).changed shouldContainExactlyInAnyOrder CosmeticsDemo.PAGE_IDS

            store.pageIds() shouldBe setOf("my_cosmetics", "my_menu")
            store.publishes shouldBe 2
        }

        test("a second remove deletes nothing and does not publish") {
            val store = FakePageStore()
            installAndPublish(store)
            removeAndPublish(store)

            removeAndPublish(store).changed shouldBe emptyList()
            store.publishes shouldBe 2
        }

        test("an install after a partial removal puts back only the missing page") {
            val store = FakePageStore()
            CosmeticsDemo.install(store, CosmeticsDemo.pages(noArtifact))
            store.delete(CosmeticsDemo.MENU_PAGE)

            CosmeticsDemo.install(store, CosmeticsDemo.pages(noArtifact)).changed shouldBe listOf(CosmeticsDemo.MENU_PAGE)
        }

        test("a failed write stops the install, reports it, and publishes nothing") {
            val fake = FakePageStore()
            val store = object : DemoPageStore by fake {
                override fun create(page: JsonObject): Result<Unit> = Result.failure(IllegalStateException("disk full"))
            }

            installAndPublish(store).error shouldBe "disk full"
            fake.publishes shouldBe 0
        }
    }

    context("what the pack holds") {
        val content = CosmeticsDemo.pages(noArtifact).single { it["id"].asString == CosmeticsDemo.CONTENT_PAGE }
            .getAsJsonArray("entries").map { it.asJsonObject }

        test("every page and entry id starts with the demo prefix, so removal can never touch another one") {
            CosmeticsDemo.pages(noArtifact).forEach { page ->
                page["id"].asString.startsWith(CosmeticsDemo.PREFIX) shouldBe true
                page.getAsJsonArray("entries").forEach { it.asJsonObject["id"].asString.startsWith(CosmeticsDemo.PREFIX) shouldBe true }
            }
        }

        test("nine cosmetics cover the four attach modes, two each, plus a skin") {
            val categories = content.filter { it["type"].asString == "cosmetic_category" }.map(CosmeticPages::decodeCategory)
            val definitions = content.filter { it["type"].asString == "cosmetic_definition" }.map(CosmeticPages::decodeDefinition)
            val modeOf = categories.associate { it.id to it.attachMode }

            definitions.size shouldBe 9
            definitions.groupingBy { modeOf.getValue(it.category.id) }.eachCount() shouldBe
                AttachMode.entries.associateWith { if (it == AttachMode.NONE) 1 else 2 }
        }

        test("every model a cosmetic names is on the same page") {
            val ids = content.map { it["id"].asString }.toSet()
            content.filter { it["type"].asString == "cosmetic_definition" && it.has("model") }
                .forEach { ids.contains(it["model"].asString) shouldBe true }
        }

        // Without the marker, OmniGUI's one-shot schema migration rewrites the page at its first start and asks for a reload.
        test("the menu design is written in OmniGUI's current schema") {
            CosmeticsDemo.pages(noArtifact).single { it["id"].asString == CosmeticsDemo.MENU_PAGE }.getAsJsonArray("entries")
                .map { it.asJsonObject }.filter { it["type"].asString == "open_gui" }
                .forEach { it["_omniGuiSchema"]?.asInt shouldBe 2 }
        }

        // The menu page names OmniGUI entries: without OmniGUI every load logged an ERROR and a WARN for it (bench 07/12).
        test("the menu page is left out when OmniGUI is not installed, and install adds it once OmniGUI runs") {
            val withoutOmniGui = noArtifact.copy(hasOmniGui = false)
            CosmeticsDemo.pages(withoutOmniGui).map { it["id"].asString } shouldBe listOf(CosmeticsDemo.CONTENT_PAGE, CosmeticsDemo.DATA_PAGE)

            val store = FakePageStore()
            CosmeticsDemo.install(store, CosmeticsDemo.pages(withoutOmniGui))
            CosmeticsDemo.install(store, CosmeticsDemo.pages(noArtifact)).changed shouldBe listOf(CosmeticsDemo.MENU_PAGE)
        }

        test("status counts the pages this server should hold: the menu page only with OmniGUI") {
            val store = FakePageStore(CosmeticsDemo.CONTENT_PAGE, CosmeticsDemo.DATA_PAGE)

            CosmeticsDemo.expected(noArtifact.copy(hasOmniGui = false)) shouldBe listOf(CosmeticsDemo.CONTENT_PAGE, CosmeticsDemo.DATA_PAGE)
            CosmeticsDemo.expected(noArtifact) shouldBe CosmeticsDemo.PAGE_IDS
            CosmeticsDemo.present(store, noArtifact.copy(hasOmniGui = false)) shouldBe listOf(CosmeticsDemo.CONTENT_PAGE, CosmeticsDemo.DATA_PAGE)
        }

        test("the data page is left out when the server already has a cosmetics artifact") {
            CosmeticsDemo.pages(DemoOptions(hasOwnArtifact = true, hasOmniGui = true)).map { it["id"].asString } shouldBe
                listOf(CosmeticsDemo.CONTENT_PAGE, CosmeticsDemo.MENU_PAGE)
        }

        // A definition written without menuIcon shows as an empty (yet clickable) slot of the menu (bench 07/12).
        test("every cosmetic has a menu icon, the model engine ones included") {
            CosmeticsDemo.pages(noArtifact.copy(engine = DemoEngine.MODEL_ENGINE)).first()
                .getAsJsonArray("entries").map { it.asJsonObject }.filter { it["type"].asString == "cosmetic_definition" }
                .forEach { (it["id"].asString to it.has("menuIcon")) shouldBe (it["id"].asString to true) }
        }
    }

    context("the 3D demo models follow the engine that runs") {
        fun entries(options: DemoOptions) = CosmeticsDemo.pages(options).first().getAsJsonArray("entries").map { it.asJsonObject }
        fun List<JsonObject>.ofType(type: String) = filter { it["type"].asString == type }
        val modelIds = DemoModels.ALL.map { it.id }

        test("the pack is the eight ids of the plan, two per mode") {
            modelIds shouldBe listOf(
                "cosdemo_backpack", "cosdemo_fairy_wings", "cosdemo_crystals",
                "cosdemo_leaves", "cosdemo_rain_cloud", "cosdemo_grimoire", "cosdemo_fox", "cosdemo_slime",
            )
            DemoModels.ALL.groupingBy { it.categoryKey }.eachCount().values.toSet() shouldBe setOf(2)
        }

        test("engine BETTER_MODEL adds one bettermodel_definition and one cosmetic per demo model") {
            val content = entries(noArtifact.copy(engine = DemoEngine.BETTER_MODEL))
            val definitions = content.ofType("bettermodel_definition")

            definitions.map { it["modelId"].asString } shouldBe modelIds
            DemoModels.ALL.forEach { model ->
                val cosmetic = content.single { it["id"].asString == "cosmetics_demo_cosm_${model.id}" }
                cosmetic["model"].asString shouldBe "cosmetics_demo_model_${model.id}"
                cosmetic["category"].asString shouldBe "cosmetics_demo_cat_${model.categoryKey}"
                content.single { it["id"].asString == cosmetic["category"].asString }["type"].asString shouldBe "cosmetic_category"
            }
            content.ofType("modelengine_cosmetic_definition") shouldBe emptyList()
        }

        test("engine MODEL_ENGINE adds modelengine_cosmetic_definition entries with blueprint cosdemo_*") {
            val content = entries(noArtifact.copy(engine = DemoEngine.MODEL_ENGINE))

            content.ofType("modelengine_cosmetic_definition").map { it["blueprint"].asString } shouldBe modelIds
            content.ofType("bettermodel_definition") shouldBe emptyList()
        }

        test("no engine keeps the vanilla demo and no model entry") {
            val content = entries(noArtifact)

            content.ofType("bettermodel_definition") shouldBe emptyList()
            content.ofType("modelengine_cosmetic_definition") shouldBe emptyList()
            content.ofType("cosmetic_definition").size shouldBe 9
        }

        test("both engines present: BetterModel only, never a second set of definitions") {
            DemoEngine.pick(betterModelDeclared = true, modelEngineRunning = true) shouldBe DemoEngine.BETTER_MODEL
            DemoEngine.pick(betterModelDeclared = false, modelEngineRunning = true) shouldBe DemoEngine.MODEL_ENGINE
            DemoEngine.pick(betterModelDeclared = true, modelEngineRunning = false) shouldBe DemoEngine.BETTER_MODEL
            DemoEngine.pick(betterModelDeclared = false, modelEngineRunning = false) shouldBe null
        }

        test("3D cosmetics are listed before the vanilla ones of their category") {
            val content = entries(noArtifact.copy(engine = DemoEngine.BETTER_MODEL))
            val cosmetics = content.ofType("cosmetic_definition")
            val modelCosmetics = DemoModels.ALL.map { "cosmetics_demo_cosm_${it.id}" }.toSet()
            val (threeD, vanilla) = cosmetics.partition { it["id"].asString in modelCosmetics }

            threeD.forEach { cosmetic ->
                val rivals = vanilla.filter { it["category"].asString == cosmetic["category"].asString }
                rivals.isNotEmpty() shouldBe true
                rivals.forEach { cosmetic["priority"].asInt shouldBeGreaterThan it["priority"].asInt }
            }
        }

        test("reinstalling leaves no entry from the old single engine cosmetic") {
            val old = JsonObject().apply {
                addProperty("id", CosmeticsDemo.CONTENT_PAGE)
                add("entries", com.google.gson.JsonArray().apply {
                    listOf("cosmetics_demo_model_bettermodel", "cosmetics_demo_cosm_bettermodel").forEach { add(JsonObject().apply { addProperty("id", it) }) }
                })
            }
            val store = FakePageStore().also { it.pages[CosmeticsDemo.CONTENT_PAGE] = old }
            val options = noArtifact.copy(engine = DemoEngine.BETTER_MODEL)

            CosmeticsDemo.remove(store)
            CosmeticsDemo.install(store, CosmeticsDemo.pages(options))

            val ids = store.pages.getValue(CosmeticsDemo.CONTENT_PAGE).getAsJsonArray("entries").map { it.asJsonObject["id"].asString }
            ids.filter { it.endsWith("_bettermodel") || it.endsWith("_modelengine") } shouldBe emptyList()
        }
    }

    context("demo status names the models the engine lacks") {
        test("missingModels lists the ids the probe does not know") {
            val known = DemoModels.ALL.map { it.id }.drop(1).dropLast(1).toSet()

            CosmeticsDemo.missingModels { it in known } shouldBe listOf(DemoModels.ALL.first().id, DemoModels.ALL.last().id)
        }

        test("missingModels is empty when all are loaded") {
            CosmeticsDemo.missingModels { true } shouldBe emptyList()
        }

        test("without the engine running no probe exists, so nothing is reported missing") {
            DemoModelProbes.of(DemoEngine.BETTER_MODEL) shouldBe null
            DemoModelProbes.of(DemoEngine.MODEL_ENGINE) shouldBe null
        }
    }
})

package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.service.CosmeticResolutions
import btcrenaud.cosmetics.service.ResolvedCosmetic
import com.typewritermc.core.entries.Ref
import com.typewritermc.engine.paper.entry.entries.EntityDefinitionEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

/** Perf: the entries of an equipped cosmetic are resolved once, not at each tick of each player. */
class CosmeticResolutionsSpec : FunSpec({
    fun definition(id: String, category: String = "cat") = CosmeticDefinitionEntry(
        id = id,
        name = id,
        model = Ref("model_$id", EntityDefinitionEntry::class),
        category = Ref(category, CosmeticCategoryEntry::class),
    )

    class Counting {
        var resolutions = 0
            private set

        fun resolver(known: Set<String>): (String) -> ResolvedCosmetic? = { id ->
            resolutions++
            if (id in known) ResolvedCosmetic(definition(id), attach = null) else null
        }
    }

    fun cache(counting: Counting, known: Set<String> = setOf("hat", "wings"), settings: () -> CosmeticsSettingsEntry = { CosmeticsSettingsEntry() }) =
        CosmeticResolutions(counting.resolver(known), settings)

    test("a worn cosmetic is resolved once over many ticks") {
        val counting = Counting()
        val cache = cache(counting)

        repeat(200) { cache.of("hat").shouldNotBeNull() }

        counting.resolutions shouldBe 1
    }

    test("every worn cosmetic is resolved once, and the answer is the same object at each tick") {
        val counting = Counting()
        val cache = cache(counting)
        val first = cache.of("hat")

        repeat(50) { cache.of("wings") }
        cache.of("hat").shouldBeSameInstanceAs(first)

        counting.resolutions shouldBe 2
    }

    test("a reload clears everything: the next tick resolves again, and finds the new entries") {
        val counting = Counting()
        val cache = cache(counting)
        val before = cache.of("hat")

        cache.clear()
        val after = cache.of("hat")

        counting.resolutions shouldBe 2
        (after !== before) shouldBe true
    }

    test("taking a cosmetic off forgets it alone: the others keep their resolution") {
        val counting = Counting()
        val cache = cache(counting)
        cache.of("hat")
        cache.of("wings")

        cache.forget("hat")
        cache.of("wings")
        cache.of("hat")

        counting.resolutions shouldBe 3
    }

    test("an unknown cosmetic is not kept: it is asked again, as a definition still loading must be") {
        val counting = Counting()
        val cache = cache(counting)

        cache.of("ghost").shouldBeNull()
        cache.of("ghost").shouldBeNull()

        counting.resolutions shouldBe 2
    }

    test("the settings entry is read once until the reload") {
        var reads = 0
        val cache = cache(Counting(), settings = { reads++; CosmeticsSettingsEntry() })

        repeat(100) { cache.settings() }
        reads shouldBe 1

        cache.clear()
        cache.settings()
        reads shouldBe 2
    }

    // --- what is resolved ---

    val floating = CosmeticCategoryEntry(id = "cat", name = "cat", attachMode = AttachMode.FLOAT, bobAmplitude = 5.0)

    test("an attached category gives its bounded settings, its priority and its cost (its one model), read once") {
        var priorityReads = 0
        val resolved = CosmeticResolutions.resolveFrom(definition("sword"), { floating }, { priorityReads++; 7 }).shouldNotBeNull()

        val attach = resolved.attach.shouldNotBeNull()
        attach.category shouldBe floating
        attach.settings shouldBe AttachSettings.of(floating)
        attach.settings.bobAmplitude shouldBe 1.0
        attach.priority shouldBe 7
        attach.cost shouldBe 1
        priorityReads shouldBe 1
    }

    test("a historical (NONE) category, an item cosmetic and an unknown category have no attach part, and no definition has no answer") {
        val legacy = CosmeticCategoryEntry(id = "cat", name = "cat", attachMode = AttachMode.NONE)
        CosmeticResolutions.resolveFrom(definition("old"), { legacy }, { 0 }).shouldNotBeNull().attach.shouldBeNull()
        CosmeticResolutions.resolveFrom(definition("lost"), { null }, { 0 }).shouldNotBeNull().attach.shouldBeNull()
        val item = CosmeticDefinitionEntry(id = "armor", itemModel = "example:armor", applicableCraftEngineIds = listOf("example:any"))
        CosmeticResolutions.resolveFrom(item, { error("an item cosmetic has no category to read") }, { 0 }).shouldNotBeNull().attach.shouldBeNull()
        CosmeticResolutions.resolveFrom(null, { floating }, { 0 }).shouldBeNull()
    }
})

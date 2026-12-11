package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.menu.CosmeticsMenuCatalog
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.text.Normalizer

/** `category` is a reference to a `cosmetic_category`, migrated from the old string, refused alone when broken. */
class CosmeticCategorySpec : FunSpec({
    fun category(id: String, name: String = id) = CosmeticCategoryEntry(id = id, name = name)

    fun legacy(id: String, category: String?): CosmeticDefinitionEntry {
        val written = category?.let { ""","category":"$it"""" }.orEmpty()
        return CosmeticPages.decodeDefinition("""{"id":"$id","name":"$id","type":"cosmetic_definition","cosmeticId":"$id"$written}""")
    }

    val benchCategories = CosmeticPages.categoryJsons.map(CosmeticPages::decodeCategory).associateBy { it.id }
    val inBench: (String) -> CosmeticCategoryEntry? = { benchCategories[it] }
    test("an old category string x is read as the category whose id is cosmetic_cat_x") {
        legacy("a", "epee").categoryEntry(inBench)?.id shouldBe "cosmetic_cat_epee"
        legacy("a", "epee").categoryKey(inBench) shouldBe "cosmetic_cat_epee"
    }

    test("the migration lower-cases the old string") {
        legacy("a", "Epee").categoryEntry(inBench)?.id shouldBe "cosmetic_cat_epee"
    }

    test("a reference that already is a category id is read as is, never prefixed") {
        legacy("a", "cosmetic_cat_epee").categoryEntry(inBench)?.id shouldBe "cosmetic_cat_epee"
        legacy("a", "nameplate").categoryEntry(inBench)?.id shouldBe "nameplate"
    }

    test("the id wins over the migrated id when both categories exist") {
        val both = listOf(category("Sword"), category("cosmetic_cat_sword")).associateBy { it.id }
        legacy("a", "Sword").categoryEntry { both[it] }?.id shouldBe "Sword"
    }
    test("the old string Misc is read as cosmetic_cat_misc") {
        val withMisc = benchCategories + ("cosmetic_cat_misc" to category("cosmetic_cat_misc", "divers"))
        legacy("a", "Misc").categoryEntry { withMisc[it] }?.id shouldBe "cosmetic_cat_misc"
        legacy("a", "Misc").categoryEntry { withMisc[it] }?.name shouldBe "divers"
    }
    test("an empty or broken reference has no category") {
        legacy("a", null).categoryEntry(inBench) shouldBe null
        legacy("a", "").categoryEntry(inBench) shouldBe null
        legacy("a", "no_such_category").categoryEntry(inBench) shouldBe null
        legacy("a", "no_such_category").categoryKey(inBench) shouldBe "no_such_category"
    }

    test("a definition with an empty or broken reference is refused alone and the others stay") {
        val good = legacy("good", "cosmetic_cat_epee")
        val empty = legacy("empty_ref", null)
        val broken = legacy("broken_ref", "no_such_category")
        val another = legacy("another_good", "Hache")
        val refused = mutableListOf<CosmeticDefinitionEntry>()

        val accepted = CosmeticsMenuCatalog.accept(listOf(good, empty, broken, another), inBench) { refused += it }

        accepted.map { it.id }.shouldContainExactly("good", "another_good")
        refused.map { it.id }.shouldContainExactly("empty_ref", "broken_ref")
    }

    test("a definition is looked up by id through the same refusal as the catalogue: a refused one is not found") {
        val all = listOf(legacy("good", "cosmetic_cat_epee"), legacy("empty_ref", null), legacy("broken_ref", "no_such_category")).associateBy { it.id }
        val refused = mutableListOf<CosmeticDefinitionEntry>()
        fun lookup(id: String) = CosmeticsMenuCatalog.acceptedDefinition(id, { all[it] }, inBench) { refused += it }

        lookup("good")?.id shouldBe "good"
        lookup("empty_ref") shouldBe null
        lookup("broken_ref") shouldBe null
        lookup("no_such_id") shouldBe null
        refused.map { it.id }.shouldContainExactly("empty_ref", "broken_ref")
    }

    test("the refusal log names the entry and its category") {
        val message = CosmeticsMenuCatalog.refusalMessage(legacy("broken_ref", "no_such_category"))
        message shouldContain "broken_ref"
        message shouldContain "no_such_category"
        CosmeticsMenuCatalog.refusalMessage(legacy("empty_ref", null)) shouldContain "empty_ref"
    }
    test("the fourteen bench categories exist and only the elytra one creates the equippable component") {
        val bench = listOf(
            "epee", "hache", "pioche", "lance", "canne", "trident", "arc",
            "arbalete", "bouclier", "casque", "plastron", "jambieres", "bottes", "elytre",
        ).map { "cosmetic_cat_$it" }
        bench.forEach { benchCategories.containsKey(it) shouldBe true }
        benchCategories.values.filter { it.createsEquippable }.map { it.id } shouldContainExactly listOf("cosmetic_cat_elytre")
    }

    // DEF-4 (Q-C10): pets and vehicles are not cosmetic categories of this family.
    test("no category of the bench pages is a pet or a vehicle one") {
        val forbidden = Regex("""(^|[^a-z])(pet|familier|vehicule|vehicle|monture|mount)([^a-z]|$)""")
        fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

        val offending = benchCategories.values.filter { forbidden.containsMatchIn(plain("${it.id} ${it.name} ${it.displayName}")) }

        benchCategories.isNotEmpty() shouldBe true
        offending.map { it.id } shouldBe emptyList()
    }

    test("every definition of the bench sample resolves to a category, so none is refused") {
        val definitions = CosmeticPages.definitionJsons.map(CosmeticPages::decodeDefinition)
        val refused = mutableListOf<CosmeticDefinitionEntry>()

        CosmeticsMenuCatalog.accept(definitions, inBench) { refused += it }.size shouldBe definitions.size

        refused.size shouldBe 0
        definitions.count { it.categoryEntry(inBench)?.createsEquippable == true } shouldBe 2
    }
})

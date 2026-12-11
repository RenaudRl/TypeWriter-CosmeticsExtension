package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticRarity
import btcrenaud.cosmetics.menu.CosmeticsButton
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import java.io.File

/** The example pages of the README decode into the entries they claim to hold, with the values they write. */
class ExamplePagesSpec : FunSpec({
    fun entries(name: String): List<JsonObject> =
        JsonParser.parseString(File("examples/$name").readText(Charsets.UTF_8)).asJsonObject
            .getAsJsonArray("entries").map { it.asJsonObject }

    val page = entries("cosmetics_example.json")

    test("the categories decode with their attach modes") {
        val categories = page.filter { it["type"].asString == "cosmetic_category" }.map(CosmeticPages::decodeCategory)
        categories.associate { it.id to it.attachMode } shouldBe mapOf(
            "example_cat_swords" to AttachMode.NONE,
            "example_cat_backpacks" to AttachMode.BONE,
            "example_cat_companions" to AttachMode.FOLLOW,
        )
        categories.first { it.id == "example_cat_backpacks" }.offsetY shouldBe -0.75
    }

    test("the definitions point at their category and model, and their rarity reads") {
        val definitions = page.filter { it["type"].asString == "cosmetic_definition" }.map(CosmeticPages::decodeDefinition)
        definitions.map { it.category.id } shouldContainExactlyInAnyOrder
            listOf("example_cat_swords", "example_cat_backpacks", "example_cat_companions")
        definitions.first { it.id == "example_cosm_chest_backpack" }.model.id shouldBe "example_backpack_display"
        definitions.first { it.id == "example_cosm_blaze_sword" }.isItemModelCosmetic shouldBe true
        definitions.first { it.id == "example_cosm_cake_companion" }.rarity shouldBe CosmeticRarity.LEGENDARY
    }

    test("every model a definition names is defined on the same page") {
        val ids = page.map { it["id"].asString }.toSet()
        page.filter { it["type"].asString == "cosmetic_definition" && it.has("model") }
            .forEach { ids.contains(it["model"].asString) shouldBe true }
    }

    test("the data page holds an artifact with an id, and the menu page the menu action and the design it names") {
        entries("cosmetics_data_example.json").single()["artifactId"].asString.shouldNotBeBlank()
        val menuPage = entries("cosmetics_menu_example.json")
        val menu = menuPage.single { it["type"].asString == "cosmetics_menu" }
        val design = menuPage.single { it["type"].asString == "open_gui" }
        menu["layoutMenu"].asString shouldBe design["id"].asString
    }

    test("the example design holds every Cosmetics button, and its markers fill a 9-tab row and 27-cosmetic pages") {
        val items = entries("cosmetics_menu_example.json").single { it["type"].asString == "open_gui" }
            .getAsJsonArray("layoutPool").single().asJsonObject["value"].asJsonObject.getAsJsonArray("items").map { it.asJsonObject }
        val buttons = items.map { it["buttonType"].asString }.filter { it.isNotEmpty() }
        buttons.toSet() shouldBe CosmeticsButton.entries.map { it.name }.toSet()
        fun slots(button: CosmeticsButton) = items.filter { it["buttonType"].asString == button.name }.sumOf { it["count"].asInt }
        slots(CosmeticsButton.COSMETICS_TAB_SLOT) shouldBe 9
        slots(CosmeticsButton.COSMETICS_ITEM_SLOT) shouldBe 27
    }
})

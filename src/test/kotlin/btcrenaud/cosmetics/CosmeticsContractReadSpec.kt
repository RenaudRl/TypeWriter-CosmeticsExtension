package btcrenaud.cosmetics

import btcrenaud.cosmetics.contract.CosmeticState
import btcrenaud.cosmetics.contract.CosmeticView
import btcrenaud.cosmetics.contract.CosmeticsContract
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticRarity
import btcrenaud.cosmetics.entries.CosmeticRarityStyle
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import com.typewritermc.core.entries.Ref
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

/**
 * What a menu reads about each cosmetic. The contract is a Kotlin object consumed compileOnly by a menu extension,
 * in the same JVM and classloader family as the extension: nothing is serialized, so the test pins its shape (fields and closed
 * state set) and its content instead of a wire format.
 */
class CosmeticsContractReadSpec : FunSpec({
    val categories = mapOf(
        "cosmetic_cat_epee" to CosmeticCategoryEntry(id = "cosmetic_cat_epee", name = "cosmetic_cat_epee", displayName = "Swords"),
        "cosmetic_cat_casque" to CosmeticCategoryEntry(id = "cosmetic_cat_casque", name = "cosmetic_cat_casque"),
    )

    fun definition(
        id: String,
        category: String = "cosmetic_cat_epee",
        rarity: CosmeticRarity = CosmeticRarity.COMMON,
        variantGroup: String = "",
        acquisition: String = "",
        name: String = id,
        displayName: String = "",
    ): CosmeticDefinitionEntry = CosmeticDefinitionEntry(
        id = id, name = name, displayName = displayName, rarity = rarity, variantGroup = variantGroup, acquisition = acquisition,
        category = Ref(category, CosmeticCategoryEntry::class),
    )

    fun read(
        definitions: List<CosmeticDefinitionEntry>,
        owned: Set<String> = emptySet(),
        active: Map<String, String> = emptyMap(),
        settings: CosmeticsSettingsEntry = CosmeticsSettingsEntry(),
    ): List<CosmeticView> = CosmeticsContract.viewsFrom(definitions, categories::get, settings, { it.id in owned }, active)

    test("a locked cosmetic reads as locked and carries the way to obtain it") {
        val view = read(listOf(definition("epee_a", acquisition = "<gold>Blacksmith quest"))).single()

        view.state shouldBe CosmeticState.LOCKED
        view.acquisition shouldBe "<gold>Blacksmith quest"
    }

    test("a definition without acquisition text reads with an empty way to obtain it") {
        read(listOf(definition("epee_a"))).single().acquisition shouldBe ""
    }

    test("owned and worn cosmetics read as owned and equipped") {
        val views = read(
            listOf(definition("epee_a"), definition("epee_b"), definition("epee_c")),
            owned = setOf("epee_a", "epee_b"),
            active = mapOf("cosmetic_cat_epee" to "epee_b"),
        ).associateBy { it.id }

        views.getValue("epee_a").state shouldBe CosmeticState.OWNED
        views.getValue("epee_b").state shouldBe CosmeticState.EQUIPPED
        views.getValue("epee_c").state shouldBe CosmeticState.LOCKED
    }

    test("a stale equipped id the player no longer owns reads as locked, never equipped") {
        read(listOf(definition("epee_a")), active = mapOf("cosmetic_cat_epee" to "epee_a")).single().state shouldBe CosmeticState.LOCKED
    }

    test("the name is the display name, else the entry name") {
        val views = read(listOf(definition("a", name = "entry_a", displayName = "Sword A"), definition("b", name = "entry_b"))).associateBy { it.id }

        views.getValue("a").name shouldBe "Sword A"
        views.getValue("b").name shouldBe "entry_b"
    }

    test("the category is its key and its label") {
        val views = read(listOf(definition("a"), definition("b", category = "cosmetic_cat_casque"))).associateBy { it.id }

        views.getValue("a").categoryId shouldBe "cosmetic_cat_epee"
        views.getValue("a").categoryLabel shouldBe "Swords"
        views.getValue("b").categoryId shouldBe "cosmetic_cat_casque"
        views.getValue("b").categoryLabel shouldBe "cosmetic_cat_casque"
    }

    test("a definition whose category designates nothing is left out, as the catalogue refuses it") {
        read(listOf(definition("a"), definition("lost", category = "cosmetic_cat_unknown"))).map { it.id } shouldContainExactly listOf("a")
    }

    test("the rarity is read with the label and colour of the settings, so editing the field changes what a menu reads") {
        val definitions = listOf(definition("a", rarity = CosmeticRarity.RARE))

        read(definitions).single().let {
            it.rarity shouldBe CosmeticRarity.RARE
            it.rarityLabel shouldBe CosmeticsSettingsEntry.DEFAULT_RARITY_RARE.label
            it.rarityColor shouldBe CosmeticsSettingsEntry.DEFAULT_RARITY_RARE.color
        }
        read(definitions, settings = CosmeticsSettingsEntry(rarityRare = CosmeticRarityStyle("Precious", "#112233"))).single().let {
            it.rarityLabel shouldBe "Precious"
            it.rarityColor shouldBe "#112233"
        }
    }

    test("variants of one group carry the group and the variant the player wears; a cosmetic outside any group has neither") {
        val views = read(
            listOf(
                definition("epee_red", variantGroup = "epee_example"),
                definition("epee_blue", variantGroup = "epee_example"),
                definition("epee_plain"),
            ),
            owned = setOf("epee_red", "epee_blue", "epee_plain"),
            active = mapOf("cosmetic_cat_epee" to "epee_blue"),
        ).associateBy { it.id }

        views.getValue("epee_red").variantGroup shouldBe "epee_example"
        views.getValue("epee_red").activeVariantId shouldBe "epee_blue"
        views.getValue("epee_blue").activeVariantId shouldBe "epee_blue"
        views.getValue("epee_plain").variantGroup shouldBe ""
        views.getValue("epee_plain").activeVariantId shouldBe null
    }

    test("a group whose variants are all unworn has no active variant") {
        val views = read(
            listOf(definition("epee_red", variantGroup = "g"), definition("epee_blue", variantGroup = "g")),
            owned = setOf("epee_red"),
        )

        views.map { it.activeVariantId } shouldBe listOf(null, null)
    }

    test("the shape of the contract is pinned: name, rarity, category, state, variant, group and way to obtain it, and no price") {
        CosmeticView::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }
            .shouldContainExactly(
                "id", "name", "rarity", "rarityLabel", "rarityColor", "categoryId", "categoryLabel",
                "state", "variantGroup", "activeVariantId", "acquisition",
            )
        CosmeticState.entries.map { it.name } shouldContainExactly listOf("LOCKED", "OWNED", "EQUIPPED")
    }
})

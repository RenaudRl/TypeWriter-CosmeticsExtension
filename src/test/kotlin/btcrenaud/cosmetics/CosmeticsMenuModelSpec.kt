package btcrenaud.cosmetics

import btcrenaud.cosmetics.contract.CosmeticState
import btcrenaud.cosmetics.contract.CosmeticView
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticRarity
import btcrenaud.cosmetics.menu.CategoryTab
import btcrenaud.cosmetics.menu.CosmeticClick
import btcrenaud.cosmetics.menu.CosmeticsButton
import btcrenaud.cosmetics.menu.CosmeticsButtonTags
import btcrenaud.cosmetics.menu.CosmeticsMenuModel
import btcrenaud.cosmetics.menu.CosmeticsMenuSection
import btcrenaud.cosmetics.menu.CosmeticsMenuSection.ACCESSORIES
import btcrenaud.cosmetics.menu.CosmeticsMenuSection.SKINS
import btcrenaud.cosmetics.menu.CosmeticsOwnershipFilter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun view(id: String, category: String, state: CosmeticState = CosmeticState.OWNED) = CosmeticView(
    id = id, name = id, rarity = CosmeticRarity.COMMON, rarityLabel = "Common", rarityColor = "#FFFFFF",
    categoryId = category, categoryLabel = category, state = state, variantGroup = "", activeVariantId = null, acquisition = "",
)

class CosmeticsMenuModelSpec : FunSpec({
    val categories = listOf(
        CategoryTab("hats", SKINS, priority = 2),
        CategoryTab("swords", SKINS, priority = 1),
        CategoryTab("backpacks", ACCESSORIES, priority = 0),
        CategoryTab("pets", ACCESSORIES, priority = 5),
    )

    test("a category without attach mode is a skin, every attach mode is an accessory, FOLLOW included") {
        CosmeticsMenuSection.of(AttachMode.NONE) shouldBe SKINS
        AttachMode.entries.filter { it != AttachMode.NONE }.forEach { CosmeticsMenuSection.of(it) shouldBe ACCESSORIES }
    }

    test("the tabs of a section are its categories by ascending priority") {
        CosmeticsMenuModel.tabs(categories, SKINS, limit = 9).map { it.key } shouldBe listOf("swords", "hats")
        CosmeticsMenuModel.tabs(categories, ACCESSORIES, limit = 9).map { it.key } shouldBe listOf("backpacks", "pets")
    }

    test("no more tabs than the design has tab markers") {
        val many = (0 until 12).map { CategoryTab("c$it", SKINS, it) }
        CosmeticsMenuModel.tabs(many, SKINS, limit = 5).map { it.key } shouldBe listOf("c0", "c1", "c2", "c3", "c4")
        CosmeticsMenuModel.tabs(many, SKINS, limit = 0) shouldBe emptyList()
    }

    test("an empty section gives way to the section that has categories") {
        val onlyAccessories = categories.filter { it.section == ACCESSORIES }
        CosmeticsMenuModel.section(onlyAccessories, SKINS) shouldBe ACCESSORIES
        CosmeticsMenuModel.section(categories, SKINS) shouldBe SKINS
        CosmeticsMenuModel.section(emptyList(), ACCESSORIES) shouldBe ACCESSORIES
    }

    test("the requested tab is kept when it exists, otherwise the first tab is selected") {
        val tabs = CosmeticsMenuModel.tabs(categories, SKINS, limit = 9)
        CosmeticsMenuModel.selectTab(tabs, "hats")?.key shouldBe "hats"
        CosmeticsMenuModel.selectTab(tabs, "pets")?.key shouldBe "swords"
        CosmeticsMenuModel.selectTab(tabs, null)?.key shouldBe "swords"
        CosmeticsMenuModel.selectTab(emptyList(), "hats") shouldBe null
    }

    test("a page holds only the selected category, in catalogue order, as many as the design has cosmetic markers") {
        val views = (0 until 30).map { view("h$it", "hats") } + view("s0", "swords")
        val first = CosmeticsMenuModel.page(views, "hats", CosmeticsOwnershipFilter.ALL, page = 0, perPage = 27)
        first.items.size shouldBe 27
        first.pageCount shouldBe 2
        val second = CosmeticsMenuModel.page(views, "hats", CosmeticsOwnershipFilter.ALL, page = 1, perPage = 27)
        second.items.map { it.id } shouldBe listOf("h27", "h28", "h29")
        CosmeticsMenuModel.page(views, "hats", CosmeticsOwnershipFilter.ALL, page = 0, perPage = 7).pageCount shouldBe 5
    }

    test("a design without cosmetic markers shows no cosmetic and a single page") {
        val views = listOf(view("h0", "hats"))
        CosmeticsMenuModel.page(views, "hats", CosmeticsOwnershipFilter.ALL, page = 3, perPage = 0).let {
            it.items shouldBe emptyList()
            it.page shouldBe 0
            it.pageCount shouldBe 1
        }
    }

    test("a button tag names its type whatever prefix the design gave it, and a marker its index") {
        CosmeticsButtonTags.typeOf("cosmetics_button:COSMETICS_FILTER") shouldBe CosmeticsButton.COSMETICS_FILTER
        CosmeticsButtonTags.typeOf("COSMETICS_FILTER") shouldBe CosmeticsButton.COSMETICS_FILTER
        CosmeticsButtonTags.typeOf("my:COSMETICS_ITEM_SLOT#4") shouldBe CosmeticsButton.COSMETICS_ITEM_SLOT
        CosmeticsButtonTags.typeOf("dungeon_button:DUNGEON_READY") shouldBe null
        CosmeticsButtonTags.markerIndex("cosmetics_button:COSMETICS_ITEM_SLOT#4") shouldBe 4
        CosmeticsButtonTags.markerIndex("COSMETICS_FILTER") shouldBe null
    }

    test("a page out of range is clamped, and an empty category still has one page") {
        val views = listOf(view("h0", "hats"))
        CosmeticsMenuModel.page(views, "hats", CosmeticsOwnershipFilter.ALL, page = 9, perPage = 27).page shouldBe 0
        CosmeticsMenuModel.page(views, "swords", CosmeticsOwnershipFilter.ALL, page = 0, perPage = 27).let {
            it.items shouldBe emptyList()
            it.pageCount shouldBe 1
        }
    }

    test("the ownership filter keeps owned and equipped cosmetics apart from locked ones") {
        val views = listOf(
            view("a", "hats", CosmeticState.LOCKED),
            view("b", "hats", CosmeticState.OWNED),
            view("c", "hats", CosmeticState.EQUIPPED),
        )
        CosmeticsMenuModel.page(views, "hats", CosmeticsOwnershipFilter.OWNED, 0, perPage = 27).items.map { it.id } shouldBe listOf("b", "c")
        CosmeticsMenuModel.page(views, "hats", CosmeticsOwnershipFilter.UNOWNED, 0, perPage = 27).items.map { it.id } shouldBe listOf("a")
    }

    test("a click equips what is owned, takes off what is worn, and only signals what is locked") {
        CosmeticsMenuModel.clickOf(CosmeticState.OWNED) shouldBe CosmeticClick.EQUIP
        CosmeticsMenuModel.clickOf(CosmeticState.EQUIPPED) shouldBe CosmeticClick.UNEQUIP
        CosmeticsMenuModel.clickOf(CosmeticState.LOCKED) shouldBe CosmeticClick.LOCKED
    }

    test("templates are filled tag by tag and unknown tags are left as written") {
        CosmeticsMenuModel.fill("<red>Unequip {category} {other}", mapOf("category" to "Hats")) shouldBe "<red>Unequip Hats {other}"
    }
})

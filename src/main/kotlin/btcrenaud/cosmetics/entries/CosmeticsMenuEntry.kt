package btcrenaud.cosmetics.entries

import btcrenaud.cosmetics.commands.openMenu
import btcrenaud.gui.OpenGuiActionEntry
import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.entries.Ref
import com.typewritermc.core.entries.emptyRef
import com.typewritermc.core.extension.annotations.Colored
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.MultiLine
import com.typewritermc.core.extension.annotations.Placeholder
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.engine.paper.entry.Criteria
import com.typewritermc.engine.paper.entry.Modifier
import com.typewritermc.engine.paper.entry.TriggerableEntry
import com.typewritermc.engine.paper.entry.entries.ActionEntry
import com.typewritermc.engine.paper.entry.entries.ActionTrigger
import com.typewritermc.engine.paper.entry.entries.ConstVar
import com.typewritermc.engine.paper.entry.entries.Var
import com.typewritermc.engine.paper.utils.Sound

/**
 * The cosmetics menu. Its look is an OmniGUI design (the `open_gui` entry named by [layoutMenu], edited in the OmniGUI
 * web editor: layouts, items, title, size, sounds); the items of that design whose `buttonType` is a Cosmetics button
 * are resolved here: sections, category tabs, cosmetics, pages, filter, unequip, close. Only the texts that change with
 * the player's state live in this entry. Triggering this action opens it; `/tw cosmetics` opens the first entry of this type.
 */
@Entry("cosmetics_menu", "Opens the cosmetics menu, drawn from an OmniGUI design", Colors.CYAN, "mdi:hanger")
@Tags("cosmetics", "action", "cosmetics_menu", "gui_menu")
class CosmeticsMenuEntry(
    override val id: String = "",
    override val name: String = "",
    override val criteria: List<Criteria> = emptyList(),
    override val modifiers: List<Modifier> = emptyList(),
    override val triggers: List<Ref<TriggerableEntry>> = emptyList(),

    @Help(
        "The open_gui entry that holds the look of this menu: its layouts, main layout, GUI type, size, title and sounds. " +
            "Place items with a Cosmetics buttonType where the buttons go: COSMETICS_SECTION_SKINS, COSMETICS_SECTION_ACCESSORIES, " +
            "COSMETICS_TAB_SLOT (one per category tab, repeat it with count), COSMETICS_ITEM_SLOT (one per cosmetic of a page, " +
            "repeat it with count), COSMETICS_PREVIOUS_PAGE, COSMETICS_NEXT_PAGE, COSMETICS_UNEQUIP_CATEGORY, COSMETICS_FILTER, " +
            "COSMETICS_CLOSE. Every other item is drawn as designed."
    )
    val layoutMenu: Ref<OpenGuiActionEntry> = emptyRef(),

    @Help("Title used when the design's own title is empty (MiniMessage).")
    @Placeholder @Colored
    val title: Var<String> = ConstVar("<dark_gray>Cosmetics"),

    @Help("Lore line added to the selected section button and to the selected category tab (MiniMessage). Empty: no line.")
    @Placeholder @Colored
    val selectedLine: Var<String> = ConstVar("<green>Selected"),
    @Help("Name of a category tab (MiniMessage). {category} is replaced by the category display name. The tab shows the category icon.")
    @Placeholder @Colored
    val categoryName: Var<String> = ConstVar("<yellow>{category}"),

    @Help("Name of a cosmetic (MiniMessage). {name} is replaced by the cosmetic display name. The slot shows the cosmetic menu icon.")
    @Placeholder @Colored
    val cosmeticName: Var<String> = ConstVar("<white>{name}"),
    @Help(
        "Lore of a cosmetic the player does not own (MiniMessage), after its rarity line. " +
            "{acquisition} is replaced by the definition's acquisition text; a line left empty by it is dropped.",
    )
    @Placeholder @Colored @MultiLine
    val lockedLore: List<Var<String>> = listOf(ConstVar("{acquisition}"), ConstVar("<red>Locked")),
    @Help("Lore of a cosmetic the player owns and does not wear (MiniMessage), after its rarity line.")
    @Placeholder @Colored @MultiLine
    val ownedLore: List<Var<String>> = listOf(ConstVar("<gray>Click to equip")),
    @Help("Lore of the cosmetic the player wears in this category (MiniMessage), after its rarity line.")
    @Placeholder @Colored @MultiLine
    val equippedLore: List<Var<String>> = listOf(ConstVar("<green>Equipped"), ConstVar("<gray>Click to unequip")),

    @Help("Name of the previous page button (MiniMessage); {page} and {pages} are replaced. Empty: the design item keeps its name. The button is hidden on the first page.")
    @Placeholder @Colored
    val previousPageName: Var<String> = ConstVar("<yellow>Previous page <gray>({page}/{pages})"),
    @Help("Name of the next page button (MiniMessage); {page} and {pages} are replaced. Empty: the design item keeps its name. The button is hidden on the last page.")
    @Placeholder @Colored
    val nextPageName: Var<String> = ConstVar("<yellow>Next page <gray>({page}/{pages})"),
    @Help("Name of the unequip button (MiniMessage); {category} is replaced by the selected category. Empty: the design item keeps its name.")
    @Placeholder @Colored
    val unequipCategoryName: Var<String> = ConstVar("<red>Unequip {category}"),
    @Help("Name of the filter button when every cosmetic is shown (MiniMessage).")
    @Placeholder @Colored
    val filterAllName: Var<String> = ConstVar("<aqua>Show: all"),
    @Help("Name of the filter button when only owned cosmetics are shown (MiniMessage).")
    @Placeholder @Colored
    val filterOwnedName: Var<String> = ConstVar("<aqua>Show: owned"),
    @Help("Name of the filter button when only cosmetics not owned are shown (MiniMessage).")
    @Placeholder @Colored
    val filterUnownedName: Var<String> = ConstVar("<aqua>Show: not owned"),

    @Help("Played on a section, tab, page or filter click. The open, close and generic click sounds are the design's.")
    val navigateSound: Sound = Sound.EMPTY,
    @Help("Played when a cosmetic is equipped.")
    val equipSound: Sound = Sound.EMPTY,
    @Help("Played when a cosmetic is taken off.")
    val unequipSound: Sound = Sound.EMPTY,
    @Help("Played on a click on a cosmetic the player does not own.")
    val lockedSound: Sound = Sound.EMPTY,
) : ActionEntry {
    override fun ActionTrigger.execute() {
        openMenu(player, menuOf = { this@CosmeticsMenuEntry })
    }
}
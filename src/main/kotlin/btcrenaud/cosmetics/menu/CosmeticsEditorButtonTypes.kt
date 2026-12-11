package btcrenaud.cosmetics.menu

import btcrenaud.gui.editor.api.ButtonTypeContribution
import btcrenaud.gui.editor.api.ButtonTypeInfo

/**
 * What Cosmetics tells the OmniGUI web editor about its buttons, so that an item of a cosmetics menu design offers them
 * in its `buttonType` list. Every [CosmeticsButton] is described (the `when` has no fallback branch). The id and the
 * prefix are written into saved designs and never change once released. Only loaded when [OmniGuiProbe] found OmniGUI.
 */
internal object CosmeticsEditorButtonTypes {
    const val EXTENSION_ID = "Cosmetics"

    // The design is an open_gui entry named by a cosmetics_menu: the editor may show either.
    private val MENU_ENTRY_TYPES = setOf("cosmetics_menu", "open_gui")

    fun contribution(): ButtonTypeContribution = ButtonTypeContribution(
        extensionId = EXTENSION_ID,
        displayName = "Cosmetics",
        prefix = CosmeticsButtonTags.DEFAULT_PREFIX,
        types = CosmeticsButton.entries.map(::describe),
        appliesTo = { context -> context.entryType in MENU_ENTRY_TYPES },
    )

    internal fun describe(button: CosmeticsButton): ButtonTypeInfo = when (button) {
        CosmeticsButton.COSMETICS_SECTION_SKINS ->
            ButtonTypeInfo(button.name, "Skins section", "Shows the categories without attach mode (item and armor skins).", category = ACTION)
        CosmeticsButton.COSMETICS_SECTION_ACCESSORIES ->
            ButtonTypeInfo(button.name, "Accessories section", "Shows the attached categories (BONE, ORBIT, FLOAT, FOLLOW).", category = ACTION)
        CosmeticsButton.COSMETICS_TAB_SLOT ->
            ButtonTypeInfo(button.name, "Category tab", "Dynamic slot filled with the next category of the section.", repeatable = true, indexed = true, category = DYNAMIC)
        CosmeticsButton.COSMETICS_ITEM_SLOT ->
            ButtonTypeInfo(button.name, "Cosmetic slot", "Dynamic slot filled with the next cosmetic of the selected category; their number is the page size.", repeatable = true, indexed = true, category = DYNAMIC)
        CosmeticsButton.COSMETICS_PREVIOUS_PAGE ->
            ButtonTypeInfo(button.name, "Previous page", "Goes back one page; hidden on the first page.", category = ACTION)
        CosmeticsButton.COSMETICS_NEXT_PAGE ->
            ButtonTypeInfo(button.name, "Next page", "Goes forward one page; hidden on the last page.", category = ACTION)
        CosmeticsButton.COSMETICS_UNEQUIP_CATEGORY ->
            ButtonTypeInfo(button.name, "Unequip category", "Takes off what is worn in the selected category.", category = ACTION)
        CosmeticsButton.COSMETICS_FILTER ->
            ButtonTypeInfo(button.name, "Ownership filter", "Cycles between all, owned and not owned cosmetics.", category = ACTION)
        CosmeticsButton.COSMETICS_CLOSE ->
            ButtonTypeInfo(button.name, "Close", "Closes the menu.", category = ACTION)
    }

    private const val ACTION = "action"
    private const val DYNAMIC = "dynamic"
}
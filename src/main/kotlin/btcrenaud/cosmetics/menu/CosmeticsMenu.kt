package btcrenaud.cosmetics.menu

import btcrenaud.cosmetics.contract.CosmeticState
import btcrenaud.cosmetics.contract.CosmeticView
import btcrenaud.cosmetics.contract.CosmeticsContract
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticsMenuEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.entries.rarityLine
import btcrenaud.cosmetics.service.EntityTasks
import btcrenaud.gui.InventorySize
import btcrenaud.gui.OpenGuiActionEntry
import btcrenaud.gui.api.DynamicMarkers
import btcrenaud.gui.api.EmptyLayout
import btcrenaud.gui.api.GenericButtonResolverLayout
import btcrenaud.gui.api.GuiSlot
import btcrenaud.gui.api.InteractionType
import btcrenaud.gui.api.LayoutParser
import btcrenaud.gui.api.MenuAudioConfig
import btcrenaud.gui.api.MenuDefinition
import btcrenaud.gui.api.MenuLayout
import btcrenaud.gui.api.MenuViewSupport
import btcrenaud.gui.api.Viewport
import btcrenaud.gui.services.MenuSessionService
import com.typewritermc.core.interaction.InteractionContext
import com.typewritermc.core.interaction.context
import com.typewritermc.engine.paper.entry.entries.Var
import com.typewritermc.engine.paper.extensions.placeholderapi.parsePlaceholders
import com.typewritermc.engine.paper.utils.Sound
import com.typewritermc.engine.paper.utils.playSound
import com.typewritermc.engine.paper.utils.sendMiniWithResolvers
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Opens a [CosmeticsMenuEntry] on its OmniGUI design. The design (an `open_gui` entry) draws everything; the items whose
 * `buttonType` is a [CosmeticsButton] are filled here at every paint from the player's state. The rules (sections, tabs,
 * pages, clicks) live in [CosmeticsMenuModel]. Only loaded when [OmniGuiProbe] found OmniGUI.
 */
object CosmeticsMenu {
    private val logger = LoggerFactory.getLogger("Cosmetics")
    private val miniMessage = MiniMessage.miniMessage()

    /** What was last said about each menu entry: an administrator is told once while the cause does not change. */
    private val announced = ConcurrentHashMap<String, String>()

    /** Opens [entry] for [player] on its first section and tab. Safe from any thread. */
    fun open(player: Player, entry: CosmeticsMenuEntry) {
        EntityTasks.runAtEntity(player) {
            val design = entry.layoutMenu.takeIf { it.id.isNotBlank() }?.get()
            if (design == null) {
                announceMissingDesign(entry)
                CosmeticsSettingsEntry.read().menuUnavailableMessage.takeIf { it.isNotBlank() }?.let { player.sendMiniWithResolvers(it) }
                return@runAtEntity
            }
            announced.remove(entry.id)
            CosmeticsMenuStates[player.uniqueId] = CosmeticsMenuState()
            register(player, entry, design)
        }
    }

    private fun announceMissingDesign(entry: CosmeticsMenuEntry) {
        val cause = if (entry.layoutMenu.id.isBlank()) "its Layout menu field is empty" else "its Layout menu '${entry.layoutMenu.id}' is not a published open_gui entry"
        if (announced.put(entry.id, cause) != cause) {
            logger.warn("[Cosmetics] cosmetics_menu '{}' does not open: {}. Pick an open_gui design in the web editor.", entry.id, cause)
        }
    }

    private fun register(player: Player, entry: CosmeticsMenuEntry, design: OpenGuiActionEntry) {
        val ctx = context()
        // Views (tabs) belong to OmniGUI's own opening; the cosmetics menu has none, so none are merged (as Dungeon does).
        val inherited = MenuViewSupport.inherit(design.baseMenuId, design.layoutPool, emptyList(), design.mainLayoutId, null)
        val layouts = if (design.baseMenuId.isBlank()) design.layoutPool.filterNotNull() else inherited.pool.values.toList()
        val (withTabs, tabMarkers) = DynamicMarkers.index(layouts, CosmeticsButton.COSMETICS_TAB_SLOT.name)
        val (pool, itemMarkers) = DynamicMarkers.index(withTabs, CosmeticsButton.COSMETICS_ITEM_SLOT.name)
        val byId = pool.associateBy { it.id }
        val size = design.size ?: InventorySize.SIZE_54
        val base: MenuLayout = inherited.mainLayoutId?.let { byId[it] }
            ?.let { LayoutParser.parse(player, ctx, design.guiType, size.slots, byId, it) } ?: EmptyLayout

        val title = design.title.get(player, ctx).ifBlank { entry.title.get(player, ctx) }.parsePlaceholders(player)
        MenuSessionService.register(
            player,
            MenuDefinition(
                id = "cosmetics:${entry.id}",
                type = design.guiType,
                title = component(title),
                rawTitle = title,
                size = size,
                layout = CosmeticsDesignLayout(base) { viewer -> Frame.of(viewer, entry, tabMarkers, itemMarkers) },
                audio = MenuAudioConfig(design.audio.onOpen, design.audio.onClose, design.audio.onScroll, design.audio.onClick),
            ),
            autoRefreshTicks = design.autoRefreshTicks,
        )
    }

    /** What one paint of the menu shows a player: computed once per paint, then read by every button of the design. */
    private class Frame(
        val player: Player,
        val entry: CosmeticsMenuEntry,
        val ctx: InteractionContext,
        val state: CosmeticsMenuState,
        val tabs: List<CosmeticCategoryEntry>,
        val selected: CosmeticCategoryEntry?,
        val page: CosmeticsPage,
    ) {
        companion object {
            fun of(player: Player, entry: CosmeticsMenuEntry, tabMarkers: Int, itemMarkers: Int): Frame {
                val categories = CosmeticsMenuCatalog.categories()
                val byKey = categories.associateBy { it.key }
                val tabsAll = categories.map { CategoryTab(it.key, CosmeticsMenuSection.of(it.attachMode), it.priority) }
                val asked = CosmeticsMenuStates[player.uniqueId]
                val section = CosmeticsMenuModel.section(tabsAll, asked.section)
                val tabs = CosmeticsMenuModel.tabs(tabsAll, section, tabMarkers)
                val tab = CosmeticsMenuModel.selectTab(tabs, asked.categoryKey)
                val filter = CosmeticsSortState.filter(player)
                val page = CosmeticsMenuModel.page(CosmeticsContract.views(player), tab?.key, filter, asked.page, itemMarkers)
                val state = CosmeticsMenuState(section, tab?.key, page.page)
                CosmeticsMenuStates[player.uniqueId] = state
                return Frame(player, entry, context(), state, tabs.mapNotNull { byKey[it.key] }, tab?.let { byKey[it.key] }, page)
            }
        }
    }

    /** The design, with its Cosmetics buttons resolved from a [Frame] computed at the start of each paint. */
    private class CosmeticsDesignLayout(private val inner: MenuLayout, private val frameOf: (Player) -> Frame) : MenuLayout {
        override val id: String? get() = inner.id
        override val virtualWidth: Int get() = inner.virtualWidth
        override val virtualHeight: Int get() = inner.virtualHeight
        override val innerLayout: MenuLayout get() = inner

        override fun getSlots(session: MenuSessionService.ActiveSession, viewport: Viewport): List<GuiSlot> {
            val frame = frameOf(session.player)
            return GenericButtonResolverLayout(inner, prefix = "", resolver = { tag, _, slot -> resolve(frame, tag, slot) })
                .getSlots(session, viewport)
        }
    }

    /** The slot a Cosmetics button becomes; null leaves a slot of another extension as designed. */
    private fun resolve(frame: Frame, tag: String, slot: GuiSlot): GuiSlot? {
        val button = CosmeticsButtonTags.typeOf(tag) ?: return null
        val entry = frame.entry
        val player = frame.player
        val ctx = frame.ctx
        val state = frame.state
        val page = frame.page
        val pages = arrayOf("page" to (page.page + 1).toString(), "pages" to page.pageCount.toString())
        return when (button) {
            CosmeticsButton.COSMETICS_SECTION_SKINS -> section(frame, slot, CosmeticsMenuSection.SKINS)
            CosmeticsButton.COSMETICS_SECTION_ACCESSORIES -> section(frame, slot, CosmeticsMenuSection.ACCESSORIES)
            CosmeticsButton.COSMETICS_TAB_SLOT -> {
                val category = CosmeticsButtonTags.markerIndex(tag)?.let(frame.tabs::getOrNull) ?: return slot.asEmptyMarker()
                val lore = listOfNotNull(entry.selectedLine.text(player, ctx).takeIf { category.key == frame.selected?.key && it.isNotBlank() })
                val icon = category.icon.build(player, ctx).clone().describe(entry.categoryName.text(player, ctx, "category" to category.label), lore)
                slot.clickable(icon) { navigate(it, entry, state.copy(categoryKey = category.key, page = 0)) }
            }
            CosmeticsButton.COSMETICS_ITEM_SLOT -> {
                val view = CosmeticsButtonTags.markerIndex(tag)?.let(page.items::getOrNull) ?: return slot.asEmptyMarker()
                val icon = cosmeticItem(player, entry, ctx, view) ?: return slot.asEmptyMarker()
                slot.clickable(icon) { clickCosmetic(it, entry, view) }
            }
            CosmeticsButton.COSMETICS_PREVIOUS_PAGE ->
                if (page.page <= 0) slot.asEmptyMarker()
                else slot.clickable(slot.item.renamed(entry.previousPageName.text(player, ctx, *pages))) { navigate(it, entry, state.copy(page = page.page - 1)) }
            CosmeticsButton.COSMETICS_NEXT_PAGE ->
                if (page.page >= page.pageCount - 1) slot.asEmptyMarker()
                else slot.clickable(slot.item.renamed(entry.nextPageName.text(player, ctx, *pages))) { navigate(it, entry, state.copy(page = page.page + 1)) }
            CosmeticsButton.COSMETICS_UNEQUIP_CATEGORY -> {
                val category = frame.selected ?: return slot.asEmptyMarker()
                slot.clickable(slot.item.renamed(entry.unequipCategoryName.text(player, ctx, "category" to category.label))) {
                    if (CosmeticsContract.unequipCategory(it, category.key)) it.play(entry.unequipSound)
                    MenuSessionService.refresh(it)
                }
            }
            CosmeticsButton.COSMETICS_FILTER -> {
                val name = when (CosmeticsSortState.filter(player)) {
                    CosmeticsOwnershipFilter.ALL -> entry.filterAllName
                    CosmeticsOwnershipFilter.OWNED -> entry.filterOwnedName
                    CosmeticsOwnershipFilter.UNOWNED -> entry.filterUnownedName
                }
                slot.clickable(slot.item.renamed(name.text(player, ctx))) {
                    CosmeticsSortState.toggle(it)
                    navigate(it, entry, state.copy(page = 0))
                }
            }
            CosmeticsButton.COSMETICS_CLOSE -> slot.clickable(slot.item) { it.closeInventory() }
        }
    }

    private fun section(frame: Frame, slot: GuiSlot, section: CosmeticsMenuSection): GuiSlot {
        val selected = frame.entry.selectedLine.text(frame.player, frame.ctx).takeIf { frame.state.section == section && it.isNotBlank() }
        val item = if (selected == null) slot.item else slot.item.clone().apply {
            editMeta { meta -> meta.lore(meta.lore().orEmpty() + component(selected)) }
        }
        return slot.clickable(item) { navigate(it, frame.entry, CosmeticsMenuState(section = section)) }
    }

    private fun cosmeticItem(player: Player, entry: CosmeticsMenuEntry, ctx: InteractionContext, view: CosmeticView): ItemStack? {
        // Null only when the entries were reloaded between the views and this lookup: the next paint shows it again.
        val definition = CosmeticsMenuCatalog.definition(view.id) ?: return null
        val stateLore = when (view.state) {
            CosmeticState.LOCKED -> entry.lockedLore
            CosmeticState.OWNED -> entry.ownedLore
            CosmeticState.EQUIPPED -> entry.equippedLore
        }
        val lore = listOf(CosmeticsSettingsEntry.read().rarityLine(view.rarity)) +
            stateLore.map { it.text(player, ctx, "acquisition" to view.acquisition, "name" to view.name, "category" to view.categoryLabel) }
        return definition.menuIcon.build(player, ctx).clone().describe(entry.cosmeticName.text(player, ctx, "name" to view.name), lore)
    }

    private fun clickCosmetic(player: Player, entry: CosmeticsMenuEntry, view: CosmeticView) {
        when (CosmeticsMenuModel.clickOf(view.state)) {
            CosmeticClick.EQUIP -> player.play(if (CosmeticsContract.equip(player, view.id, notify = false)) entry.equipSound else entry.lockedSound)
            CosmeticClick.UNEQUIP -> if (CosmeticsContract.unequip(player, view.id)) player.play(entry.unequipSound)
            CosmeticClick.LOCKED -> player.play(entry.lockedSound)
        }
        MenuSessionService.refresh(player)
    }

    private fun navigate(player: Player, entry: CosmeticsMenuEntry, state: CosmeticsMenuState) {
        CosmeticsMenuStates[player.uniqueId] = state
        player.play(entry.navigateSound)
        MenuSessionService.refresh(player)
    }

    /** The marker as designed, showing [item] and running [action] on any click; its own design actions are kept. */
    private fun GuiSlot.clickable(item: ItemStack, action: (Player) -> Unit): GuiSlot =
        copy(item = item, tag = null, itemProvider = null, onClick = { clicker, _: InteractionType -> action(clicker) })

    /** A marker with nothing to show: an empty cell that does nothing (the placeholder item of the design is not drawn). */
    private fun GuiSlot.asEmptyMarker(): GuiSlot = copy(
        item = ItemStack(Material.AIR),
        commands = emptyList(),
        triggers = emptyList(),
        modifiers = emptyList(),
        interactions = emptyMap(),
        input = null,
        tag = null,
        onClick = null,
        itemProvider = null,
    )

    /** The design item, renamed by [name] when it is not blank (an emptied field keeps the design's own name). */
    private fun ItemStack.renamed(name: String): ItemStack =
        if (name.isBlank()) this else clone().apply { editMeta { it.displayName(component(name)) } }

    private fun ItemStack.describe(name: String, lore: List<String>): ItemStack = apply {
        editMeta { meta ->
            meta.displayName(component(name))
            // A line a placeholder left empty (no acquisition text) is dropped rather than shown as a blank line.
            if (lore.isNotEmpty()) meta.lore(lore.filter { it.isNotBlank() }.map(::component))
        }
    }

    private fun component(text: String): Component = miniMessage.deserialize("<!italic>$text")

    private fun Var<String>.text(player: Player, ctx: InteractionContext, vararg values: Pair<String, String>): String =
        CosmeticsMenuModel.fill(get(player, ctx), values.toMap()).parsePlaceholders(player)

    private fun Player.play(sound: Sound) {
        if (sound != Sound.EMPTY) playSound(sound, context())
    }
}
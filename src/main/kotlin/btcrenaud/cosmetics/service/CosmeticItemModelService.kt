package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.CosmeticsPersistenceService
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.menu.CosmeticsMenuCatalog
import com.typewritermc.core.entries.Query
import com.typewritermc.engine.paper.utils.sendMiniWithResolvers
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed
import org.bukkit.NamespacedKey
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.bukkit.inventory.meta.ItemMeta
import org.bukkit.inventory.meta.components.EquippableComponent
import org.bukkit.persistence.PersistentDataType
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Applies item cosmetics to the real inventory ItemStacks.
 *
 * Item cosmetics deliberately do not use FakeEntity/ItemDisplay. The 1.21.4+ item_model
 * component is part of the ItemStack and therefore follows the item in a hand, an armor slot,
 * an inventory, or an item entity on the ground. The original appearance is kept in PDC so removing
 * a cosmetic restores the state that existed before the override.
 *
 * ## The mark and use-time control *
 * An item the player picked in the menu carries the cosmetic id as a PDC **mark**. The mark stays on the
 * item whatever happens to it (drop, death, pickup, trade): nothing strips it on transfer. What the
 * holder sees is decided at use, by [refresh]: the cosmetic is drawn only for a holder who owns it
 * (`CosmeticOwnership`), anyone else sees the original model. The mark comes off in two cases: an unequip of
 * the cosmetic by the player who wore it ([onActiveChanged]), and a refresh of a holder who owns the cosmetic
 * without wearing it (an item put away at the moment of the unequip, 4.18).
 *
 * All the functions that take a [Player] must run on that player's entity scheduler.
 */
object CosmeticItemModelService {

    private val logger = LoggerFactory.getLogger(CosmeticItemModelService::class.java)
    private val cosmeticIdKey = NamespacedKey("typewriter", "cosmetic_id")
    private val previousModelKey = NamespacedKey("typewriter", "cosmetic_previous_item_model")

    /**
     * The original worn appearance, to know what to put back.
     *
     * Distinct from [previousModelKey], and not for symmetry: a cosmetic may touch only one of
     * the two components — a sword has no worn appearance, a helmet has one. A single key for
     * both would make "I did not touch the equipment" indistinguishable from "it had none",
     * and removing the cosmetic would erase an appearance it had not set.
     */
    private val previousEquipmentKey = NamespacedKey("typewriter", "cosmetic_previous_equipment_asset")

    private val invalidModelIds = ConcurrentHashMap.newKeySet<String>()

    private class WantedKeys(val model: NamespacedKey?, val equipment: NamespacedKey?, val write: EquippableWrite)

    /** Schedules [refresh] on the player's entity scheduler: the way in for code that is not on it (an unlock, an event). */
    fun requestRefresh(player: Player) {
        EntityTasks.runAtEntity(player) {
            runCatching { refresh(player) }
                .onFailure { logger.warn("[Cosmetics] Item refresh failed for {}: {}", player.name, it.message, it) }
        }
    }

    /**
     * The item-model definitions among the active [cosmeticIds], each once, read from the entries as they are now.
     * There is deliberately no cache of definitions here: it was filled once and never emptied, so after a reload of the
     * Typewriter entries it kept serving the old objects. The engine already indexes entries by id.
     */
    internal fun activeItemModelDefinitions(
        cosmeticIds: Collection<String>,
        // The catalogue lookup, so a definition refused for its category is not drawn.
        findById: (String) -> CosmeticDefinitionEntry? = CosmeticsMenuCatalog::definition,
    ): List<CosmeticDefinitionEntry> = cosmeticIds
        .distinct()
        .mapNotNull { cosmeticId -> findById(cosmeticId)?.takeIf(CosmeticDefinitionEntry::isItemModelCosmetic) }
        .distinctBy { it.id }

    /**
     * Brings every marked item of [player] in line with what the player may see: the cosmetic when owned,
     * the original model otherwise. An item already showing the right thing is not written.
     */
    fun refresh(player: Player) {
        val markerKey = CosmeticsSettingsEntry.read().wardrobeWingsMarkerKey
        val inventory = player.inventory
        val facts = (0 until inventory.size).mapNotNull { index ->
            val item = inventory.getItem(index)?.takeIf { it.type != Material.AIR && it.hasItemMeta() } ?: return@mapNotNull null
            val meta = item.itemMeta ?: return@mapNotNull null
            val mark = meta.persistentDataContainer.get(cosmeticIdKey, PersistentDataType.STRING)
            ItemFacts(index, mark, carriesWings = mark != null && meta.isWardrobeWings(markerKey))
        }

        val definitions = HashMap<String, CosmeticDefinitionEntry?>()
        fun definition(id: String) = definitions.getOrPut(id) { definitionOf(id) }
        // While no cosmetic definition is accepted (join before the entries, a reload under way) nothing is known to be orphaned: no mark is stripped.
        val catalogLoaded = Query(CosmeticDefinitionEntry::class).find().any { CosmeticsMenuCatalog.definition(it.id) != null }
        val ownership = HashMap<String, Boolean>()
        fun owns(id: String) = definition(id)?.let { definition -> ownership.getOrPut(id) { CosmeticOwnership.owns(player, definition) } } == true
        // Same guard for 4.18: an unread active map (data not loaded yet) would make every owned mark look dormant.
        val settled = catalogLoaded && CosmeticsPersistenceService.isCosmeticsDataLoaded
        val active = CosmeticsPersistenceService.getActiveCosmetics(player).values.toSet()
        val plan = refreshPlan(facts, active, owns = { settled && owns(it) }) { !catalogLoaded || definition(it) != null }

        plan.strip.forEach { marked -> rewriteSlot(inventory, marked.slot) { meta, type -> strip(meta, type); true } }
        for (marked in plan.apply) {
            val definition = definition(marked.cosmeticId) ?: continue
            val owned = owns(marked.cosmeticId)
            rewriteSlot(inventory, marked.slot) { meta, type -> applyOwnership(meta, type, definition, owned) }
        }

        // An active cosmetic with no marked item (no compatible item was carried when it was equipped) takes the first compatible one, never all.
        // The player is not told here: this runs every period, and a wings piece that blocks it was already reported at the equip.
        val markedIds = facts.mapNotNullTo(HashSet()) { it.cosmeticMark }
        for (cosmeticId in activeWithoutMarkedItem(active, markedIds)) {
            val definition = definition(cosmeticId) ?: continue
            if (!owns(cosmeticId)) continue
            planEquipFor(player, definition, chosenSlot = null, markerKey).slot?.let { stampSlot(player, it, definition) }
        }
    }

    /** Applies [change] to the meta of the item in [slot] and writes it back only when [change] says it changed something. */
    private fun rewriteSlot(inventory: PlayerInventory, slot: Int, change: (ItemMeta, Material) -> Boolean) {
        val item = inventory.getItem(slot) ?: return
        val meta = item.itemMeta ?: return
        if (!change(meta, item.type)) return
        item.itemMeta = meta
        inventory.setItem(slot, item)
    }

    /**
     * Marks and dresses the item the player chose for [cosmeticId], and only that one. Returns its slot, or null
     * when the cosmetic is not an item cosmetic, is not owned, or no item of the inventory fits.
     *
     * [chosenSlot] is the slot picked in the menu. Without one (or when that item does not fit), the first fitting
     * item is taken: never several.
     */
    fun equipOnItem(player: Player, cosmeticId: String, chosenSlot: Int? = null): Int? {
        val definition = definitionOf(cosmeticId) ?: return null
        if (!CosmeticOwnership.owns(player, definition)) return null

        val settings = CosmeticsSettingsEntry.read()
        val plan = planEquipFor(player, definition, chosenSlot, settings.wardrobeWingsMarkerKey)
        wingsNotice(plan, settings)?.let { player.sendMiniWithResolvers(it, unparsed("cosmetic", definition.label)) }

        val slot = plan.slot ?: return null
        stampSlot(player, slot, definition)
        return slot
    }

    private fun planEquipFor(player: Player, definition: CosmeticDefinitionEntry, chosenSlot: Int?, markerKey: String): EquipPlan {
        val inventory = player.inventory
        val fitting = (0 until inventory.size).mapNotNull { index ->
            val item = inventory.getItem(index) ?: return@mapNotNull null
            if (item.type == Material.AIR || !fits(player, item, definition)) return@mapNotNull null
            FittingSlot(index, wardrobeWings = item.hasItemMeta() && item.itemMeta?.isWardrobeWings(markerKey) == true)
        }
        // An elytra cosmetic never touches the chest piece, but it is hidden while that piece is a wings piece.
        val hiddenByWornWings = equippableWriteOf(definition) == EquippableWrite.CREATE_WHEN_ABSENT &&
            inventory.chestplate?.let { it.hasItemMeta() && it.itemMeta?.isWardrobeWings(markerKey) == true } == true
        return planEquip(fitting, chosenSlot, hiddenByWornWings)
    }

    private fun stampSlot(player: Player, slot: Int, definition: CosmeticDefinitionEntry) {
        val item = player.inventory.getItem(slot) ?: return
        val meta = item.itemMeta ?: return
        if (stamp(meta, item.type, definition)) {
            item.itemMeta = meta
            player.inventory.setItem(slot, item)
        }
    }

    /**
     * Follows a change of what the player has active (read by the display service, because the menu only writes
     * the cache): a removed cosmetic is taken off the player's items, a newly equipped one is put on an item.
     */
    internal fun onActiveChanged(player: Player, change: ActiveChange) {
        change.removed.forEach { retire(player, it) }
        // The menu may already have chosen the item and stamped it; a second item must not be marked.
        change.equipped.filterNot { carriesMark(player, it) }.forEach { equipOnItem(player, it) }
    }

    /** Takes [cosmeticId] off the items of [player] that carry it: original model and equipment back, mark removed. */
    private fun retire(player: Player, cosmeticId: String) {
        val markerKey = CosmeticsSettingsEntry.read().wardrobeWingsMarkerKey
        val inventory = player.inventory
        for (index in 0 until inventory.size) {
            val item = inventory.getItem(index) ?: continue
            if (!item.hasItemMeta()) continue
            val meta = item.itemMeta ?: continue
            if (meta.persistentDataContainer.get(cosmeticIdKey, PersistentDataType.STRING) != cosmeticId) continue
            // The wardrobe owns the component of its wings piece: restoring our original over it would destroy the wings.
            if (meta.isWardrobeWings(markerKey)) continue

            strip(meta, item.type)
            item.itemMeta = meta
            inventory.setItem(index, item)
        }
    }

    private fun carriesMark(player: Player, cosmeticId: String): Boolean {
        val inventory = player.inventory
        return (0 until inventory.size).any { index ->
            val item = inventory.getItem(index) ?: return@any false
            item.hasItemMeta() &&
                item.itemMeta?.persistentDataContainer?.get(cosmeticIdKey, PersistentDataType.STRING) == cosmeticId
        }
    }

    private fun definitionOf(cosmeticId: String): CosmeticDefinitionEntry? =
        activeItemModelDefinitions(listOf(cosmeticId)).firstOrNull()

    // The CraftEngine ids are read FIRST, for a fundamental reason: a CraftEngine item
    // is identified only by its id. Its material is only a carrier, its components are
    // only display. Matching it against an engine `Item` - which describes an item to BUILD -
    // compares something other than what identifies it, and fails **silently**: the cosmetic
    // stops applying with no error saying so.
    //
    // `applicableItems` is still read afterwards, unchanged: a definition that does not use the
    // ids behaves exactly as before.
    private fun fits(player: Player, item: ItemStack, definition: CosmeticDefinitionEntry): Boolean =
        definition.applicableCraftEngineIds.any { id -> CraftEngineItemBridge.matches(item, id) } ||
            definition.applicableItems.any { configured ->
                runCatching { configured.isSameAs(player, item) }.getOrDefault(false)
            }

    /** The keys the cosmetic writes, or null when it writes nothing or one of them is unreadable (reported once). */
    private fun wantedKeys(definition: CosmeticDefinitionEntry): WantedKeys? {
        // An empty key is legitimate since the worn appearance exists: a cosmetic may change
        // only what is seen on the body. Only a key that is SET but unreadable is an
        // authoring error, and it gets reported.
        val model = definition.itemModel.takeIf { it.isNotBlank() }?.let { raw ->
            NamespacedKey.fromString(raw) ?: run {
                if (invalidModelIds.add(definition.id)) {
                    logger.warn("[Cosmetics] Invalid itemModel '{}' for cosmetic '{}'", raw, definition.id)
                }
                return null
            }
        }
        val equipment = definition.equipmentAssetId.takeIf { it.isNotBlank() }?.let { raw ->
            NamespacedKey.fromString(raw) ?: run {
                if (invalidModelIds.add(definition.id + "#equipment")) {
                    logger.warn("[Cosmetics] Invalid equipmentAssetId '{}' for cosmetic '{}'", raw, definition.id)
                }
                return null
            }
        }
        if (model == null && equipment == null) return null
        return WantedKeys(model, equipment, equippableWriteOf(definition))
    }

    private fun equippableWriteOf(definition: CosmeticDefinitionEntry): EquippableWrite =
        equippableWriteOf(definition.categoryEntry())

    /** Draws the cosmetic of a marked item when [owned], the original otherwise. True when [meta] changed. */
    private fun applyOwnership(meta: ItemMeta, type: Material, definition: CosmeticDefinitionEntry, owned: Boolean): Boolean {
        val keys = wantedKeys(definition) ?: return false
        val appearance = meta.appearance()
        val rendered = appearance.shows(keys.model?.toString(), keys.equipment?.toString(), writeOn(keys, type))

        return when (itemActionFor(owned, rendered)) {
            ItemAction.KEEP -> false
            ItemAction.RENDER -> true.also { dress(meta, type, definition, keys) }
            ItemAction.SHOW_ORIGINAL -> true.also { meta.write(appearance.restored(meta.original()), type) }
        }
    }

    /** Puts [definition] on the item the player chose. True when [meta] changed. */
    private fun stamp(meta: ItemMeta, type: Material, definition: CosmeticDefinitionEntry): Boolean {
        val keys = wantedKeys(definition) ?: return false
        val currentId = meta.persistentDataContainer.get(cosmeticIdKey, PersistentDataType.STRING)
        val shown = meta.appearance().shows(keys.model?.toString(), keys.equipment?.toString(), writeOn(keys, type))
        if (currentId == definition.id && shown) return false

        // A different cosmetic may already be on this item: its original comes back before the new one captures it.
        if (currentId != null && currentId != definition.id) strip(meta, type)
        dress(meta, type, definition, keys)
        return true
    }

    private fun dress(meta: ItemMeta, type: Material, definition: CosmeticDefinitionEntry, keys: WantedKeys) {
        val (dressed, original) = meta.appearance().dressed(keys.model?.toString(), keys.equipment?.toString(), writeOn(keys, type))
        meta.write(dressed, type)
        meta.keep(original)
        meta.persistentDataContainer.set(cosmeticIdKey, PersistentDataType.STRING, definition.id)
    }

    /** The original appearance back and every trace of the cosmetic gone, mark included. */
    private fun strip(meta: ItemMeta, type: Material) {
        meta.write(meta.appearance().restored(meta.original()), type)
        meta.persistentDataContainer.remove(cosmeticIdKey)
        meta.persistentDataContainer.remove(previousModelKey)
        meta.persistentDataContainer.remove(previousEquipmentKey)
    }

    /** The wardrobe marker is read by its key whatever the type of its value, so the contract stays the key alone. */
    private fun ItemMeta.isWardrobeWings(markerKey: String): Boolean =
        isWardrobeWings(persistentDataContainer.keys.mapTo(HashSet()) { it.toString() }, markerKey)

    // getEquippable() is @NotNull and answers a default component for an item without one: hasEquippable() is the real test.
    private fun ItemMeta.appearance(): Appearance = Appearance(
        itemModel = getItemModel()?.toString(),
        hasEquippable = hasEquippable(),
        equipmentModel = if (hasEquippable()) equippable.model?.toString() else null,
    )

    private fun ItemMeta.original(): OriginalAppearance = OriginalAppearance(
        itemModel = persistentDataContainer.get(previousModelKey, PersistentDataType.STRING),
        equipmentModel = persistentDataContainer.get(previousEquipmentKey, PersistentDataType.STRING),
    )

    private fun ItemMeta.keep(original: OriginalAppearance) {
        original.itemModel?.let { persistentDataContainer.set(previousModelKey, PersistentDataType.STRING, it) }
            ?: persistentDataContainer.remove(previousModelKey)
        original.equipmentModel?.let { persistentDataContainer.set(previousEquipmentKey, PersistentDataType.STRING, it) }
            ?: persistentDataContainer.remove(previousEquipmentKey)
    }

    private fun ItemMeta.write(appearance: Appearance, type: Material) {
        setItemModel(appearance.itemModel?.let(NamespacedKey::fromString))
        if (!appearance.hasEquippable) {
            // Only reached when a removal restores an item that had no component: the one a cosmetic created goes away.
            if (hasEquippable()) setEquippable(null)
            return
        }
        // Only an elytra cosmetic asks for a component the item lacks; the others always find theirs.
        val component = if (hasEquippable()) equippable else newComponent(type)
        component.model = appearance.equipmentModel?.let(NamespacedKey::fromString)
        setEquippable(component)
    }

    /** The slot [this] material goes in, or null for one that is not worn (Material.getEquipmentSlot answers HAND then). */
    private fun Material.wornSlot(): EquipmentSlot? = runCatching { equipmentSlot }.getOrNull()

    /** The write allowed on an item of [type]: the category rule, or creation for an armour piece (see [equippableWriteFor]). */
    private fun writeOn(keys: WantedKeys, type: Material): EquippableWrite = equippableWriteFor(keys.write, type.wornSlot())

    /**
     * The component for an item that carries none of its own. An elytra (or any other item a category forces the creation on) gets
     * the elytra rule as the game declares it: CHEST, elytra sound, no damage on hurt. A vanilla armour piece gets the slot its
     * material goes in; its other fields keep the defaults. [restored] takes the component away again, so a removal leaves nothing.
     */
    private fun ItemMeta.newComponent(type: Material): EquippableComponent = equippable.apply {
        val armour = type != Material.ELYTRA && type.wornSlot() in ARMOUR_SLOTS
        setSlot(createdComponentSlot(type.wornSlot()))
        if (!armour) {
            setEquipSound(Sound.ITEM_ARMOR_EQUIP_ELYTRA)
            setDamageOnHurt(false)
        }
    }
}

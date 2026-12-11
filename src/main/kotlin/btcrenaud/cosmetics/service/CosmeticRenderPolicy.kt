package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry

/** What a refresh does to one item that carries a cosmetic mark. The mark itself is never removed by it. */
internal enum class ItemAction { KEEP, RENDER, SHOW_ORIGINAL }

/**
 * Use-time control (Q-C1): the cosmetic is drawn only for a holder who owns it, whoever marked the item.
 * [rendered] says whether the cosmetic's appearance is on the item right now.
 */
internal fun itemActionFor(owned: Boolean, rendered: Boolean): ItemAction = when {
    owned && !rendered -> ItemAction.RENDER
    !owned && rendered -> ItemAction.SHOW_ORIGINAL
    else -> ItemAction.KEEP
}

/** The active cosmetics that may be drawn: the ones [owns] still says yes to. A revoked cosmetic drops out. */
internal fun renderableActive(active: Map<String, String>, owns: (String) -> Boolean): Map<String, String> =
    active.filterValues(owns)

/** The slot that receives the cosmetic: the one the player chose when it fits, else the first fitting one. Never several. */
internal fun pickTargetSlot(fittingSlots: List<Int>, chosenSlot: Int?): Int? =
    chosenSlot?.takeIf { it in fittingSlots } ?: fittingSlots.firstOrNull()

/**
 * Whether an item is a wardrobe-wings chest piece: its PDC keys ([presentKeys], as `namespace:name`) include
 * [markerKey]. The wardrobe owns the `equippable` component of such a piece, so no cosmetic may ever write to it.
 * A blank [markerKey] protects nothing.
 */
internal fun isWardrobeWings(presentKeys: Set<String>, markerKey: String): Boolean =
    markerKey.isNotBlank() && markerKey.trim() in presentKeys

/** What the refresh reads of one inventory item: its slot, the cosmetic mark it carries (if any) and whether it is a wings piece. */
internal data class ItemFacts(val slot: Int, val cosmeticMark: String?, val carriesWings: Boolean)

/** An item that carries the mark of [cosmeticId]. */
internal data class MarkedItem(val slot: Int, val cosmeticId: String)

/**
 * The items a refresh may write to: those that carry a cosmetic mark and are not wardrobe wings. An unmarked item is
 * never dressed by a refresh, whatever the player wears: the cosmetic follows the marked item, not the outfit (Q-C5).
 */
internal fun refreshTargets(items: List<ItemFacts>): List<MarkedItem> =
    items.mapNotNull { item -> item.cosmeticMark?.takeUnless { item.carriesWings }?.let { MarkedItem(item.slot, it) } }

/** What a refresh does to the marked items: [apply] the ones kept, [strip] the ones that lose their mark. */
internal data class RefreshPlan(val apply: List<MarkedItem>, val strip: List<MarkedItem>)

/**
 * Splits the [refreshTargets] into the marks to keep and the marks to strip. Two marks are stripped:
 * - one without a usable definition ([isUsable] says no: deleted, renamed, no longer an item-model cosmetic), which
 *   would keep its cosmetic model for good;
 * - one whose cosmetic the holder [owns] but no longer has [active] (the item put away at the moment of
 *   the removal is undressed on its return). A holder who does not own it keeps the mark (Q-C1), and the cosmetic
 *   the holder wears is never stripped.
 * The caller passes `owns = { false }` while what the holder owns or wears is not settled yet, so nothing is stripped then.
 */
internal fun refreshPlan(
    items: List<ItemFacts>,
    active: Set<String> = emptySet(),
    owns: (String) -> Boolean = { false },
    isUsable: (String) -> Boolean,
): RefreshPlan {
    fun isDormant(cosmeticId: String) = cosmeticId !in active && owns(cosmeticId)

    val (apply, strip) = refreshTargets(items).partition { isUsable(it.cosmeticId) && !isDormant(it.cosmeticId) }
    return RefreshPlan(apply, strip)
}

/** The [active] cosmetics, each once, that none of the inventory's [markedIds] carries: they get an item at the next refresh. */
internal fun activeWithoutMarkedItem(active: Collection<String>, markedIds: Set<String>): List<String> =
    active.distinct().filterNot { it in markedIds }

/** An item that fits the cosmetic being equipped, and whether it is a wardrobe-wings piece. */
internal data class FittingSlot(val slot: Int, val wardrobeWings: Boolean)

/**
 * Where an equip lands. [slot] null = nothing is written. [maskedByWings] = the player's cosmetic cannot be seen
 * because of wardrobe wings (the wings piece was the only or the chosen target, or an elytra cosmetic sits under worn wings).
 */
internal data class EquipPlan(val slot: Int?, val maskedByWings: Boolean)

/**
 * Picks the one item to dress among the [fitting] ones, never a wings piece. When the player [chosenSlot] a wings
 * piece the equip is dropped rather than moved to another piece the player did not pick. [hiddenByWornWings] is
 * true for an elytra cosmetic while the worn chest piece is a wings piece: the elytra is dressed all the same.
 */
internal fun planEquip(fitting: List<FittingSlot>, chosenSlot: Int?, hiddenByWornWings: Boolean): EquipPlan {
    val chosenIsWings = fitting.any { it.wardrobeWings && it.slot == chosenSlot }
    val slot = if (chosenIsWings) null else pickTargetSlot(fitting.filterNot { it.wardrobeWings }.map { it.slot }, chosenSlot)
    val refusedByWings = slot == null && fitting.any { it.wardrobeWings }
    return EquipPlan(slot, maskedByWings = refusedByWings || (slot != null && hiddenByWornWings))
}

/** The MiniMessage text that warns the player their cosmetic is hidden by wings, or null when [plan] is not masked or the field is blank. */
internal fun wingsNotice(plan: EquipPlan, settings: CosmeticsSettingsEntry): String? =
    settings.wingsMaskedMessage.takeIf { plan.maskedByWings && it.isNotBlank() }

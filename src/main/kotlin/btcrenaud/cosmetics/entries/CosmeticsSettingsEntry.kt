package btcrenaud.cosmetics.entries

import com.typewritermc.core.books.pages.Colors
import com.typewritermc.core.entries.Query
import com.typewritermc.core.extension.annotations.Colored
import com.typewritermc.core.extension.annotations.Default
import com.typewritermc.core.extension.annotations.Entry
import com.typewritermc.core.extension.annotations.Help
import com.typewritermc.core.extension.annotations.Max
import com.typewritermc.core.extension.annotations.Min
import com.typewritermc.core.extension.annotations.MultiLine
import com.typewritermc.core.extension.annotations.Placeholder
import com.typewritermc.core.extension.annotations.Tags
import com.typewritermc.engine.paper.entry.ManifestEntry

/**
 * The server-wide settings of cosmetics: rarity labels, player messages, refresh periods and persistence tuning.
 * Only one should exist; without it the defaults below apply.
 */
@Tags("cosmetics_settings")
@Entry(
    "cosmetics_settings",
    "Cosmetics settings: rarity labels, messages, refresh periods and persistence",
    Colors.ORANGE,
    "mdi:cog",
)
class CosmeticsSettingsEntry(
    override val id: String = "",
    override val name: String = "",

    // --- Rarities ---

    @Help("Label and color of the Common rarity.")
    @Default(DEFAULT_RARITY_COMMON_JSON)
    val rarityCommon: CosmeticRarityStyle = DEFAULT_RARITY_COMMON,
    @Help("Label and color of the Uncommon rarity.")
    @Default(DEFAULT_RARITY_UNCOMMON_JSON)
    val rarityUncommon: CosmeticRarityStyle = DEFAULT_RARITY_UNCOMMON,
    @Help("Label and color of the Rare rarity.")
    @Default(DEFAULT_RARITY_RARE_JSON)
    val rarityRare: CosmeticRarityStyle = DEFAULT_RARITY_RARE,
    @Help("Label and color of the Epic rarity.")
    @Default(DEFAULT_RARITY_EPIC_JSON)
    val rarityEpic: CosmeticRarityStyle = DEFAULT_RARITY_EPIC,
    @Help("Label and color of the Legendary rarity.")
    @Default(DEFAULT_RARITY_LEGENDARY_JSON)
    val rarityLegendary: CosmeticRarityStyle = DEFAULT_RARITY_LEGENDARY,
    @Help("Label and color of the Mythic rarity.")
    @Default(DEFAULT_RARITY_MYTHIC_JSON)
    val rarityMythic: CosmeticRarityStyle = DEFAULT_RARITY_MYTHIC,
    @Help(
        "Rarity line of a cosmetic, shown on its own lore line (MiniMessage). " +
            "Replaced tags: {label} (the rarity label) and {color} (its color).",
    )
    @Colored
    @Default("\"" + DEFAULT_RARITY_LINE_FORMAT + "\"")
    val rarityLineFormat: String = DEFAULT_RARITY_LINE_FORMAT,

    // --- Ownership and commands ---

    @Help("Sent to a player who tries to wear a cosmetic they do not own (MiniMessage). Replaced tag: <cosmetic> (the cosmetic name). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_EQUIP_REFUSED_MESSAGE + "\"")
    val equipRefusedMessage: String = DEFAULT_EQUIP_REFUSED_MESSAGE,

    @Help("Sent to whoever runs an admin subcommand without the cosmetics.admin permission (MiniMessage). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_COMMAND_DENIED_MESSAGE + "\"")
    val commandDeniedMessage: String = DEFAULT_COMMAND_DENIED_MESSAGE,

    @Help("Sent to the admin when the target player of a subcommand cannot be found (MiniMessage). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_COMMAND_PLAYER_NOT_FOUND_MESSAGE + "\"")
    val commandPlayerNotFoundMessage: String = DEFAULT_COMMAND_PLAYER_NOT_FOUND_MESSAGE,

    @Help("Sent to the admin after \"giveall\" (MiniMessage). Replaced tags: <count> (cosmetics unlocked, already owned ones excluded), <player> (the target). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_GIVE_ALL_MESSAGE + "\"")
    val giveAllMessage: String = DEFAULT_GIVE_ALL_MESSAGE,

    @Help("Sent to the admin after \"removeall\" (MiniMessage). Replaced tags: <count> (unlocks removed), <player> (the target). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_REMOVE_ALL_MESSAGE + "\"")
    val removeAllMessage: String = DEFAULT_REMOVE_ALL_MESSAGE,

    @Help("Sent to the admin when the id given to \"give\" matches no cosmetic (MiniMessage). Replaced tag: <cosmetic> (the id typed). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_COSMETIC_NOT_FOUND_MESSAGE + "\"")
    val cosmeticNotFoundMessage: String = DEFAULT_COSMETIC_NOT_FOUND_MESSAGE,

    @Help("Sent to the admin after \"give\" (MiniMessage). Replaced tags: <cosmetic> (the cosmetic name), <player> (the target). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_GIVE_MESSAGE + "\"")
    val giveMessage: String = DEFAULT_GIVE_MESSAGE,

    @Help("Sent to the player who receives a cosmetic through \"give\" (MiniMessage). Replaced tag: <cosmetic> (the cosmetic name). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_GIVE_RECEIVED_MESSAGE + "\"")
    val giveReceivedMessage: String = DEFAULT_GIVE_RECEIVED_MESSAGE,

    @Help("Sent to the admin after \"take\" (MiniMessage). Replaced tags: <cosmetic> (the cosmetic name, or the id typed when no cosmetic has it), <player> (the target). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_REMOVE_MESSAGE + "\"")
    val removeMessage: String = DEFAULT_REMOVE_MESSAGE,

    @Help("Sent to the admin after \"reset\" (MiniMessage). Replaced tag: <player> (the target). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_RESET_MESSAGE + "\"")
    val resetMessage: String = DEFAULT_RESET_MESSAGE,

    @Help("Sent to the admin after a successful \"equip\" (MiniMessage). Replaced tags: <cosmetic> (the cosmetic name), <player> (the target). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_EQUIP_MESSAGE + "\"")
    val equipMessage: String = DEFAULT_EQUIP_MESSAGE,

    @Help("Sent to the admin when \"equip <id> <player>\" fails because the target does not own the cosmetic (MiniMessage); a player refused on himself reads equipRefusedMessage. Replaced tags: <cosmetic>, <player>. Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_EQUIP_FAILED_MESSAGE + "\"")
    val equipFailedMessage: String = DEFAULT_EQUIP_FAILED_MESSAGE,

    @Help("Sent to the admin after a successful \"unequip\" (MiniMessage). Replaced tags: <cosmetic>, <player>. Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_UNEQUIP_MESSAGE + "\"")
    val unequipMessage: String = DEFAULT_UNEQUIP_MESSAGE,

    @Help("Sent to the admin when \"unequip\" removes nothing because the cosmetic is not worn (MiniMessage). Replaced tags: <cosmetic>, <player>. Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_UNEQUIP_FAILED_MESSAGE + "\"")
    val unequipFailedMessage: String = DEFAULT_UNEQUIP_FAILED_MESSAGE,

    // --- Rendering and refresh ---
    @Help(
        "Period, in ticks, of the entity cosmetics tracking (position and rotation around the player). 1 = every tick, the smoothest; " +
            "a higher value costs less but stutters. Applied at the player's next join or on reload.",
    )
    @Min(1)
    @Max(40)
    @Default("1")
    val entityTrackingPeriodTicks: Int = DEFAULT_ENTITY_TRACKING_PERIOD_TICKS,
    @Help(
        "Period, in ticks, of the periodic refresh of cosmetic items (20 ticks = 1 second). Safety net: an item changed by another plugin " +
            "without an event gets its cosmetic back within this period. Applied at the player's next join or on reload.",
    )
    @Min(1)
    @Max(12000)
    @Default("200")
    val itemRefreshPeriodTicks: Int = DEFAULT_ITEM_REFRESH_PERIOD_TICKS,
    @Help(
        "Maximum number of attached entities (models) drawn for one player. Beyond it, categories are served by ascending " +
            "priority (smallest first) and those that no longer fit are not drawn, without any message. Applied from the next tick.",
    )
    @Min(1)
    @Max(32)
    @Default("8")
    val maxAttachedEntitiesPerPlayer: Int = DEFAULT_MAX_ATTACHED_ENTITIES_PER_PLAYER,
    @Help(
        "Distance, in blocks, beyond which a player no longer sees another player's attached cosmetics: the entities are neither sent nor kept. " +
            "The wearer always sees their own. Applied at the next viewer sync.",
    )
    @Min(16)
    @Max(128)
    @Default("48")
    val attachedViewRadius: Int = DEFAULT_ATTACHED_VIEW_RADIUS,
    @Help(
        "Hides every attached cosmetic (all modes) while the player flies: elytra gliding or creative flight. A jump or a fall does not hide them. " +
            "They come back on landing, after the return delay. Disabled: they stay drawn in flight. Applied from the next tick.",
    )
    @Default("true")
    val hideAttachedInFlight: Boolean = DEFAULT_HIDE_ATTACHED_IN_FLIGHT,
    @Help(
        "Delay, in ticks, between landing and the return of the attached cosmetics hidden in flight (20 ticks = 1 second). " +
            "The default of 10 keeps them from blinking on a bounce or a take-off right after touching the ground. 0 = immediate return. " +
            "No effect when hiding in flight is disabled.",
    )
    @Min(0)
    @Max(200)
    @Default("10")
    val flightReturnDelayTicks: Int = DEFAULT_FLIGHT_RETURN_DELAY_TICKS,

    // --- Cost of attached cosmetics ---
    @Help(
        "ORBIT: the model position is only sent every N ticks (1 to 20); the display glides over N ticks between two sends, so the motion stays " +
            "smooth but follows a running player N ticks late. 1 = every tick. Applied when the cosmetic spawns.",
    )
    @Min(1)
    @Max(20)
    @Default("4")
    val orbitSendEveryTicks: Int = DEFAULT_ORBIT_SEND_EVERY_TICKS,
    @Help(
        "FLOAT: the model position is only sent every N ticks (1 to 20); the display glides over N ticks between two sends. " +
            "1 = every tick. Applied when the cosmetic spawns.",
    )
    @Min(1)
    @Max(20)
    @Default("3")
    val floatSendEveryTicks: Int = DEFAULT_FLOAT_SEND_EVERY_TICKS,
    @Help(
        "FOLLOW (companion): the companion position is only sent every N ticks (1 to 20) while it walks; the display glides over N ticks between " +
            "two sends. Above 2, a BetterModel companion may alternate between its walk and idle animations. 1 = every tick. Applied when the cosmetic spawns.",
    )
    @Min(1)
    @Max(20)
    @Default("2")
    val followSendEveryTicks: Int = DEFAULT_FOLLOW_SEND_EVERY_TICKS,
    @Help(
        "FOLLOW: minimum move, in thousandths of a block (0 to 500), below which a companion step is not sent. Measured from the last position sent: " +
            "small steps add up and leave as soon as they count. 0 = every step is sent. Applied when the cosmetic spawns.",
    )
    @Min(0)
    @Max(500)
    @Default("10")
    val followMinMoveMilliblocks: Int = DEFAULT_FOLLOW_MIN_MOVE_MILLIBLOCKS,
    @Help(
        "FOLLOW: minimum turn, in degrees (0 to 45), below which a change of direction of the companion is not sent (measured from the last " +
            "position sent). 0 = every turn is sent. Applied when the cosmetic spawns.",
    )
    @Min(0)
    @Max(45)
    @Default("1")
    val followMinTurnDegrees: Int = DEFAULT_FOLLOW_MIN_TURN_DEGREES,
    @Help(
        "Every moving mode: distance, in blocks (2 to 64), beyond which the model is placed at once at its new position instead of gliding there " +
            "(teleport, world change, end of flight). Applied when the cosmetic spawns.",
    )
    @Min(2)
    @Max(64)
    @Default("8")
    val attachJumpDistance: Int = DEFAULT_ATTACH_JUMP_DISTANCE,
    @Help(
        "Safety net, in ticks (20 ticks = 1 second), of the sync between players: attached cosmetics and their passengers are refreshed for each " +
            "viewer on every change (join, quit, cosmetic equipped or removed, world change, crossing the view radius, client tracking a wearer again) " +
            "and, at the latest, at this period. Shorter = more traffic; a client that lost its passenger list without an event gets it back sooner.",
    )
    @Min(20)
    @Max(1200)
    @Default("40")
    val viewerSyncSafetyNetTicks: Int = DEFAULT_VIEWER_SYNC_SAFETY_NET_TICKS,
    @Help(
        "Minimum interval, in ticks (1 to 40), between two syncs of the same viewer, and the period at which range changes are checked: two players " +
            "standing at the edge of the view radius do not make cosmetics pop in and out faster. An equip, an unequip, a flight return and a client " +
            "that starts tracking a wearer do not wait: only a wearer crossing the radius is delayed. Applied from the next tick.",
    )
    @Min(1)
    @Max(40)
    @Default("5")
    val viewerSyncMinIntervalTicks: Int = DEFAULT_VIEWER_SYNC_MIN_INTERVAL_TICKS,
    @Help(
        "Exit margin of the view radius, in blocks (0 to 16): a cosmetic already shown to a viewer is only removed once its wearer goes beyond the " +
            "view radius plus this margin, while it is only shown inside the radius. 0 = no margin. Applied at the next sync.",
    )
    @Min(0)
    @Max(16)
    @Default("4")
    val attachedViewHysteresis: Int = DEFAULT_ATTACHED_VIEW_HYSTERESIS,
    @Help(
        "Period, in ticks (1 to 200), at which the permission and unlock conditions (criteria, facts) of a cosmetic worn but not unlocked are " +
            "re-evaluated. A stored unlock is read every tick, so removing an unlock hides the cosmetic at once; a permission or criterion change " +
            "is seen within this period. 1 = every tick. Applied from the next tick.",
    )
    @Min(1)
    @Max(200)
    @Default("20")
    val ownershipRecheckTicks: Int = DEFAULT_OWNERSHIP_RECHECK_TICKS,

    // --- Persistence ---
    @Help("Save batching window, in ms: cosmetic changes made during this window leave in a single write. Longer = fewer writes, but more data lost if the server crashes.")
    @Min(0)
    @Max(60000)
    @Default("3000")
    val saveWindowMs: Int = DEFAULT_SAVE_WINDOW_MS,
    @Help("Retries when a save fails (disk full, locked file). 0 = no retry: the state stays in memory and leaves with the next change.")
    @Min(0)
    @Max(20)
    @Default("3")
    val saveRetryCount: Int = DEFAULT_SAVE_RETRY_COUNT,
    @Help("Delay, in ms, between two attempts of a failing save.")
    @Min(0)
    @Max(600000)
    @Default("5000")
    val saveRetryDelayMs: Int = DEFAULT_SAVE_RETRY_DELAY_MS,

    // --- Protected chest pieces ---
    @Help(
        "PDC key (namespace:key) another plugin puts on chest pieces that cosmetics must never touch, such as wings from a wardrobe plugin. " +
            "An item carrying this key is never changed by a cosmetic. Empty: no item is protected.",
    )
    val wardrobeWingsMarkerKey: String = DEFAULT_WARDROBE_WINGS_MARKER_KEY,

    @Help(
        "Sent to a player whose cosmetic is hidden by protected wings (MiniMessage): a chest cosmetic refused because the chest piece carries " +
            "the marker key above, or an elytra cosmetic equipped while wings are worn. Replaced tag: <cosmetic> (the cosmetic name). Empty: no message.",
    )
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_WINGS_MASKED_MESSAGE + "\"")
    val wingsMaskedMessage: String = DEFAULT_WINGS_MASKED_MESSAGE,

    // --- Menu ---
    @Help("Sent to a player whose \"/tw cosmetics\" opens no menu, because no Cosmetics Menu entry exists or OmniGUI is missing (MiniMessage). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_MENU_UNAVAILABLE_MESSAGE + "\"")
    val menuUnavailableMessage: String = DEFAULT_MENU_UNAVAILABLE_MESSAGE,

    // --- Commands and demo ---
    @Help("Reply of /tw cosmetics unequip <category> (MiniMessage). Tags: <category>, <player>. Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_UNEQUIP_CATEGORY_MESSAGE + "\"")
    val unequipCategoryMessage: String = DEFAULT_UNEQUIP_CATEGORY_MESSAGE,
    @Help("Reply of /tw cosmetics unequip all (MiniMessage). Tags: <count> (cosmetics taken off), <player>. Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_UNEQUIP_ALL_MESSAGE + "\"")
    val unequipAllMessage: String = DEFAULT_UNEQUIP_ALL_MESSAGE,
    @Help("Reply when /tw cosmetics unequip names neither a cosmetic, a category nor all (MiniMessage). Tag: <target>. Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_UNEQUIP_UNKNOWN_MESSAGE + "\"")
    val unequipUnknownMessage: String = DEFAULT_UNEQUIP_UNKNOWN_MESSAGE,
    @Help("First line of /tw cosmetics list (MiniMessage). Tags: <player>, <owned>, <total>. Empty: no header.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_LIST_HEADER_MESSAGE + "\"")
    val listHeaderMessage: String = DEFAULT_LIST_HEADER_MESSAGE,
    @Help("One line per cosmetic of /tw cosmetics list (MiniMessage). Tags: <cosmetic> (name), <id>, <category>, <state> (one of the three state labels). Empty: no lines.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_LIST_LINE_MESSAGE + "\"")
    val listLineMessage: String = DEFAULT_LIST_LINE_MESSAGE,
    @Help("The <state> of a worn cosmetic in /tw cosmetics list (MiniMessage).")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_LIST_EQUIPPED_LABEL + "\"")
    val listEquippedLabel: String = DEFAULT_LIST_EQUIPPED_LABEL,
    @Help("The <state> of an owned cosmetic not worn in /tw cosmetics list (MiniMessage).")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_LIST_OWNED_LABEL + "\"")
    val listOwnedLabel: String = DEFAULT_LIST_OWNED_LABEL,
    @Help("The <state> of a cosmetic not owned in /tw cosmetics list (MiniMessage).")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_LIST_LOCKED_LABEL + "\"")
    val listLockedLabel: String = DEFAULT_LIST_LOCKED_LABEL,
    @Help("Reply of /tw cosmetics reload once done (MiniMessage). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_RELOAD_MESSAGE + "\"")
    val reloadMessage: String = DEFAULT_RELOAD_MESSAGE,
    @Help("Reply of /tw cosmetics demo install (MiniMessage). Tags: <created>, <skipped> (pages already there). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_DEMO_INSTALLED_MESSAGE + "\"")
    val demoInstalledMessage: String = DEFAULT_DEMO_INSTALLED_MESSAGE,
    @Help("Reply of /tw cosmetics demo remove (MiniMessage). Tag: <removed> (pages deleted). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_DEMO_REMOVED_MESSAGE + "\"")
    val demoRemovedMessage: String = DEFAULT_DEMO_REMOVED_MESSAGE,
    @Help("Reply of /tw cosmetics demo status (MiniMessage). Tags: <pages> (demo pages present), <total>, <cosmetics> (demo cosmetics loaded). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_DEMO_STATUS_MESSAGE + "\"")
    val demoStatusMessage: String = DEFAULT_DEMO_STATUS_MESSAGE,
    @Help("Reply when the demo pack could not be written or published (MiniMessage). Tag: <error>. Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_DEMO_FAILED_MESSAGE + "\"")
    val demoFailedMessage: String = DEFAULT_DEMO_FAILED_MESSAGE,
    @Help("Sent after /tw cosmetics demo install and status when OmniGUI is not installed: the demo menu page is left out (MiniMessage). Empty: no message.")
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_DEMO_MENU_SKIPPED_MESSAGE + "\"")
    val demoMenuSkippedMessage: String = DEFAULT_DEMO_MENU_SKIPPED_MESSAGE,
    @Help(
        "Reply when /tw cosmetics demo install or remove refuses to run because the staging holds unpublished changes to other pages, " +
            "which its publish would carry too (MiniMessage). Tag: <pages> (those pages). Empty: no message."
    )
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_DEMO_FOREIGN_DRAFT_MESSAGE + "\"")
    val demoForeignDraftMessage: String = DEFAULT_DEMO_FOREIGN_DRAFT_MESSAGE,
    @Help(
        "Sent after /tw cosmetics demo status when a model engine runs and does not know some of the demo's 3D models (MiniMessage). " +
            "Tags: <engine> (BetterModel or ModelEngine), <models> (the missing model ids), <folder> (where that engine reads model files). Empty: no message."
    )
    @Placeholder
    @Colored
    @MultiLine
    @Default("\"" + DEFAULT_DEMO_MODELS_MISSING_MESSAGE + "\"")
    val demoModelsMissingMessage: String = DEFAULT_DEMO_MODELS_MISSING_MESSAGE,
    // --- Permissions ---
    @Help(
        "Permission node of the player commands (/tw cosmetics and the subcommands a player runs for himself). Declared to the server as granted to " +
            "every player; negate it in your permission plugin to restrict. Empty: cosmetics.use. Read at startup and at each command."
    )
    @Default("\"" + DEFAULT_USE_PERMISSION + "\"")
    val usePermission: String = DEFAULT_USE_PERMISSION,

    @Help(
        "Permission node of the admin subcommands (those that act on another player or on the server). " +
            "Declared to the server as granted to operators only. Empty: cosmetics.admin."
    )
    @Default("\"" + DEFAULT_ADMIN_PERMISSION + "\"")
    val adminPermission: String = DEFAULT_ADMIN_PERMISSION,

) : ManifestEntry {
    /** [usePermission], or its default when the field was emptied. */
    val usePermissionNode: String get() = usePermission.ifBlank { DEFAULT_USE_PERMISSION }

    /** [adminPermission], or its default when the field was emptied: an emptied field never opens the admin commands. */
    val adminPermissionNode: String get() = adminPermission.ifBlank { DEFAULT_ADMIN_PERMISSION }

    companion object {
        const val DEFAULT_SAVE_WINDOW_MS = 3000
        const val DEFAULT_SAVE_RETRY_COUNT = 3
        const val DEFAULT_SAVE_RETRY_DELAY_MS = 5000

        const val DEFAULT_EQUIP_REFUSED_MESSAGE = "<red>You do not own <gold><cosmetic></gold>."
        const val DEFAULT_COMMAND_DENIED_MESSAGE = "<red>You do not have permission to use this command."
        const val DEFAULT_COMMAND_PLAYER_NOT_FOUND_MESSAGE = "<red>Player not found."
        const val DEFAULT_GIVE_ALL_MESSAGE = "<green><count> cosmetic(s) unlocked for <white><player></white>."
        const val DEFAULT_REMOVE_ALL_MESSAGE = "<green><count> unlock(s) removed from <white><player></white>."
        const val DEFAULT_COSMETIC_NOT_FOUND_MESSAGE = "<red>Cosmetic <gold><cosmetic></gold> not found."
        const val DEFAULT_GIVE_MESSAGE = "<green>Cosmetic <gold><cosmetic></gold> given to <white><player></white>."
        const val DEFAULT_GIVE_RECEIVED_MESSAGE = "<green>You received the cosmetic <gold><cosmetic></gold>!"
        const val DEFAULT_REMOVE_MESSAGE = "<green>Cosmetic <gold><cosmetic></gold> removed from <white><player></white>."
        const val DEFAULT_RESET_MESSAGE = "<green>Cosmetics of <white><player></white> reset."
        const val DEFAULT_EQUIP_MESSAGE = "<green>Cosmetic <gold><cosmetic></gold> equipped on <white><player></white>."
        const val DEFAULT_EQUIP_FAILED_MESSAGE = "<red><white><player></white> does not own <gold><cosmetic></gold>: nothing was equipped."
        const val DEFAULT_UNEQUIP_MESSAGE = "<green>Cosmetic <gold><cosmetic></gold> removed from <white><player></white>."
        const val DEFAULT_UNEQUIP_FAILED_MESSAGE = "<red><gold><cosmetic></gold> is not worn by <white><player></white>."

        const val DEFAULT_ENTITY_TRACKING_PERIOD_TICKS = 1
        const val DEFAULT_ITEM_REFRESH_PERIOD_TICKS = 200
        const val DEFAULT_MAX_ATTACHED_ENTITIES_PER_PLAYER = 8
        const val DEFAULT_ATTACHED_VIEW_RADIUS = 48
        const val DEFAULT_FOLLOW_SEND_EVERY_TICKS = 2
        const val DEFAULT_FOLLOW_MIN_MOVE_MILLIBLOCKS = 10
        const val DEFAULT_FOLLOW_MIN_TURN_DEGREES = 1
        const val DEFAULT_ATTACH_JUMP_DISTANCE = 8
        const val DEFAULT_ORBIT_SEND_EVERY_TICKS = 4
        const val DEFAULT_FLOAT_SEND_EVERY_TICKS = 3
        const val DEFAULT_VIEWER_SYNC_SAFETY_NET_TICKS = 40
        const val DEFAULT_VIEWER_SYNC_MIN_INTERVAL_TICKS = 5
        const val DEFAULT_ATTACHED_VIEW_HYSTERESIS = 4
        const val DEFAULT_OWNERSHIP_RECHECK_TICKS = 20
        const val DEFAULT_HIDE_ATTACHED_IN_FLIGHT = true
        const val DEFAULT_FLIGHT_RETURN_DELAY_TICKS = 10

        const val DEFAULT_RARITY_COMMON_JSON = """{"label":"Common","color":"#ECEFF4"}"""
        const val DEFAULT_RARITY_UNCOMMON_JSON = """{"label":"Uncommon","color":"#A3BE8C"}"""
        const val DEFAULT_RARITY_RARE_JSON = """{"label":"Rare","color":"#81A1C1"}"""
        const val DEFAULT_RARITY_EPIC_JSON = """{"label":"Epic","color":"#B48EAD"}"""
        const val DEFAULT_RARITY_LEGENDARY_JSON = """{"label":"Legendary","color":"#EBCB8B"}"""
        const val DEFAULT_RARITY_MYTHIC_JSON = """{"label":"Mythic","color":"#D08770"}"""
        val DEFAULT_RARITY_COMMON = CosmeticRarityStyle("Common", "#ECEFF4")
        val DEFAULT_RARITY_UNCOMMON = CosmeticRarityStyle("Uncommon", "#A3BE8C")
        val DEFAULT_RARITY_RARE = CosmeticRarityStyle("Rare", "#81A1C1")
        val DEFAULT_RARITY_EPIC = CosmeticRarityStyle("Epic", "#B48EAD")
        val DEFAULT_RARITY_LEGENDARY = CosmeticRarityStyle("Legendary", "#EBCB8B")
        val DEFAULT_RARITY_MYTHIC = CosmeticRarityStyle("Mythic", "#D08770")
        const val DEFAULT_RARITY_LINE_FORMAT = "<color:{color}>{label}</color>"

        // Blank by default: a public server has no wardrobe plugin unless it says so.
        const val DEFAULT_WARDROBE_WINGS_MARKER_KEY = ""
        const val DEFAULT_WINGS_MASKED_MESSAGE = "<yellow><gold><cosmetic></gold> is hidden by your wings while you wear them."

        const val DEFAULT_MENU_UNAVAILABLE_MESSAGE = "<red>The cosmetics menu is not available right now."

        const val DEFAULT_UNEQUIP_CATEGORY_MESSAGE = "<green><white><category></white> taken off <white><player></white>."
        const val DEFAULT_UNEQUIP_ALL_MESSAGE = "<green><count> cosmetic(s) taken off <white><player></white>."
        const val DEFAULT_UNEQUIP_UNKNOWN_MESSAGE = "<red><gold><target></gold> is neither a cosmetic, a category nor all."
        const val DEFAULT_LIST_HEADER_MESSAGE = "<gold>Cosmetics of <white><player></white> <gray>(<owned>/<total> owned)"
        const val DEFAULT_LIST_LINE_MESSAGE = "<gray>- <white><cosmetic></white> <dark_gray>(<id>, <category>)</dark_gray> <state>"
        const val DEFAULT_LIST_EQUIPPED_LABEL = "<green>equipped"
        const val DEFAULT_LIST_OWNED_LABEL = "<yellow>owned"
        const val DEFAULT_LIST_LOCKED_LABEL = "<red>locked"
        const val DEFAULT_RELOAD_MESSAGE = "<green>Cosmetics reloaded: permissions declared and stored data read again."
        const val DEFAULT_DEMO_INSTALLED_MESSAGE = "<green>Cosmetics demo: <created> page(s) added, <skipped> already there."
        const val DEFAULT_DEMO_REMOVED_MESSAGE = "<green>Cosmetics demo: <removed> page(s) removed."
        const val DEFAULT_DEMO_STATUS_MESSAGE = "<gray>Cosmetics demo: <pages>/<total> page(s) present, <cosmetics> demo cosmetic(s) loaded."
        const val DEFAULT_DEMO_FAILED_MESSAGE = "<red>Cosmetics demo failed: <error>"
        const val DEFAULT_DEMO_MENU_SKIPPED_MESSAGE =
            "<yellow>OmniGUI is not installed: the demo menu page is left out. Run /tw cosmetics demo install again once OmniGUI runs."
        const val DEFAULT_DEMO_FOREIGN_DRAFT_MESSAGE =
            "<red>Cosmetics demo: nothing done. The staging holds unpublished changes to <white><pages></white>, which the demo's " +
                "publish would carry too. Publish or discard them in the web panel first, or add --force to publish them with the demo."
        const val DEFAULT_DEMO_MODELS_MISSING_MESSAGE =
            "<yellow>Demo models not found in <engine>: <models>. Put the .bbmodel files in <folder> and reload the engine."
        const val DEFAULT_USE_PERMISSION = "cosmetics.use"
        const val DEFAULT_ADMIN_PERMISSION = "cosmetics.admin"

        /** The single settings entry, or the defaults. Instance query: the inline reified form breaks in scheduler tasks. */
        fun read(): CosmeticsSettingsEntry = Query(CosmeticsSettingsEntry::class).find().firstOrNull() ?: CosmeticsSettingsEntry()
    }
}

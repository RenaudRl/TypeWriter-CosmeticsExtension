package btcrenaud.cosmetics.commands

/** Who a player subcommand acts on: the sender himself, another player (admin only), or nobody. */
internal sealed interface CommandTarget {
    data object Self : CommandTarget
    data object Other : CommandTarget
    /** A player name was given by a sender without the admin node. */
    data object Denied : CommandTarget
    /** No player name, and the sender is not a player (the console). */
    data object NeedsPlayer : CommandTarget

    companion object {
        /** `equip <id>`, `unequip <...>` and `list` act on the sender; with a trailing player they act on him, for admins only. */
        fun of(namedPlayer: Boolean, senderIsPlayer: Boolean, senderIsAdmin: Boolean): CommandTarget = when {
            namedPlayer && senderIsAdmin -> Other
            namedPlayer -> Denied
            senderIsPlayer -> Self
            else -> NeedsPlayer
        }
    }
}

/** What `unequip <argument>` takes off. */
internal sealed interface UnequipTarget {
    data object All : UnequipTarget
    data class Cosmetic(val id: String) : UnequipTarget
    data class Category(val key: String) : UnequipTarget
    data class Unknown(val argument: String) : UnequipTarget

    companion object {
        /** The literal word of `unequip all`: a command keyword, like the subcommand names, not a player-facing text. */
        const val ALL = "all"

        /**
         * `all` first, then a cosmetic id, then a category key: the order an admin reads them in, so a cosmetic and a
         * category that share a name resolve to the cosmetic (the narrower one).
         */
        fun of(argument: String, cosmeticIds: Set<String>, categoryKeys: Set<String>): UnequipTarget = when {
            argument.equals(ALL, ignoreCase = true) -> All
            argument in cosmeticIds -> Cosmetic(argument)
            argument in categoryKeys -> Category(argument)
            else -> Unknown(argument)
        }
    }
}
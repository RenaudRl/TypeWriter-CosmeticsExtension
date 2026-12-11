package btcrenaud.cosmetics.commands

/** What a "give all" / "remove all" command must do: refuse, or apply to exactly these cosmetic ids. */
internal sealed interface BulkOutcome {
    data object Denied : BulkOutcome
    data class Apply(val ids: List<String>) : BulkOutcome
}

/** Writes every id of the plan with [write], then runs [afterWrites] once, and only if something was written. */
internal fun BulkOutcome.Apply.writeAll(write: (String) -> Unit, afterWrites: () -> Unit = {}) {
    if (ids.isEmpty()) return
    ids.forEach(write)
    afterWrites()
}

/** Every defined cosmetic the player does not have stored yet; blank and repeated ids are ignored. */
internal fun planGrantAll(isAdmin: Boolean, defined: Collection<String>, unlocked: Set<String>): BulkOutcome =
    if (!isAdmin) BulkOutcome.Denied
    else BulkOutcome.Apply(defined.filter { it.isNotBlank() && it !in unlocked }.distinct())

/** Every stored unlock, including ids whose definition no longer exists, so the store ends empty. */
internal fun planRevokeAll(isAdmin: Boolean, unlocked: Set<String>): BulkOutcome =
    if (!isAdmin) BulkOutcome.Denied
    else BulkOutcome.Apply(unlocked.toList())

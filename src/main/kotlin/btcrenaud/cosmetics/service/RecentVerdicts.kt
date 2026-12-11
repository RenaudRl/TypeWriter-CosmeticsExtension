package btcrenaud.cosmetics.service

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The answer to "does this player hold the permission or meet the criteria of this cosmetic?", kept for a while. It is
 * asked at each tracking tick for each worn cosmetic that is not an unlock stored for the player, and the criteria read
 * facts: the answer of the last [get] is reused until [get] is given a [validNanos] it has outlived.
 *
 * Bounded by the cosmetics a player wears: [forget] drops a player who leaves, [clear] everything on an unload.
 */
internal class RecentVerdicts {
    private data class Key(val playerId: UUID, val cosmeticId: String)
    private class Verdict(val value: Boolean, val atNanos: Long)

    private val verdicts = ConcurrentHashMap<Key, Verdict>()

    /** The verdict of [cosmeticId] for [playerId]: the one kept if it is younger than [validNanos] at [nowNanos], else [compute]d and kept. */
    fun get(playerId: UUID, cosmeticId: String, nowNanos: Long, validNanos: Long, compute: () -> Boolean): Boolean {
        val key = Key(playerId, cosmeticId)
        val known = verdicts[key]
        if (known != null && nowNanos - known.atNanos < validNanos) return known.value
        return compute().also { verdicts[key] = Verdict(it, nowNanos) }
    }

    fun forget(playerId: UUID) {
        verdicts.keys.removeIf { it.playerId == playerId }
    }

    fun clear() = verdicts.clear()
}

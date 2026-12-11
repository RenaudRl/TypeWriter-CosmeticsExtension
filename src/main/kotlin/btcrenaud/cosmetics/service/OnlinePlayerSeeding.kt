package btcrenaud.cosmetics.service

import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin

/**
 * Starts the work of players who are already online when the service starts (a reload). A player who
 * connects later is handled by the join event.
 *
 * This is the only place of the extension that reads the online player list (the scan test allows it
 * here and nowhere else). The list is a read-only snapshot; every player in it is immediately handed to
 * its own entity scheduler, so nothing here touches a player from a thread that does not own it.
 */
internal object OnlinePlayerSeeding {

    /**
     * Gives each of [players] to [onEntity], the way into its own entity scheduler, and runs [seed] only there.
     * Nothing runs inline: the caller's thread owns none of these players.
     */
    fun <P> seedPerPlayer(players: Collection<P>, onEntity: (P, () -> Unit) -> Unit, seed: (P) -> Unit) {
        players.forEach { player -> onEntity(player) { seed(player) } }
    }

    /** The online players at this moment, each seeded from its own entity scheduler. */
    fun seedAll(plugin: Plugin, seed: (Player) -> Unit) {
        seedPerPlayer<Player>(
            players = plugin.server.onlinePlayers,
            onEntity = { player, block -> player.scheduler.run(plugin, { block() }, null) },
            seed = seed,
        )
    }
}

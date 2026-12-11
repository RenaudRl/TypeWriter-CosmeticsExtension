package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** A repeating task that can be stopped. */
internal fun interface RepeatingHandle {
    fun cancel()
}

/** Where a player's repeating tasks run: the player's own entity scheduler in production, a recorder in tests. */
internal fun interface PlayerTaskHost {
    fun repeat(initialDelayTicks: Long, periodTicks: Long, task: () -> Unit): RepeatingHandle?
}

/** The player's entity scheduler as a [PlayerTaskHost]. [onRetired] runs if the scheduler drops the tasks (the player left). */
internal fun Player.taskHost(plugin: Plugin, onRetired: () -> Unit): PlayerTaskHost =
    PlayerTaskHost { initialDelayTicks, periodTicks, task ->
        scheduler.runAtFixedRate(plugin, { task() }, onRetired, initialDelayTicks, periodTicks)
            ?.let { scheduled -> RepeatingHandle { scheduled.cancel() } }
    }

/**
 * The tasks of each player, by id. One set per player; a set is replaced by [stop] then [register] (a respawn), and the
 * scheduler's late report that the old set was retired ([retire]) only ever concerns that old set: it cannot stop the new one.
 */
internal class PlayerTaskRegistry {
    private val tasks = ConcurrentHashMap<UUID, List<RepeatingHandle>>()

    fun contains(playerId: UUID): Boolean = tasks.containsKey(playerId)

    /** Registers [handles] for the player unless they already have tasks; false = refused, nothing cancelled. */
    fun register(playerId: UUID, handles: List<RepeatingHandle>): Boolean = tasks.putIfAbsent(playerId, handles) == null

    /** Cancels and forgets the player's tasks; false when they had none. */
    fun stop(playerId: UUID): Boolean = tasks.remove(playerId)?.also { it.forEach(RepeatingHandle::cancel) } != null

    /** The scheduler retired [mine]: cancels and forgets them if they are still the player's tasks, else does nothing. */
    fun retire(playerId: UUID, mine: List<RepeatingHandle>): Boolean {
        if (!tasks.remove(playerId, mine)) return false
        mine.forEach(RepeatingHandle::cancel)
        return true
    }

    fun stopAll() {
        tasks.keys.toList().forEach(::stop)
    }
}

/** The two repeating tasks of a player, their periods coming from the settings entry. */
internal object PlayerTasks {
    // The earliest an entity scheduler accepts: a delay below one tick is rejected.
    private const val FIRST_RUN_DELAY_TICKS = 1L

    fun startTracking(host: PlayerTaskHost, settings: CosmeticsSettingsEntry, task: () -> Unit): RepeatingHandle? =
        host.repeat(FIRST_RUN_DELAY_TICKS, periodOf(settings.entityTrackingPeriodTicks), task)

    fun startItemRefresh(host: PlayerTaskHost, settings: CosmeticsSettingsEntry, task: () -> Unit): RepeatingHandle? =
        host.repeat(FIRST_RUN_DELAY_TICKS, periodOf(settings.itemRefreshPeriodTicks), task)

    /**
     * Starts both tasks of a player and returns their handles, or none when the scheduler refuses the tracking task.
     * An unreadable settings entry is reported to [onSettingsFailure] and the entry defaults apply: the player is tracked all the same.
     */
    fun startAll(
        host: PlayerTaskHost,
        readSettings: () -> CosmeticsSettingsEntry,
        onSettingsFailure: (Exception) -> Unit,
        tracking: () -> Unit,
        itemRefresh: () -> Unit,
    ): List<RepeatingHandle> {
        val settings = try {
            readSettings()
        } catch (error: Exception) {
            onSettingsFailure(error)
            CosmeticsSettingsEntry()
        }
        val trackingHandle = startTracking(host, settings, tracking) ?: return emptyList()
        return listOfNotNull(trackingHandle, startItemRefresh(host, settings, itemRefresh))
    }

    private fun periodOf(ticks: Int): Long = ticks.toLong().coerceAtLeast(1L)
}

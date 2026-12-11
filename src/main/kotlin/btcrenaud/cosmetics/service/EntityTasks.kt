package btcrenaud.cosmetics.service

import com.typewritermc.engine.paper.plugin
import org.bukkit.entity.Entity

/**
 * Runs work on the thread that owns an entity: its entity scheduler, which Paper provides on Paper and on Folia alike.
 * A task of an entity that is gone (the player left) is dropped by the scheduler, never run elsewhere.
 */
internal object EntityTasks {
    // The earliest an entity scheduler accepts: a delay below one tick is rejected.
    private const val MIN_DELAY_TICKS = 1L

    fun runAtEntity(entity: Entity, task: () -> Unit) {
        entity.scheduler.run(plugin, { task() }, null)
    }

    fun runAtEntityLater(entity: Entity, delayTicks: Long, task: () -> Unit) {
        entity.scheduler.runDelayed(plugin, { task() }, null, delayTicks.coerceAtLeast(MIN_DELAY_TICKS))
    }
}

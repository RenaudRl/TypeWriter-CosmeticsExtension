package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.service.OnlinePlayerSeeding
import btcrenaud.cosmetics.service.PlayerTaskHost
import btcrenaud.cosmetics.service.PlayerTasks
import btcrenaud.cosmetics.service.RepeatingHandle
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.CapturingSlot
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.papermc.paper.threadedregions.scheduler.EntityScheduler
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.function.Consumer

class PlayerTasksSpec : FunSpec({
    /** Records what a player's entity scheduler would be asked: (initial delay, period). */
    class RecordingHost : PlayerTaskHost {
        val scheduled = mutableListOf<Pair<Long, Long>>()
        override fun repeat(initialDelayTicks: Long, periodTicks: Long, task: () -> Unit): RepeatingHandle {
            scheduled += initialDelayTicks to periodTicks
            return RepeatingHandle {}
        }
    }

    test("4.3 the entity tracking task runs every tick by default") {
        val host = RecordingHost()
        PlayerTasks.startTracking(host, CosmeticsSettingsEntry()) {}
        host.scheduled.single().second shouldBe 1L
    }

    test("4.3 changing the tracking period field changes the period of the scheduled task") {
        val host = RecordingHost()
        PlayerTasks.startTracking(host, CosmeticsSettingsEntry(entityTrackingPeriodTicks = 2)) {}
        host.scheduled.single().second shouldBe 2L
    }

    test("4.3 a tracking period below one tick is raised to one, which the scheduler requires") {
        val host = RecordingHost()
        PlayerTasks.startTracking(host, CosmeticsSettingsEntry(entityTrackingPeriodTicks = 0)) {}
        host.scheduled.single().second shouldBe 1L
    }

    test("4.8 the item refresh task runs every 200 ticks by default") {
        val host = RecordingHost()
        PlayerTasks.startItemRefresh(host, CosmeticsSettingsEntry()) {}
        host.scheduled.single().second shouldBe 200L
    }

    test("4.8 changing the item refresh period field changes the period of the scheduled task") {
        val host = RecordingHost()
        PlayerTasks.startItemRefresh(host, CosmeticsSettingsEntry(itemRefreshPeriodTicks = 40)) {}
        host.scheduled.single().second shouldBe 40L
    }

    test("a task is first run one tick after it is scheduled, the earliest an entity scheduler accepts") {
        val host = RecordingHost()
        PlayerTasks.startTracking(host, CosmeticsSettingsEntry()) {}
        PlayerTasks.startItemRefresh(host, CosmeticsSettingsEntry()) {}
        host.scheduled.map { it.first } shouldContainExactly listOf(1L, 1L)
    }

    test("13. a settings read that throws is reported once, and the player is still tracked with the default periods") {
        val host = RecordingHost()
        val reported = mutableListOf<Exception>()
        val failure = IllegalStateException("settings entry unreadable")

        val handles = PlayerTasks.startAll(host, readSettings = { throw failure }, onSettingsFailure = { reported += it }, tracking = {}, itemRefresh = {})

        reported shouldContainExactly listOf(failure)
        handles.size shouldBe 2
        host.scheduled.map { it.second } shouldContainExactly listOf(1L, 200L)
    }

    test("13. a settings read that works gives its own periods and reports nothing") {
        val host = RecordingHost()
        var reported = 0

        PlayerTasks.startAll(
            host,
            readSettings = { CosmeticsSettingsEntry(entityTrackingPeriodTicks = 2, itemRefreshPeriodTicks = 40) },
            onSettingsFailure = { reported++ },
            tracking = {},
            itemRefresh = {},
        )

        reported shouldBe 0
        host.scheduled.map { it.second } shouldContainExactly listOf(2L, 40L)
    }

    test("13. a scheduler that refuses the tracking task starts nothing") {
        val refusing = PlayerTaskHost { _, _, _ -> null }

        PlayerTasks.startAll(refusing, readSettings = { CosmeticsSettingsEntry() }, onSettingsFailure = {}, tracking = {}, itemRefresh = {}) shouldBe emptyList()
    }

    test("4.2 each online player is seeded from its own entity scheduler and never inline") {
        val seeded = mutableListOf<String>()
        val queued = linkedMapOf<String, () -> Unit>()

        OnlinePlayerSeeding.seedPerPlayer(
            players = listOf("alice", "bob"),
            onEntity = { player, block -> queued[player] = block },
            seed = { seeded += it },
        )

        seeded.shouldBeEmpty()
        queued.keys.toList() shouldContainExactly listOf("alice", "bob")

        queued.getValue("bob")()
        seeded shouldContainExactly listOf("bob")
        queued.getValue("alice")()
        seeded shouldContainExactly listOf("bob", "alice")
    }

    test("4.2 seedAll takes the online players of the server and seeds each one only from its own entity scheduler") {
        val plugin = mockk<Plugin>()
        val ownTasks = linkedMapOf<Player, CapturingSlot<Consumer<ScheduledTask>>>()
        val players = listOf("alice", "bob").map { name ->
            val player = mockk<Player>()
            val task = slot<Consumer<ScheduledTask>>()
            val scheduler = mockk<EntityScheduler>()
            every { player.scheduler } returns scheduler
            every { scheduler.run(plugin, capture(task), null) } returns null
            ownTasks[player] = task
            player
        }
        every { plugin.server } returns mockk<Server> { every { onlinePlayers } returns players }
        val seeded = mutableListOf<Player>()

        OnlinePlayerSeeding.seedAll(plugin) { seeded += it }

        seeded.shouldBeEmpty()
        ownTasks.values.forEach { it.isCaptured shouldBe true }

        ownTasks.getValue(players[1]).captured.accept(mockk())
        seeded shouldContainExactly listOf(players[1])
        ownTasks.getValue(players[0]).captured.accept(mockk())
        seeded shouldContainExactly listOf(players[1], players[0])
    }

    test("4.2 nobody online, nothing scheduled") {
        var asked = false
        OnlinePlayerSeeding.seedPerPlayer(emptyList<String>(), { _, _ -> asked = true }) {}
        asked shouldBe false
    }
})

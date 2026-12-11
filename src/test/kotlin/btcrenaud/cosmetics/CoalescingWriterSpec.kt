package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/** Drives [CoalescingWriter] with a manual clock: the writer only ever waits through [pause]. */
private class ManualClock {
    val requested = mutableListOf<Long>()
    private var waiting: CompletableDeferred<Unit>? = null

    suspend fun pause(millis: Long) {
        requested += millis
        val gate = CompletableDeferred<Unit>()
        waiting = gate
        gate.await()
    }

    /** Lets the wait in progress end; with an unconfined scope the writer runs inline. */
    fun elapse() {
        waiting?.complete(Unit)
    }
}

class CoalescingWriterSpec : FunSpec({
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    afterSpec { scope.cancel() }

    test("20 changes within the window produce a single write") {
        val clock = ManualClock()
        var writes = 0
        val writer = CoalescingWriter(
            scope = scope,
            windowMillis = { 3000L },
            write = { writes++; true },
            pause = clock::pause,
        )

        repeat(20) { writer.request(UUID.randomUUID()) }

        writes shouldBe 0
        clock.requested shouldBe listOf(3000L)

        clock.elapse()

        writes shouldBe 1
    }

    test("a change after the write opens a new window and a new write") {
        val clock = ManualClock()
        var writes = 0
        val writer = CoalescingWriter(
            scope = scope,
            windowMillis = { 3000L },
            write = { writes++; true },
            pause = clock::pause,
        )

        writer.request(UUID.randomUUID())
        clock.elapse()
        writer.request(UUID.randomUUID())
        clock.elapse()

        writes shouldBe 2
        clock.requested shouldBe listOf(3000L, 3000L)
    }

    test("a failed write logs a line with the player UUID and is retried after the retry delay") {
        val clock = ManualClock()
        val player = UUID.randomUUID()
        val logged = mutableListOf<String>()
        var writes = 0
        val writer = CoalescingWriter(
            scope = scope,
            windowMillis = { 3000L },
            retryCount = { 3 },
            retryDelayMillis = { 5000L },
            write = { writes++; if (writes == 1) throw java.io.IOException("disk full") else true },
            report = { message, _ -> logged += message },
            pause = clock::pause,
        )

        writer.request(player)
        clock.elapse()

        writes shouldBe 1
        logged.size shouldBe 1
        logged.single().contains(player.toString()) shouldBe true
        clock.requested shouldBe listOf(3000L, 5000L)

        clock.elapse()

        writes shouldBe 2
        logged.size shouldBe 1
    }

    test("a write that keeps failing is retried the configured number of times, then left for the next change") {
        val clock = ManualClock()
        val player = UUID.randomUUID()
        val logged = mutableListOf<String>()
        var writes = 0
        val writer = CoalescingWriter(
            scope = scope,
            windowMillis = { 3000L },
            retryCount = { 3 },
            retryDelayMillis = { 5000L },
            write = { writes++; false },
            report = { message, _ -> logged += message },
            pause = clock::pause,
        )

        writer.request(player)
        repeat(4) { clock.elapse() }

        writes shouldBe 4
        logged.size shouldBe 4
        logged.all { it.contains(player.toString()) } shouldBe true

        // Nothing is scheduled any more, but the state is still marked unsaved: the next change writes again.
        clock.elapse()
        writes shouldBe 4
        writer.request(UUID.randomUUID())
        clock.elapse()
        writes shouldBe 5
        logged.last().contains(player.toString()) shouldBe true
    }

    test("a cancelled window that ends late does not clear the window opened after it") {
        val clock = ManualClock()
        var writes = 0
        var finishFirstWrite: Continuation<Unit>? = null
        val writer = CoalescingWriter(
            scope = scope,
            windowMillis = { 3000L },
            retryCount = { 0 },
            write = {
                // The first write ignores cancellation, like a blocking storage call that cannot be interrupted.
                if (++writes == 1) suspendCoroutine<Unit> { finishFirstWrite = it }
                writes != 1
            },
            pause = clock::pause,
        )

        writer.request(UUID.randomUUID())
        clock.elapse() // first window is inside its write
        scope.launch { writer.cancelPending() } // detaches it and waits for it to end
        writer.request(UUID.randomUUID()) // opens the second window
        finishFirstWrite!!.resume(Unit) // the first window ends now, after the second one opened
        writer.request(UUID.randomUUID()) // must ride the second window

        clock.requested shouldBe listOf(3000L, 3000L)
    }

    test("a change that arrives while the write is running is not lost: it gets a window of its own and a second write") {
        val clock = ManualClock()
        var writes = 0
        lateinit var writer: CoalescingWriter
        writer = CoalescingWriter(
            scope = scope,
            windowMillis = { 3000L },
            write = {
                // The race: the request lands after the write took its batch and before the job decides whether it is over.
                if (++writes == 1) writer.request(UUID.randomUUID())
                true
            },
            pause = clock::pause,
        )

        writer.request(UUID.randomUUID())
        clock.elapse()

        writes shouldBe 1
        clock.requested shouldBe listOf(3000L, 3000L)

        clock.elapse()

        writes shouldBe 2
    }

    test("the window length is read from the setting at each window") {
        val clock = ManualClock()
        var window = 3000L
        val writer = CoalescingWriter(
            scope = scope,
            windowMillis = { window },
            write = { true },
            pause = clock::pause,
        )

        writer.request(UUID.randomUUID())
        clock.elapse()
        window = 500L
        writer.request(UUID.randomUUID())

        clock.requested shouldBe listOf(3000L, 500L)
    }
})

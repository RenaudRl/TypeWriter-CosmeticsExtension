package btcrenaud.cosmetics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Groups changes made close together into one write, and retries a write that fails.
 *
 * The first [request] opens a window of [windowMillis]; every change made while it is open rides the
 * same write, and the write runs once the window closes. A change after the write opens a new window.
 * The window starts at the first change and is not extended by later ones, so a steady stream of
 * changes cannot postpone the write indefinitely.
 *
 * A write that throws or returns `false` is reported with the UUIDs of the players whose changes it
 * carried, then retried up to [retryCount] times, [retryDelayMillis] apart. When the retries are used
 * up those players stay marked as unsaved: the next change, or [cancelPending] followed by a write by
 * the caller, saves them. Nothing here touches the in-memory state, so a failure never loses data.
 *
 * All waiting goes through [pause], so tests drive time without sleeping.
 *
 * @param write persists the whole current state; returns `false` when it could not.
 * @param report receives one message per failed attempt.
 */
internal class CoalescingWriter(
    private val scope: CoroutineScope,
    private val windowMillis: () -> Long,
    private val write: suspend () -> Boolean,
    private val retryCount: () -> Int = { 0 },
    private val retryDelayMillis: () -> Long = { 0L },
    private val report: (message: String, cause: Throwable?) -> Unit = { _, _ -> },
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    private val lock = Any()
    private val dirty = LinkedHashSet<UUID?>()
    private var job: Job? = null

    /** Records that [owner]'s data changed (null: not one player's, e.g. a migration) and makes sure a write is scheduled. Never blocks. */
    fun request(owner: UUID?) {
        synchronized(lock) {
            dirty += owner
            if (job != null) return
            // Lazy, so `job` is assigned before the window can run to its end and compare itself with it.
            val window = scope.launch(start = CoroutineStart.LAZY) { runWindows() }
            job = window
            window.start()
        }
    }

    /** Stops a write still waiting for its window; the caller then writes the state itself. */
    suspend fun cancelPending() {
        val pending = synchronized(lock) { job.also { job = null } } ?: return
        pending.cancel()
        pending.join()
    }

    private suspend fun runWindows() {
        val self = currentCoroutineContext()[Job]
        while (true) {
            pause(windowMillis())
            val saved = writeWithRetries()
            // Checked under the lock so a request racing the end of this job is never left unwritten.
            synchronized(lock) {
                // A window detached by cancelPending can end after a newer one opened: it must not clear that one.
                if (job !== self) return
                if (!saved || dirty.isEmpty()) {
                    job = null
                    return
                }
            }
        }
    }

    private suspend fun writeWithRetries(): Boolean {
        val retries = retryCount().coerceAtLeast(0)
        var attempt = 0
        while (true) {
            attempt++
            val batch = synchronized(lock) { dirty.toList().also { dirty.clear() } }
            var failure: Throwable? = null
            val saved = try {
                write()
            } catch (cancelled: CancellationException) {
                restore(batch)
                throw cancelled
            } catch (error: Exception) {
                failure = error
                false
            }
            if (saved) return true

            restore(batch)
            val willRetry = attempt <= retries
            val outcome = if (willRetry) "retrying in ${retryDelayMillis()} ms" else "giving up until the next change"
            report(
                "Cosmetics save failed (attempt $attempt of ${retries + 1}) for players ${describe(batch)}: " +
                    "${failure?.message ?: "the artifact could not be written"}; in-memory state kept, $outcome.",
                failure,
            )
            if (!willRetry) return false
            pause(retryDelayMillis())
        }
    }

    private fun restore(batch: List<UUID?>) {
        synchronized(lock) { dirty += batch }
    }

    private fun describe(batch: List<UUID?>): String {
        val shown = batch.take(MAX_UUIDS_LOGGED).joinToString(", ") { it?.toString() ?: "<all players>" }
        val hidden = batch.size - MAX_UUIDS_LOGGED
        return if (hidden > 0) "[$shown, and $hidden more]" else "[$shown]"
    }

    private companion object {
        /** Keeps one log line readable when a large batch fails. */
        const val MAX_UUIDS_LOGGED = 10
    }
}

package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.util.UUID

/** The artifact is written by the persistence service's own scope (Dispatchers.IO), never on the thread that changed the state. */
class CosmeticsWriteThreadSpec : FunSpec({
    val service = CosmeticsPersistenceService
    val originalStore = service.store
    afterSpec { service.store = originalStore }

    test("a change is written by a Dispatchers.IO worker, not by the thread that made it") {
        val writerThread = CompletableDeferred<Thread>()
        val recordingStore = object : ArtifactStore {
            override fun isConfigured() = true

            override suspend fun read(): String = "{}"

            override suspend fun write(content: String) {
                writerThread.complete(Thread.currentThread())
            }
        }
        // A shutdown then start gives the service its own writer on its own live scope, whatever a previous spec left.
        service.store = FakeArtifactStore(cosmeticsContent = "{}")
        service.shutdown()
        service.start()
        service.store = recordingStore
        service.loadDataAsync().join()
        val changingThread = Thread.currentThread()

        service.unlockCosmetic(UUID.randomUUID(), "crown")
        val written = withTimeout(30_000) { writerThread.await() }

        written shouldNotBe changingThread
        written.name shouldStartWith "DefaultDispatcher-worker"
    }
})

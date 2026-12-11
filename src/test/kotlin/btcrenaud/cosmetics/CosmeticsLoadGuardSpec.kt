package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.bukkit.entity.Player
import java.util.UUID

/** Data that was not loaded must never be overwritten by the (empty) in-memory state. */
class CosmeticsLoadGuardSpec : FunSpec({
    val service = CosmeticsPersistenceService
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val originalWriter = service.writer
    val originalStore = service.store
    val originalResolver = service.keyResolver

    beforeSpec {
        service.writer = CoalescingWriter(scope, windowMillis = { 0L }, write = { true }, pause = { awaitCancellation() })
        service.keyResolver = { it.toString() }
    }
    afterSpec {
        service.writer = originalWriter
        service.store = originalStore
        service.keyResolver = originalResolver
        scope.cancel()
    }

    fun playerOf(uuid: UUID): Player = mockk { every { uniqueId } returns uuid }

    test("a failed load blocks the shutdown flush: nothing is written over the stored data") {
        val store = FakeArtifactStore(failReads = true)
        service.store = store
        service.loadCosmeticsData()
        service.equipCosmetic(playerOf(UUID.randomUUID()), "hat", "crown")

        service.flush()

        store.writes shouldBe emptyList()
    }

    test("an unreadable artifact is never overwritten") {
        val store = FakeArtifactStore(cosmeticsContent = "{ this is not json")
        service.store = store
        service.loadCosmeticsData()

        service.flush()

        store.writes shouldBe emptyList()
    }

    test("a write the guard refuses reports failure, so the writer retries it and unlockPersisted rolls back") {
        val store = FakeArtifactStore(failReads = true)
        service.store = store
        service.loadCosmeticsData()
        val uuid = UUID.randomUUID()

        service.unlockPersisted(uuid, "crown") shouldBe false

        service.getUnlockedCosmetics(uuid) shouldBe emptySet()
    }

    test("after a successful load the flush writes the state") {
        val uuid = UUID.randomUUID()
        val store = FakeArtifactStore(cosmeticsContent = """{"$uuid":{"unlocked":["crown"]}}""")
        service.store = store
        service.loadCosmeticsData()

        service.flush()

        store.writes.single() shouldContain "crown"
    }

    test("a first start with nothing stored yet counts as loaded") {
        val store = FakeArtifactStore(cosmeticsContent = null)
        service.store = store
        service.loadCosmeticsData()
        service.equipCosmetic(playerOf(UUID.randomUUID()), "hat", "crown")

        service.flush()

        store.writes.size shouldBe 1
    }
})

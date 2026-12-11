package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.bukkit.entity.Player
import java.util.UUID

/** A store whose read waits until the test hands it the stored content: the load stays pending meanwhile. */
private class GatedArtifactStore : ArtifactStore {
    val content = CompletableDeferred<String?>()
    override fun isConfigured(): Boolean = true
    override suspend fun read(): String? = content.await()
    override suspend fun write(content: String) = Unit
}

/** The data load is deferred: a give or an equip made while it runs must survive it, merged with the stored data. */
class CosmeticsDeferredLoadSpec : FunSpec({
    val service = CosmeticsPersistenceService
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val originalWriter = service.writer
    val originalStore = service.store
    val originalResolver = service.keyResolver
    val originalLookup = service.categoryLookup

    beforeSpec {
        service.writer = CoalescingWriter(scope, windowMillis = { 0L }, write = { true }, pause = { awaitCancellation() })
        service.keyResolver = { it.toString() }
        service.categoryLookup = { null }
    }
    afterSpec {
        service.writer = originalWriter
        service.store = originalStore
        service.keyResolver = originalResolver
        service.categoryLookup = originalLookup
        scope.cancel()
    }

    fun playerOf(uuid: UUID): Player = mockk { every { uniqueId } returns uuid }

    suspend fun loadWhile(stored: String, duringLoad: () -> Unit) = coroutineScope {
        val store = GatedArtifactStore()
        service.store = store
        val load = launch(Dispatchers.Unconfined) { service.loadCosmeticsData() }
        duringLoad()
        store.content.complete(stored)
        load.join()
    }

    test("a cosmetic given during the load is kept next to the stored ones") {
        val uuid = UUID.randomUUID()

        loadWhile("""{"$uuid":{"unlocked":["crown"]}}""") { service.unlockCosmetic(uuid, "wings") }

        service.getUnlockedCosmetics(uuid) shouldBe setOf("crown", "wings")
    }

    test("a cosmetic equipped during the load wins its category, the other stored categories stay") {
        val uuid = UUID.randomUUID()
        val stored = """{"$uuid":{"active":{"hat":"crown","back":"cape"}}}"""

        loadWhile(stored) { service.equipCosmetic(playerOf(uuid), "hat", "halo") }

        service.getActiveCosmetics(uuid.toString()) shouldBe mapOf("hat" to "halo", "back" to "cape")
    }

    test("a cosmetic taken away during the load is gone even though the stored data still has it") {
        val uuid = UUID.randomUUID()
        service.unlockCosmetic(uuid, "crown")

        loadWhile("""{"$uuid":{"unlocked":["crown","cape"]}}""") { service.revokeCosmetic(uuid, "crown") }

        service.getUnlockedCosmetics(uuid) shouldBe setOf("cape")
    }

    test("the stored data stays authoritative for every player nothing happened to during the load") {
        val untouched = UUID.randomUUID()
        val other = UUID.randomUUID()

        loadWhile("""{"$untouched":{"unlocked":["crown"]}}""") { service.unlockCosmetic(other, "wings") }

        service.getUnlockedCosmetics(untouched) shouldBe setOf("crown")
        service.getUnlockedCosmetics(other) shouldBe setOf("wings")
    }
})

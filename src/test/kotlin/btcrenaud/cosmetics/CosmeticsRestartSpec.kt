package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import org.bukkit.entity.Player
import java.util.UUID

/** An extension reload is shutdown() then initialize(): the service must work again afterwards. */
class CosmeticsRestartSpec : FunSpec({
    val service = CosmeticsPersistenceService
    val originalStore = service.store
    afterSpec { service.store = originalStore }

    test("after shutdown and start, the data loads again") {
        val uuid = UUID.randomUUID()
        service.store = FakeArtifactStore(cosmeticsContent = """{"$uuid":{"unlocked":["crown"]}}""")

        service.shutdown()
        service.start()
        service.loadDataAsync().join()

        service.getUnlockedCosmetics(uuid) shouldBe setOf("crown")
    }

    // PER-4
    test("after a restart, the unlocks, the active choices and three equipped cosmetics are kept") {
        val uuid = UUID.randomUUID()
        val player = mockk<Player> { every { uniqueId } returns uuid }
        val originalResolver = service.keyResolver
        val originalLookup = service.categoryLookup
        service.keyResolver = { it.toString() }
        service.categoryLookup = { it }
        try {
            service.store = FakeArtifactStore(cosmeticsContent = "{}")
            service.shutdown()
            service.start()
            service.loadDataAsync().join()

            listOf("crown", "halo", "cloak", "spark").forEach { service.unlockCosmetic(uuid, it) }
            service.equipCosmetic(player, "hat", "crown")
            service.equipCosmetic(player, "hat", "halo") // the second choice of a category replaces the first
            service.equipCosmetic(player, "back", "cloak")
            service.equipCosmetic(player, "aura", "spark")
            val beforeRestart = FakeArtifactStore(cosmeticsContent = "{}")
            service.store = beforeRestart
            service.shutdown()

            // The restart reads the stored artifact only: the memory is emptied first so nothing can survive from before.
            service.start()
            service.store = FakeArtifactStore(cosmeticsContent = "{}")
            service.loadDataAsync().join()
            service.getUnlockedCosmetics(uuid) shouldBe emptySet()
            service.getActiveCosmetics(player) shouldBe emptyMap()

            service.store = FakeArtifactStore(cosmeticsContent = beforeRestart.writes.last())
            service.loadDataAsync().join()

            service.getUnlockedCosmetics(uuid) shouldBe setOf("crown", "halo", "cloak", "spark")
            service.getActiveCosmetics(player) shouldBe mapOf("hat" to "halo", "back" to "cloak", "aura" to "spark")
        } finally {
            service.keyResolver = originalResolver
            service.categoryLookup = originalLookup
        }
    }

    test("after shutdown and start, the writer is a fresh one on a live scope") {
        service.store = FakeArtifactStore(cosmeticsContent = null)
        val before = service.writer

        service.shutdown()
        service.start()

        service.writer shouldNotBe before
    }

    test("start on a service that was not shut down keeps its writer") {
        val before = service.writer

        service.start()

        service.writer shouldBe before
    }
})

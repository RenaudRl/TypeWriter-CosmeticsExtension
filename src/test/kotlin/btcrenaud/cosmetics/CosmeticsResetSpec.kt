package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.bukkit.entity.Player
import java.util.UUID

/** 5.4 / 5.5: a reset leaves no entry behind, whichever key the active cosmetics were stored under. */
class CosmeticsResetSpec : FunSpec({
    val service = CosmeticsPersistenceService
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val originalWriter = service.writer
    val originalResolver = service.keyResolver

    beforeSpec {
        service.writer = CoalescingWriter(scope, windowMillis = { 0L }, write = { true }, pause = { awaitCancellation() })
    }
    afterSpec {
        service.writer = originalWriter
        service.keyResolver = originalResolver
        scope.cancel()
    }

    fun playerOf(uuid: UUID): Player = mockk { every { uniqueId } returns uuid }

    test("reset with the UUID as key removes unlocks and active cosmetics") {
        val uuid = UUID.randomUUID()
        service.keyResolver = { it.toString() }
        service.equipCosmetic(playerOf(uuid), "hat", "crown")
        service.unlockCosmetic(uuid, "crown")

        service.resetCosmetics(uuid)

        service.getUnlockedCosmetics(uuid) shouldBe emptySet()
        service.getActiveCosmetics(uuid.toString()) shouldBe emptyMap()
    }

    test("reset with a ProfileID distinct from the UUID leaves no active cosmetic under the profile key") {
        val uuid = UUID.randomUUID()
        val profileKey = "profile-${UUID.randomUUID()}"
        service.keyResolver = { if (it == uuid) profileKey else it.toString() }
        service.equipCosmetic(playerOf(uuid), "hat", "crown")
        service.unlockCosmetic(uuid, "crown")

        service.resetCosmetics(uuid)

        service.getUnlockedCosmetics(uuid) shouldBe emptySet()
        service.getActiveCosmetics(profileKey) shouldBe emptyMap()
    }
})

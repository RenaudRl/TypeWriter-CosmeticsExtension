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

/** The drawing task asks the active cosmetics of a player at every tick: the storage key behind them, a call into the profiles extension, is not resolved each time. */
class ProfileKeyAtTickSpec : FunSpec({
    val service = CosmeticsPersistenceService
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val originalWriter = service.writer
    val originalResolver = service.keyResolver
    val tick = 50_000_000L

    beforeSpec { service.writer = CoalescingWriter(scope, windowMillis = { 0L }, write = { true }, pause = { awaitCancellation() }) }
    afterSpec {
        service.writer = originalWriter
        service.keyResolver = originalResolver
        scope.cancel()
    }

    fun playerOf(uuid: UUID): Player = mockk { every { uniqueId } returns uuid }

    test("perf: the key of a player is resolved 10 times in 200 ticks, where it was resolved at each tick, and the cosmetics read are the same") {
        val uuid = UUID.randomUUID()
        val player = playerOf(uuid)
        var resolved = 0
        service.keyResolver = { resolved++; "profile-$it" }
        service.equipCosmetic(player, "hat", "crown")
        resolved = 0

        val seen = (0 until 200).map { service.getActiveCosmeticsAtTick(player, it * tick) }

        seen.all { it == mapOf("hat" to "crown") } shouldBe true
        resolved shouldBe 10
        service.forgetTickKey(uuid)
    }

    test("a profile switch is seen by the drawing within a second, and a forgotten player is resolved again at once") {
        val uuid = UUID.randomUUID()
        val player = playerOf(uuid)
        var key = "profile-a-$uuid"
        service.keyResolver = { key }
        service.equipCosmetic(player, "hat", "crown")
        service.getActiveCosmeticsAtTick(player, 0) shouldBe mapOf("hat" to "crown")

        key = "profile-b-$uuid"

        service.getActiveCosmeticsAtTick(player, 19 * tick) shouldBe mapOf("hat" to "crown")
        service.getActiveCosmeticsAtTick(player, 20 * tick) shouldBe emptyMap()
        key = "profile-a-$uuid"
        service.forgetTickKey(uuid)
        service.getActiveCosmeticsAtTick(player, 21 * tick) shouldBe mapOf("hat" to "crown")
        service.forgetTickKey(uuid)
    }
})
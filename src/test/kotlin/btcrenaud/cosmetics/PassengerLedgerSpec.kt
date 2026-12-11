package btcrenaud.cosmetics

import btcrenaud.cosmetics.service.PassengerLedger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.util.UUID

/**
 * A client keeps one passenger list per vehicle and every SetPassengers packet replaces it. The attached cosmetics and the
 * nameplate both ride the player's entity, so each sends the union of what everybody claimed instead of its own list.
 */
class PassengerLedgerSpec : FunSpec({
    val viewer = UUID.fromString("00000000-0000-0000-0000-000000000001")
    val player = 42

    fun PassengerLedger.claim(source: String, vararg ids: Int, vehicle: Int = player, viewerId: UUID = viewer) =
        claim(viewerId, vehicle, source, ids).toList()

    test("3.20 the cosmetics and the nameplate both ride the player: each claim answers with the union of the two") {
        val ledger = PassengerLedger()

        ledger.claim("cosmetics", 10, 11) shouldBe listOf(10, 11)
        ledger.claim("nameplate", 20, 21) shouldBe listOf(10, 11, 20, 21)
    }

    test("3.20 a nameplate that is rebuilt keeps the cosmetics, and drops only its own old displays") {
        val ledger = PassengerLedger()
        ledger.claim("cosmetics", 10)
        ledger.claim("nameplate", 20, 21)

        ledger.claim("nameplate", 22) shouldBe listOf(10, 22)
    }

    test("3.20 cosmetics that are added, then removed, leave the nameplate in place") {
        val ledger = PassengerLedger()
        ledger.claim("nameplate", 20, 21)

        ledger.claim("cosmetics", 10) shouldBe listOf(10, 20, 21)
        ledger.claim("cosmetics") shouldBe listOf(20, 21)
    }

    test("3.20 when the last claim is released nobody rides the player, and nothing is left behind") {
        val ledger = PassengerLedger()
        ledger.claim("cosmetics", 10)
        ledger.claim("nameplate", 20)

        ledger.release(viewer, player, "cosmetics").toList() shouldBe listOf(20)
        ledger.release(viewer, player, "nameplate").toList() shouldBe emptyList()
        ledger.passengersOf(viewer, player).toList() shouldBe emptyList()
    }

    test("3.20 the viewers and the vehicles do not share their lists") {
        val ledger = PassengerLedger()
        val other = UUID.fromString("00000000-0000-0000-0000-000000000002")
        ledger.claim("cosmetics", 10)

        ledger.claim("nameplate", 20, viewerId = other) shouldBe listOf(20)
        ledger.claim("nameplate", 30, vehicle = 7) shouldBe listOf(30)
        ledger.passengersOf(viewer, player).toList() shouldBe listOf(10)
    }

    test("3.20 an id claimed by two sources is listed once, and the order does not depend on who claimed first") {
        val first = PassengerLedger()
        val second = PassengerLedger()
        first.claim("cosmetics", 10, 11)
        first.claim("nameplate", 11, 20)
        second.claim("nameplate", 11, 20)
        second.claim("cosmetics", 10, 11)

        first.passengersOf(viewer, player).toList() shouldBe listOf(10, 11, 20)
        second.passengersOf(viewer, player).toList() shouldBe listOf(10, 11, 20)
    }

    test("3.21 what a queued send carries is the union of the moment it runs, so a later claim of another source is not erased") {
        val ledger = PassengerLedger()
        val queue = mutableListOf<Runnable>()
        val sent = mutableListOf<List<Int>>()

        ledger.claimThenSend(viewer, player, "cosmetics", intArrayOf(10), queue::add) { sent += it.toList() }
        ledger.claim("nameplate", 20)
        queue.forEach(Runnable::run)

        sent shouldBe listOf(listOf(10, 20))
    }

    test("3.20 the ledger keeps its own copy of what a source claimed, and forgets a viewer who left") {
        val ledger = PassengerLedger()
        val ids = intArrayOf(10, 11)
        ledger.claim(viewer, player, "cosmetics", ids)
        ids[0] = 99

        ledger.passengersOf(viewer, player).toList() shouldBe listOf(10, 11)
        ledger.forget(viewer)
        ledger.passengersOf(viewer, player).toList() shouldBe emptyList()
    }
})

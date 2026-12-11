package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachVisibility
import btcrenaud.cosmetics.attach.FlightHold
import btcrenaud.cosmetics.attach.PlayerAttachState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** attached cosmetics leave while the player flies (elytra or creative flight) and come back after the landing. */
class FlightHoldSpec : FunSpec({
    val delay = 10

    test("3.29 the cosmetics are held for as long as the flight lasts") {
        val hold = FlightHold()

        (0L..100L).forEach { tick -> hold.holds(inFlight = true, tick = tick, returnDelayTicks = delay) shouldBe true }
    }

    test("3.29 a player who never flew (a jump or a fall is not a flight) is never held") {
        val hold = FlightHold()

        (0L..100L).forEach { tick -> hold.holds(inFlight = false, tick = tick, returnDelayTicks = delay) shouldBe false }
    }

    test("3.29 the cosmetics come back once the return delay has passed after the landing, and not before") {
        val hold = FlightHold()
        hold.holds(inFlight = true, tick = 100, returnDelayTicks = delay)

        (101L..109L).forEach { tick -> hold.holds(inFlight = false, tick = tick, returnDelayTicks = delay) shouldBe true }
        hold.holds(inFlight = false, tick = 110, returnDelayTicks = delay) shouldBe false
        hold.holds(inFlight = false, tick = 111, returnDelayTicks = delay) shouldBe false
    }

    test("3.29 taking off again inside the return delay starts a new delay from the new landing") {
        val hold = FlightHold()
        hold.holds(inFlight = true, tick = 100, returnDelayTicks = delay)
        hold.holds(inFlight = false, tick = 105, returnDelayTicks = delay) shouldBe true

        hold.holds(inFlight = true, tick = 106, returnDelayTicks = delay) shouldBe true

        hold.holds(inFlight = false, tick = 115, returnDelayTicks = delay) shouldBe true
        hold.holds(inFlight = false, tick = 116, returnDelayTicks = delay) shouldBe false
    }

    test("3.29 a return delay of 0 brings them back at the first tick on the ground") {
        val hold = FlightHold()
        hold.holds(inFlight = true, tick = 100, returnDelayTicks = 0)

        hold.holds(inFlight = false, tick = 101, returnDelayTicks = 0) shouldBe false
    }

    test("3.29 a tick counter that restarts (a respawn) forgets the flight instead of holding for ever") {
        val hold = FlightHold()
        hold.holds(inFlight = true, tick = 5_000, returnDelayTicks = delay)

        hold.holds(inFlight = false, tick = 3, returnDelayTicks = delay) shouldBe false
        hold.holds(inFlight = false, tick = 4, returnDelayTicks = delay) shouldBe false
    }

    test("3.29 the lifecycle table draws nothing for a player held for a flight, and everything again after") {
        val alive = PlayerAttachState(online = true, dead = false, invisible = false, spectator = false)

        AttachVisibility.drawn(alive.copy(inFlight = true)) shouldBe false
        AttachVisibility.drawn(alive.copy(inFlight = false)) shouldBe true
    }
})

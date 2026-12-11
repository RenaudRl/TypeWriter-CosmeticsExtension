package btcrenaud.cosmetics

import btcrenaud.cosmetics.service.SyncReason
import btcrenaud.cosmetics.service.ViewerFingerprint
import btcrenaud.cosmetics.service.ViewerSyncGate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.util.UUID

/**
 * The sync of a viewer runs on a change, on request, and as a slow safety net, not every 250 ms; the fingerprint it
 * compares is only computed when the version of the sessions moved or once per recheck period, not at every tick.
 */
class ViewerSyncGateSpec : FunSpec({
    val tick = 50_000_000L
    val safetyNet = 40 * tick
    val minInterval = 5 * tick
    val viewer = UUID.fromString("00000000-0000-0000-0000-000000000001")

    class Run(val passes: List<Pair<Int, SyncReason>>, val fingerprints: Int)

    // The tracking task asks at every tick: the gate says whether to compute the fingerprint, then what the sync does.
    fun run(gate: ViewerSyncGate, ticks: IntRange, version: (Int) -> Long = { 0L }, fingerprint: (Int) -> Long = { 7L }, id: UUID = viewer): Run {
        var computed = 0
        val passes = ticks.mapNotNull { t ->
            if (!gate.check(id, version(t), t * tick, minInterval, safetyNet, minInterval)) return@mapNotNull null
            computed++
            gate.admit(id, fingerprint(t), version(t), t * tick, safetyNet, minInterval)?.let { t to it }
        }
        return Run(passes, computed)
    }

    test("perf: an idle viewer is synced once on arrival and then every 2 s, 10 passes in 20 s where it was 80 (every 250 ms)") {
        val gate = ViewerSyncGate()
        val every250ms = 20 * 4

        val ran = run(gate, 0 until 400).passes

        ran.first() shouldBe (0 to SyncReason.CHANGED)
        ran.drop(1).map { it.second }.toSet() shouldBe setOf(SyncReason.SAFETY_NET)
        ran.map { it.first }.drop(1) shouldBe listOf(40, 80, 120, 160, 200, 240, 280, 320, 360)
        ran.size shouldBeLessThanOrEqual every250ms / 8
    }

    test("perf: the fingerprint of an idle viewer is computed once per recheck period, 80 times in 400 ticks, where it was computed at every tick") {
        val ran = run(ViewerSyncGate(), 0 until 400)

        ran.fingerprints shouldBe 80
    }

    test("a change of the sessions is looked at the tick it happens, and runs a pass once the minimum interval allows it") {
        val gate = ViewerSyncGate()

        val ran = run(gate, 0 until 30, version = { t -> if (t < 12) 0L else 1L }, fingerprint = { t -> if (t < 12) 1L else 2L })

        ran.passes shouldBe listOf(0 to SyncReason.CHANGED, 12 to SyncReason.CHANGED)
    }

    test("perf: owners at the edge of the radius that change the fingerprint at every tick, under the same version, run a pass every 5 ticks, 6 in 30 ticks where it was 30") {
        val gate = ViewerSyncGate()

        val ran = run(gate, 0 until 30, fingerprint = { t -> t.toLong() })

        ran.passes.map { it.first } shouldBe listOf(0, 5, 10, 15, 20, 25)
    }

    test("a change under the same version that the minimum interval refused is kept, and passes as soon as it allows, with no other change") {
        val gate = ViewerSyncGate()
        gate.admit(viewer, 7L, 0L, 0, safetyNet, minInterval) shouldBe SyncReason.CHANGED

        // A radius crossing at tick 2, within 5 ticks of the pass at tick 0: refused, kept, and let through at tick 5 though nothing else changed.
        gate.admit(viewer, 9L, 0L, 2 * tick, safetyNet, minInterval) shouldBe null
        gate.check(viewer, 0L, 4 * tick, minInterval, safetyNet, minInterval) shouldBe false
        gate.check(viewer, 0L, 5 * tick, minInterval, safetyNet, minInterval) shouldBe true
        gate.admit(viewer, 9L, 0L, 5 * tick, safetyNet, minInterval) shouldBe SyncReason.CHANGED
        gate.admit(viewer, 9L, 0L, 6 * tick, safetyNet, minInterval) shouldBe null
    }

    test("a change the registry announced (equipped cosmetic, return from flight) passes at once, within the minimum interval") {
        val gate = ViewerSyncGate()
        gate.admit(viewer, 7L, 0L, 0, safetyNet, minInterval) shouldBe SyncReason.CHANGED

        gate.check(viewer, 1L, 2 * tick, minInterval, safetyNet, minInterval) shouldBe true
        gate.admit(viewer, 9L, 1L, 2 * tick, safetyNet, minInterval) shouldBe SyncReason.CHANGED
    }

    test("a request to sync (the client started tracking an owner) runs the next pass at once, once") {
        val gate = ViewerSyncGate()
        run(gate, 0 until 2)

        gate.markDirty(viewer)

        run(gate, 2 until 15).passes shouldBe listOf(2 to SyncReason.CHANGED)
    }

    test("a request for a viewer the gate has never seen is not lost: his first pass runs anyway") {
        val gate = ViewerSyncGate()

        gate.markDirty(viewer)

        run(gate, 0 until 3).passes shouldBe listOf(0 to SyncReason.CHANGED)
    }

    test("a pass that failed is asked for again: marked dirty, it runs again after the minimum interval though nothing changed") {
        val gate = ViewerSyncGate()
        run(gate, 0 until 1)

        gate.markDirty(viewer, urgent = false)

        run(gate, 1 until 10).passes shouldBe listOf(5 to SyncReason.CHANGED)
    }

    test("the clock of the safety net only moves when a pass runs, so looking at every tick does not postpone it for ever") {
        val gate = ViewerSyncGate()
        run(gate, 0 until 1)

        gate.admit(viewer, 7L, 0L, 39 * tick, safetyNet, minInterval) shouldBe null
        gate.admit(viewer, 7L, 0L, 40 * tick, safetyNet, minInterval) shouldBe SyncReason.SAFETY_NET
        gate.admit(viewer, 7L, 0L, 41 * tick, safetyNet, minInterval) shouldBe null
    }

    test("each viewer has his own clock, and a forgotten viewer is synced again at once") {
        val gate = ViewerSyncGate()
        val other = UUID.fromString("00000000-0000-0000-0000-000000000002")

        gate.admit(viewer, 7L, 0L, 0, safetyNet, minInterval) shouldBe SyncReason.CHANGED
        gate.admit(other, 7L, 0L, 10 * tick, safetyNet, minInterval) shouldBe SyncReason.CHANGED
        gate.admit(viewer, 7L, 0L, 20 * tick, safetyNet, minInterval) shouldBe null
        gate.forget(viewer)
        gate.check(viewer, 0L, 21 * tick, minInterval, safetyNet, minInterval) shouldBe true
        gate.admit(viewer, 7L, 0L, 21 * tick, safetyNet, minInterval) shouldBe SyncReason.CHANGED
        gate.admit(other, 7L, 0L, 22 * tick, safetyNet, minInterval) shouldBe null
    }
    test("the fingerprint is the same for the same entities in any order, and differs when one comes, goes or has its tracker rebuilt") {
        fun of(vararg entities: Pair<Int, Int>) = ViewerFingerprint().also { print -> entities.forEach { (id, generation) -> print.add(id, generation) } }.value

        of(1 to 0, 2 to 0, 3 to 1) shouldBe of(3 to 1, 1 to 0, 2 to 0)
        of(1 to 0, 2 to 0) shouldNotBe of(1 to 0, 2 to 0, 3 to 0)
        of(1 to 0, 2 to 0) shouldNotBe of(1 to 0)
        of(1 to 0, 2 to 0) shouldNotBe of(1 to 0, 2 to 1)
        of(1 to 0, 2 to 0) shouldNotBe of(1 to 0, 3 to 0)
        of() shouldBe 0L
    }
})

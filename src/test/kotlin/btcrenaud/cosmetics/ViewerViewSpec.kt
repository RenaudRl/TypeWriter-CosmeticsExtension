package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachEntityFactory
import btcrenaud.cosmetics.attach.AttachRig
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.AttachStyle
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.UnspawnedEntity
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.service.ActiveCosmetic
import btcrenaud.cosmetics.service.CosmeticSessions
import btcrenaud.cosmetics.service.SyncReason
import btcrenaud.cosmetics.service.ViewerSyncGate
import btcrenaud.cosmetics.service.ViewerView
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.mockk
import java.util.UUID
import org.bukkit.entity.Player

/** What a viewer is shown, as the fingerprint that triggers his sync sees it: every change of it must run a pass, nothing else may. */
class ViewerViewSpec : FunSpec({
    val overworld = UUID.nameUUIDFromBytes("overworld".toByteArray())
    val nether = UUID.nameUUIDFromBytes("nether".toByteArray())
    val radius = 48
    val noGeneration: (com.typewritermc.engine.paper.entry.entity.FakeEntity) -> Int = { 0 }

    fun viewerAt(x: Double, world: UUID = overworld, id: UUID = UUID.nameUUIDFromBytes("viewer".toByteArray())) =
        ViewerView(id, world, Vec3(x, 64.0, 0.0), radius)

    // A FLOAT cosmetic whose owner stands at x = 0, drawn by one entity of the given id.
    fun floating(entityId: Int, world: UUID = overworld, owner: Player = mockk(relaxed = true)): ActiveCosmetic {
        val entities = RecordingEntities(firstId = entityId)
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.FLOAT))
        val pose = PlayerPose(0.0, 64.0, 0.0, 0f)
        // A teleported FLOAT: one that cannot ride its owner.
        val factory = AttachEntityFactory({ entities.pending() }, { _, _ -> }, { false })
        val rig = AttachRig.spawn(AttachMode.FLOAT, settings, AttachStyle.of(AttachMode.FLOAT, settings, 1), pose, "w", 0, factory)
        return ActiveCosmetic("drone", owner, rig.entities, CosmeticDefinitionEntry(), world, entityId, rig).also { it.publishOwnerPosition(pose) }
    }

    val ownerId = UUID.nameUUIDFromBytes("owner".toByteArray())

    test("a viewer who walks into the radius of an attached cosmetic changes his fingerprint, and back out") {
        val sessions = CosmeticSessions().also { it.put(ownerId, "orbit", floating(500)) }

        val far = viewerAt(100.0).fingerprint(sessions, noGeneration)
        val near = viewerAt(10.0).fingerprint(sessions, noGeneration)

        far shouldBe 0L
        near shouldNotBe far
        viewerAt(100.0).fingerprint(sessions, noGeneration) shouldBe far
    }

    test("an owner who equips or takes off a cosmetic, or leaves for another world, changes what a viewer is shown") {
        val sessions = CosmeticSessions()
        val view = viewerAt(10.0)
        val empty = view.fingerprint(sessions, noGeneration)

        sessions.put(ownerId, "orbit", floating(500))
        val worn = view.fingerprint(sessions, noGeneration)
        sessions.put(ownerId, "drone", floating(600))
        val wornTwo = view.fingerprint(sessions, noGeneration)
        sessions.remove(ownerId, "drone")
        val backToOne = view.fingerprint(sessions, noGeneration)
        sessions.remove(ownerId, "orbit")

        setOf(empty, worn, wornTwo).size shouldBe 3
        backToOne shouldBe worn
        view.fingerprint(sessions, noGeneration) shouldBe empty
        viewerAt(10.0, world = nether).fingerprint(CosmeticSessions().also { it.put(ownerId, "orbit", floating(500)) }, noGeneration) shouldBe 0L
    }

    test("a cosmetic cut for a flight, then given back, runs a sync at the cut and another at the return, so the other players see it again") {
        // The flight cut removes the session (removeCosmetic) and the tracking task builds a new rig when the player lands: new entities.
        val sessions = CosmeticSessions().also { it.put(ownerId, "drone", floating(500)) }
        val view = viewerAt(10.0)
        val gate = ViewerSyncGate()
        val tick = 50_000_000L
        val viewerId = UUID.nameUUIDFromBytes("viewer".toByteArray())
        val safetyNet = 40 * tick
        val minInterval = 5 * tick

        // The tracking task asks at each tick: the gate looks at the fingerprint when the sessions changed, and lets a pass through after the minimum interval.
        fun pass(at: Long): SyncReason? =
            if (gate.check(viewerId, sessions.version, at * tick, minInterval, safetyNet, minInterval)) {
                gate.admit(viewerId, view.fingerprint(sessions, noGeneration), sessions.version, at * tick, safetyNet, minInterval)
            } else {
                null
            }

        pass(0) shouldBe SyncReason.CHANGED
        (1L..9L).mapNotNull { pass(it) } shouldBe emptyList()

        sessions.remove(ownerId, "drone")
        pass(10) shouldBe SyncReason.CHANGED
        (11L..19L).mapNotNull { pass(it) } shouldBe emptyList()

        sessions.put(ownerId, "drone", floating(700))
        pass(20) shouldBe SyncReason.CHANGED
        view.fingerprint(sessions, noGeneration) shouldNotBe 0L
    }
    test("the owner always sees his own, however far the radius would put him from himself") {
        val sessions = CosmeticSessions().also { it.put(ownerId, "orbit", floating(500)) }

        viewerAt(1000.0, id = ownerId).fingerprint(sessions, noGeneration) shouldNotBe 0L
    }

    test("a rebuilt tracker changes the fingerprint of a model that rides its owner, so its displays are mounted again, and of no other") {
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.BONE))
        val factory = AttachEntityFactory({ UnspawnedEntity(DisplayDrawnEntity(intArrayOf(101, 102))) }, { _, _ -> }, { true })
        val rig = AttachRig.spawn(AttachMode.BONE, settings, AttachStyle.of(AttachMode.BONE, settings, 1), PlayerPose(0.0, 64.0, 0.0, 0f), "w", 0, factory)
        val bag = ActiveCosmetic("bag", mockk<Player>(relaxed = true), rig.entities, CosmeticDefinitionEntry(), overworld, 42, rig).also { it.publishOwnerPosition(PlayerPose(0.0, 64.0, 0.0, 0f)) }
        val sessions = CosmeticSessions().also { it.put(ownerId, "pack", bag); it.put(ownerId, "drone", floating(500)) }
        val view = viewerAt(10.0)

        val before = view.fingerprint(sessions) { 1 }
        val rebuilt = view.fingerprint(sessions) { 2 }

        rebuilt shouldNotBe before
        // The generation of an entity that is teleported, not carried, is not asked: the drone alone does not change with it.
        val droneOnly = CosmeticSessions().also { it.put(ownerId, "drone", floating(500)) }
        view.fingerprint(droneOnly) { 1 } shouldBe view.fingerprint(droneOnly) { 2 }
    }

    test("a player who wears a riding category is known as having riders, one who wears nothing or only teleported ones is not") {
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.BONE))
        val factory = AttachEntityFactory({ UnspawnedEntity(DisplayDrawnEntity(intArrayOf(101))) }, { _, _ -> }, { true })
        val rig = AttachRig.spawn(AttachMode.BONE, settings, AttachStyle.of(AttachMode.BONE, settings, 1), PlayerPose(0.0, 64.0, 0.0, 0f), "w", 0, factory)
        val bag = ActiveCosmetic("bag", mockk<Player>(relaxed = true), rig.entities, CosmeticDefinitionEntry(), overworld, 42, rig)
        val sessions = CosmeticSessions()
        val bagger = UUID.nameUUIDFromBytes("bagger".toByteArray())

        sessions.hasRider(bagger) shouldBe false
        sessions.put(bagger, "drone", floating(500))
        sessions.hasRider(bagger) shouldBe false
        sessions.put(bagger, "pack", bag)
        sessions.hasRider(bagger) shouldBe true
    }

    test("perf: ten viewers who see ten attached cosmetics and stand still look at 5 fingerprints each in 10 s and run 50 syncs, where one every 250 ms ran 400") {
        val sessions = CosmeticSessions()
        val owners = (1..10).map { UUID.nameUUIDFromBytes("owner$it".toByteArray()) }
        owners.forEachIndexed { index, id -> sessions.put(id, "orbit", floating(1000 + index)) }
        val gate = ViewerSyncGate()
        val tick = 50_000_000L
        val safetyNet = 40 * tick
        val minInterval = 5 * tick
        val beforeEvery250ms = 10 * 4 * 10
        var ran = 0
        var fingerprints = 0

        (0 until 200).forEach { t ->
            owners.forEach { viewer ->
                if (!gate.check(viewer, sessions.version, t * tick, minInterval, safetyNet, minInterval)) return@forEach
                fingerprints++
                val view = ViewerView(viewer, overworld, Vec3(5.0, 64.0, 0.0), radius)
                if (gate.admit(viewer, view.fingerprint(sessions, noGeneration), sessions.version, t * tick, safetyNet, minInterval) != null) ran++
            }
        }

        ran shouldBeLessThanOrEqual 50
        ran shouldBeLessThanOrEqual beforeEvery250ms / 8
        // One look every 5 ticks per viewer, 400 in all, where the fingerprint of every session was taken at each of the 2000 viewer-ticks.
        fingerprints shouldBeLessThanOrEqual 10 * 200 / 5
    }

    test("a viewer who walks into view is synced within the minimum interval of the tick he gets there") {
        val sessions = CosmeticSessions().also { it.put(ownerId, "orbit", floating(500)) }
        val gate = ViewerSyncGate()
        val tick = 50_000_000L
        val safetyNet = 40 * tick
        val minInterval = 5 * tick
        val viewer = UUID.nameUUIDFromBytes("walker".toByteArray())

        // Out of range for 7 ticks, then within it: the first pass is the arrival tick 0; the walker crosses the radius at tick 7, and the recheck sees it at tick 10.
        val passes = (0 until 14).mapNotNull { t ->
            val x = if (t < 7) 100.0 else 30.0
            if (!gate.check(viewer, sessions.version, t * tick, minInterval, safetyNet, minInterval)) return@mapNotNull null
            val view = ViewerView(viewer, overworld, Vec3(x, 64.0, 0.0), radius)
            gate.admit(viewer, view.fingerprint(sessions, noGeneration), sessions.version, t * tick, safetyNet, minInterval)?.let { t to it }
        }

        passes shouldBe listOf(0 to SyncReason.CHANGED, 10 to SyncReason.CHANGED)
    }

    test("a cosmetic already shown stays until its owner is beyond the radius plus the margin, and one not shown yet needs the radius itself") {
        val sessions = CosmeticSessions().also { it.put(ownerId, "orbit", floating(500)) }
        fun fingerprintAt(x: Double, alreadyShown: Boolean, margin: Int = 4) =
            ViewerView(UUID.nameUUIDFromBytes("viewer".toByteArray()), overworld, Vec3(x, 64.0, 0.0), radius, margin, seen = { _, _ -> alreadyShown }).fingerprint(sessions, noGeneration)

        // The owner stands at x = 0, the radius is 48 and the margin 4.
        fingerprintAt(50.0, alreadyShown = false) shouldBe 0L
        fingerprintAt(50.0, alreadyShown = true) shouldNotBe 0L
        fingerprintAt(52.0, alreadyShown = true) shouldNotBe 0L
        fingerprintAt(53.0, alreadyShown = true) shouldBe 0L
        fingerprintAt(50.0, alreadyShown = true, margin = 0) shouldBe 0L
    }

    test("perf: two players who walk to and fro across the radius at each tick run 1 sync in 200 ticks with the margin and the minimum interval, where it was one at almost each tick") {
        fun syncs(margin: Int, minIntervalTicks: Int, recheckTicks: Int): Int {
            val sessions = CosmeticSessions().also { it.put(ownerId, "orbit", floating(500)) }
            val gate = ViewerSyncGate()
            val tick = 50_000_000L
            val viewer = UUID.nameUUIDFromBytes("edge".toByteArray())
            var shown = false
            var ran = 0
            (0 until 200).forEach { t ->
                if (!gate.check(viewer, sessions.version, t * tick, recheckTicks * tick, 40 * tick, minIntervalTicks * tick)) return@forEach
                // 47.5 blocks away, then 48.5: the owner steps across the radius at every tick.
                val x = if (t % 2 == 0) 47.5 else 48.5
                val view = ViewerView(viewer, overworld, Vec3(x, 64.0, 0.0), radius, margin, seen = { _, _ -> shown })
                val fingerprint = view.fingerprint(sessions, noGeneration)
                if (gate.admit(viewer, fingerprint, sessions.version, t * tick, 40 * tick, minIntervalTicks * tick) != null) {
                    ran++
                    shown = fingerprint != 0L
                }
            }
            return ran
        }

        val before = syncs(margin = 0, minIntervalTicks = 1, recheckTicks = 1)
        val after = syncs(margin = 4, minIntervalTicks = 5, recheckTicks = 5)

        before shouldBeGreaterThan 90
        after shouldBeLessThanOrEqual 6
    }
})

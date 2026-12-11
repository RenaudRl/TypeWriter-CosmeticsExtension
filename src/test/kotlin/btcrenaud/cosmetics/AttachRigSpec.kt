package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachEntityFactory
import btcrenaud.cosmetics.attach.AttachPlan
import btcrenaud.cosmetics.attach.AttachPoint
import btcrenaud.cosmetics.attach.AttachPose
import btcrenaud.cosmetics.attach.AttachRig
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.AttachStyle
import btcrenaud.cosmetics.attach.SendFilter
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.service.AttachDisplayProperties
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import com.typewritermc.entity.entries.data.minecraft.display.InterpolationDurationProperty
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.doubles.shouldBeLessThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlin.math.hypot

/** Task 3.7 (entities created per mode, teleport smoothing) and what the rig sends. */
class AttachRigSpec : FunSpec({
    val player = PlayerPose(10.0, 64.0, 20.0, 90f)

    fun settings(mode: AttachMode, build: (AttachSettings) -> AttachSettings = { it }) =
        build(AttachSettings.of(CosmeticCategoryEntry(attachMode = mode)))

    class Spawned(
        val rig: AttachRig,
        val models: RecordingEntities,
        val styled: MutableList<Pair<FakeEntity, AttachStyle>>,
        val heldIdle: List<FakeEntity>,
        /** Every glide set on a spawned model after its style: the number of ticks, in order. */
        val glides: List<Int>,
        /** The entity each of [glides] was set on. */
        val glided: List<FakeEntity>,
    )

    fun spawn(
        mode: AttachMode,
        settings: AttachSettings,
        trackingPeriod: Int = 2,
        sendEvery: Int = 1,
        filter: SendFilter = SendFilter(),
        animated: Boolean = true,
        // ORBIT and FLOAT ride their owner when they can (see the 3.34 tests); false keeps them teleported.
        rides: Boolean = false,
    ): Spawned {
        val models = RecordingEntities(firstId = 1000)
        val styled = mutableListOf<Pair<FakeEntity, AttachStyle>>()
        val heldIdle = mutableListOf<FakeEntity>()
        val glides = mutableListOf<Int>()
        val glided = mutableListOf<FakeEntity>()
        val factory = AttachEntityFactory(
            newModel = { models.pending() },
            applyStyle = { entity, style -> styled += entity to style },
            rideOwner = { mode == AttachMode.BONE || rides },
            holdIdle = { heldIdle += it; animated },
            glide = { entity, ticks -> glides += ticks; glided += entity },
        )
        val rig = AttachRig.spawn(mode, settings, AttachStyle.of(mode, settings, trackingPeriod, sendEvery), player, "world-id", tick = 0, factory, sendEvery, filter)
        return Spawned(rig, models, styled, heldIdle, glides, glided)
    }

    // --- 3.7 the number of entities created per mode ---

    test("3.7 every mode creates one model: ORBIT is a single model whose bones turn, not several entities") {
        AttachMode.entries.filter { it != AttachMode.NONE }.forEach { mode ->
            spawn(mode, settings(mode)).models.created.size shouldBe 1
        }
    }

    test("3.7 the cost counted against the cap is the one model of the category") {
        AttachPlan.COST shouldBe 1
    }

    test("3.7 the entity is spawned where its pose says, and ticked with each rig tick") {
        val settings = settings(AttachMode.ORBIT) { it.copy(offset = Vec3(0.5, 1.0, 0.0)) }
        val spawned = spawn(AttachMode.ORBIT, settings)

        val expected = AttachPose.at(AttachMode.ORBIT, settings, player, 0, 0)
        spawned.models.created.single().spawnedAt?.x shouldBe expected.x
        spawned.models.created.single().spawnedAt?.z shouldBe expected.z
        spawned.rig.tick(player, 1)
        spawned.models.created.single().ticks shouldBe 1
    }

    test("3.7 BONE is carried as a passenger and is never teleported") {
        val spawned = spawn(AttachMode.BONE, settings(AttachMode.BONE) { it.copy(offset = Vec3(1.0, 0.0, 0.0)) })

        (1L..5L).forEach { spawned.rig.tick(player, it) }

        spawned.rig.ridesOwner shouldBe true
        spawned.models.created.single().teleports shouldBe emptyList()
        spawned.models.created.single().ticks shouldBe 5
    }

    // A player who walks east by a third of a block each tick.
    fun walker(tick: Long) = PlayerPose(player.x + 0.3 * tick, player.y, player.z, player.bodyYaw)

    test("3.7 ORBIT and FLOAT that cannot ride are teleported to the pose of each tick that the player moved") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT).forEach { mode ->
            val settings = settings(mode) { it.copy(bobAmplitude = 0.5) }
            val spawned = spawn(mode, settings)

            (1L..6L).forEach { spawned.rig.tick(walker(it), it) }

            spawned.rig.ridesOwner shouldBe false
            val entity = spawned.models.created.single()
            entity.teleports.size shouldBe 6
            val last = AttachPose.at(mode, settings, walker(6), 6, 0)
            entity.teleports.last().x shouldBe last.x
            entity.teleports.last().y shouldBe last.y
            entity.teleports.last().z shouldBe last.z
        }
    }

    // --- perf: ORBIT and FLOAT are sent a position every N ticks, and glide over N ticks ---

    test("perf: ORBIT is sent a position every 4 ticks and FLOAT every 3 to a player who walks, against one every tick before") {
        listOf(AttachMode.ORBIT to 4, AttachMode.FLOAT to 3).forEach { (mode, every) ->
            val everyTick = spawn(mode, settings(mode), trackingPeriod = 1, sendEvery = 1)
            val throttled = spawn(mode, settings(mode), trackingPeriod = 1, sendEvery = every)

            (1L..24L).forEach { tick ->
                everyTick.rig.tick(walker(tick), tick)
                throttled.rig.tick(walker(tick), tick)
            }

            everyTick.models.created.single().teleports.size shouldBe 24
            throttled.models.created.single().teleports.size shouldBe 24 / every
        }
    }

    test("perf: a throttled model is sent the pose of the tick it is sent at, and ends on the player once he stops") {
        val settings = settings(AttachMode.ORBIT)
        val spawned = spawn(AttachMode.ORBIT, settings, trackingPeriod = 1, sendEvery = 4)
        val entity = spawned.models.created.single()

        (1L..8L).forEach { spawned.rig.tick(walker(it), it) }
        (9L..12L).forEach { spawned.rig.tick(walker(8), it) }

        // Sent at ticks 4 and 8, then nothing more: at tick 12 the pose is the one already sent.
        entity.teleports.map { it.x } shouldContainExactly listOf(walker(4).x, walker(8).x)
    }

    test("perf: a rig that ticks every 3 ticks and is asked to send every 4 sends every 6, which is what the display glides over") {
        val spawned = spawn(AttachMode.ORBIT, settings(AttachMode.ORBIT), trackingPeriod = 3, sendEvery = 4)

        (1L..8L).forEach { spawned.rig.tick(walker(it * 3), it * 3) }

        spawned.models.created.single().teleports.size shouldBe 4
        AttachStyle.of(AttachMode.ORBIT, settings(AttachMode.ORBIT), trackingPeriodTicks = 3, sendEveryTicks = 4).teleportTicks shouldBe 6
    }

    test("perf: the display glides over the sending interval for ORBIT and FLOAT only (at most 40 ticks, under the 59 a client accepts)") {
        AttachStyle.of(AttachMode.ORBIT, settings(AttachMode.ORBIT), 1, 4).teleportTicks shouldBe 4
        AttachStyle.of(AttachMode.FLOAT, settings(AttachMode.FLOAT), 1, 3).teleportTicks shouldBe 3
        AttachStyle.of(AttachMode.BONE, settings(AttachMode.BONE), 1, 4).teleportTicks shouldBe 0
        AttachStyle.of(AttachMode.FLOAT, settings(AttachMode.FLOAT), 40, 20).teleportTicks shouldBe 40
    }

    test("perf: ORBIT, FLOAT and FOLLOW have a sending period, brought back inside its bounds, and BONE has none") {
        fun every(mode: AttachMode, orbit: Int = 4, float: Int = 3, follow: Int = 2) = AttachPlan.sendEveryTicks(mode, orbit, float, follow)

        every(AttachMode.ORBIT) shouldBe 4
        every(AttachMode.FLOAT) shouldBe 3
        every(AttachMode.FOLLOW) shouldBe 2
        every(AttachMode.BONE) shouldBe 1
        every(AttachMode.ORBIT, orbit = 0) shouldBe 1
        every(AttachMode.FLOAT, float = 999) shouldBe 20
        every(AttachMode.FOLLOW, follow = 999) shouldBe 20
    }

    test("perf: only ORBIT and FLOAT hold their model on its idle animation: a position every few ticks would flap walk and idle") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT).forEach { mode ->
            val spawned = spawn(mode, settings(mode))
            spawned.heldIdle shouldContainExactly spawned.models.created
        }
        listOf(AttachMode.FOLLOW, AttachMode.BONE).forEach { mode ->
            spawn(mode, settings(mode)).heldIdle shouldBe emptyList()
        }
    }

    test("a plain item in ORBIT or FLOAT (no idle animation to hold) keeps moving around a player who stands still") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT).forEach { mode ->
            val settings = settings(mode) { it.copy(orbitRadius = 0.8, bobAmplitude = 0.2) }
            val spawned = spawn(mode, settings, trackingPeriod = 1, sendEvery = 4, animated = false)

            (1L..16L).forEach { spawned.rig.tick(player, it) }

            val entity = spawned.models.created.single()
            withClue("$mode") {
                entity.teleports.size shouldBe 4
                entity.teleports.last().y shouldBe AttachPose.at(mode, settings, player, 16, 0, selfMoved = true).y
                entity.teleports.last().x shouldBe AttachPose.at(mode, settings, player, 16, 0, selfMoved = true).x
            }
        }
    }

    // --- perf: the companion (FOLLOW) is the dearest cosmetic of the bench: period, minimum step, jumps ---

    // A player who runs away east by 0.3 block a tick for 40 ticks, then stands: the companion follows, then rests.
    fun runAway(spawned: Spawned) {
        (1L..40L).forEach { tick -> spawned.rig.tick(PlayerPose(player.x + 0.3 * tick, player.y, player.z, player.bodyYaw), tick) }
        (41L..240L).forEach { tick -> spawned.rig.tick(PlayerPose(player.x + 12.0, player.y, player.z, player.bodyYaw), tick) }
    }

    test("perf: a companion that follows a player is sent a position every 2 ticks while it walks, against one every tick before, and ends on its place") {
        val every = spawn(AttachMode.FOLLOW, settings(AttachMode.FOLLOW), trackingPeriod = 1, sendEvery = 1)
        val second = spawn(AttachMode.FOLLOW, settings(AttachMode.FOLLOW), trackingPeriod = 1, sendEvery = 2)

        runAway(every)
        runAway(second)

        val sentEvery = every.models.created.single().teleports
        val sentSecond = second.models.created.single().teleports
        sentSecond.size shouldBeLessThanOrEqual sentEvery.size * 6 / 10
        sentSecond.size shouldBeGreaterThan 5
        val rest = AttachPose.followRest(settings(AttachMode.FOLLOW), PlayerPose(player.x + 12.0, player.y, player.z, player.bodyYaw))
        sentSecond.last().x shouldBe (rest.x plusOrMinus 0.05)
        sentSecond.last().z shouldBe (rest.z plusOrMinus 0.05)
    }

    test("perf: a companion is not sent a step smaller than the minimum, measured from the last position sent, so small steps add up and go") {
        val unfiltered = spawn(AttachMode.FOLLOW, settings(AttachMode.FOLLOW), trackingPeriod = 1)
        val filtered = spawn(AttachMode.FOLLOW, settings(AttachMode.FOLLOW), trackingPeriod = 1, filter = SendFilter(minMove = 0.5, minTurn = 180.0))

        runAway(unfiltered)
        runAway(filtered)

        val sent = filtered.models.created.single().teleports
        sent.size shouldBeLessThanOrEqual unfiltered.models.created.single().teleports.size / 2
        val spawnedAt = filtered.models.created.single().spawnedAt!!
        // The last send is the exact place where it stopped, which may be a smaller step.
        (listOf(spawnedAt.x to spawnedAt.z) + sent.map { it.x to it.z }).dropLast(1).zipWithNext { before, after ->
            hypot(after.first - before.first, after.second - before.second) shouldBeGreaterThan 0.5
        }
    }

    test("perf: the filter measures a step in place and in yaw, from the last position sent, and filters nothing by default") {
        val sent = AttachPoint(0.0, 64.0, 0.0, 359.5f)
        val filter = SendFilter(minMove = 0.01, minTurn = 1.0, jumpDistance = 8.0)

        filter.isNegligible(sent, AttachPoint(0.005, 64.0, 0.0, 0.2f)) shouldBe true
        filter.isNegligible(sent, AttachPoint(0.02, 64.0, 0.0, 359.5f)) shouldBe false
        filter.isNegligible(sent, AttachPoint(0.0, 64.0, 0.0, 3.0f)) shouldBe false
        filter.isJump(sent, AttachPoint(7.0, 64.0, 0.0, 0f)) shouldBe false
        filter.isJump(sent, AttachPoint(9.0, 64.0, 0.0, 0f)) shouldBe true
        SendFilter().isNegligible(sent, sent) shouldBe true
        SendFilter().isNegligible(sent, AttachPoint(0.0, 64.0, 0.001, 359.5f)) shouldBe false
        SendFilter().isJump(sent, AttachPoint(1.0e6, 64.0, 0.0, 0f)) shouldBe false
        SendFilter.of(10, 1, 8) shouldBe filter.copy(jumpDistance = 8.0)
        SendFilter.of(9_999, 999, 999).let { it.minMove shouldBe 0.5; it.minTurn shouldBe 45.0; it.jumpDistance shouldBe 64.0 }
    }

    test("perf: a model that jumps further than the limit between two sends is placed at once, then glides again; a normal step never touches the glide") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT, AttachMode.FOLLOW).forEach { mode ->
            val spawned = spawn(mode, settings(mode), trackingPeriod = 1, filter = SendFilter(jumpDistance = 8.0))
            val glide = AttachStyle.of(mode, settings(mode), 1).teleportTicks

            (1L..5L).forEach { spawned.rig.tick(walker(it), it) }
            withClue(mode) { spawned.glides shouldBe emptyList() }

            val far = PlayerPose(player.x + 200.0, player.y, player.z, player.bodyYaw)
            (6L..8L).forEach { spawned.rig.tick(far, it) }
            withClue(mode) { spawned.glides.take(2) shouldContainExactly listOf(0, glide) }
        }
    }

    test("fix: a companion that stops ends exactly where it stopped, though the last steps were under the minimum step, and then sends nothing more") {
        val settings = settings(AttachMode.FOLLOW)
        val spawned = spawn(AttachMode.FOLLOW, settings, trackingPeriod = 1, filter = SendFilter(minMove = 0.5, minTurn = 180.0))

        runAway(spawned)

        val entity = spawned.models.created.single()
        val stopped = AttachPose.followRest(settings, PlayerPose(player.x + 12.0, player.y, player.z, player.bodyYaw))
        val last = entity.teleports.last()
        hypot(last.x - stopped.x, last.z - stopped.z) shouldBeLessThanOrEqual 0.05 + 1e-9
        val sentSoFar = entity.teleports.size
        (241L..300L).forEach { spawned.rig.tick(PlayerPose(player.x + 12.0, player.y, player.z, player.bodyYaw), it) }
        entity.teleports.size shouldBe sentSoFar
    }

    // --- MEDIUM 3: ORBIT is a crown above the head, its pivot on the axis of the player ---

    test("perf: an ORBIT whose pivot is on the player's axis crosses nothing when he turns round, and one off the axis would cross his head") {
        val onAxis = spawn(AttachMode.ORBIT, settings(AttachMode.ORBIT) { it.copy(offset = Vec3(0.0, 2.2, 0.0)) }, trackingPeriod = 1)
        val beside = spawn(AttachMode.ORBIT, settings(AttachMode.ORBIT) { it.copy(offset = Vec3(0.5, 2.2, 0.0)) }, trackingPeriod = 1)

        // He turns round at 45 degrees a tick: four ticks to face the other way.
        (1L..8L).forEach { tick ->
            val turned = player.copy(bodyYaw = player.bodyYaw + minOf(tick, 4L) * 45f, headYaw = player.headYaw + minOf(tick, 4L) * 45f)
            onAxis.rig.tick(turned, tick)
            beside.rig.tick(turned, tick)
        }

        onAxis.models.created.single().teleports shouldBe emptyList()
        val start = beside.models.created.single().spawnedAt!!
        val end = beside.models.created.single().teleports.last()
        // Off the axis the pivot goes to the other side: the straight glide between the two passes through the player's axis.
        (start.x + end.x) / 2 shouldBe (player.x plusOrMinus 1e-6)
        (start.z + end.z) / 2 shouldBe (player.z plusOrMinus 1e-6)
    }

    // --- 3.12 FOLLOW: the rig is the session of the companion and keeps its position between two ticks ---

    fun followSettings() = settings(AttachMode.FOLLOW)

    test("3.12 FOLLOW creates one entity, spawned on its target, and is not a passenger") {
        val spawned = spawn(AttachMode.FOLLOW, followSettings())

        spawned.models.created.size shouldBe 1
        spawned.rig.ridesOwner shouldBe false
        val target = AttachPose.followRest(followSettings(), player)
        spawned.models.created.single().spawnedAt!!.x shouldBe target.x
        spawned.models.created.single().spawnedAt!!.z shouldBe target.z
        AttachStyle.of(AttachMode.FOLLOW, followSettings(), trackingPeriodTicks = 2).teleportTicks shouldBe 2
    }

    test("3.12 FOLLOW walks to the new target by steps of at most the maximum speed, and keeps the position it reached") {
        val settings = followSettings()
        val spawned = spawn(AttachMode.FOLLOW, settings)
        val entity = spawned.models.created.single()
        val moved = PlayerPose(player.x + 6.0, player.y, player.z, player.bodyYaw)

        spawned.rig.tick(moved, 1)
        spawned.rig.tick(moved, 2)

        val steps = entity.teleports
        steps.size shouldBe 2
        val first = steps[0]
        val second = steps[1]
        val firstStep = hypot(first.x - entity.spawnedAt!!.x, first.z - entity.spawnedAt!!.z)
        val secondStep = hypot(second.x - first.x, second.z - first.z)
        firstStep shouldBeLessThanOrEqual settings.followMaxSpeed + 1e-6
        secondStep shouldBeLessThanOrEqual settings.followMaxSpeed + 1e-6
        // The second step starts where the first one ended and goes on at the speed it had: that is the state kept by the session.
        secondStep shouldBeGreaterThan firstStep
    }

    test("3.12 FOLLOW is put back on its target when the player gets farther than the teleport distance") {
        val settings = followSettings()
        val spawned = spawn(AttachMode.FOLLOW, settings)
        val far = PlayerPose(player.x + 100.0, player.y, player.z, player.bodyYaw)

        spawned.rig.tick(far, 1)

        val target = AttachPose.followRest(settings, far)
        spawned.models.created.single().teleports.last().x shouldBe target.x
        spawned.models.created.single().teleports.last().z shouldBe target.z
    }

    test("3.12 a FOLLOW companion that has arrived is sent nothing more, and ends exactly on its target") {
        val spawned = spawn(AttachMode.FOLLOW, followSettings())
        val entity = spawned.models.created.single()
        val moved = PlayerPose(player.x + 6.0, player.y, player.z, player.bodyYaw)

        (1L..200L).forEach { spawned.rig.tick(moved, it) }
        val sentWhenSettled = entity.teleports.size
        (201L..260L).forEach { spawned.rig.tick(moved, it) }

        entity.teleports.size shouldBe sentWhenSettled
        val target = AttachPose.followRest(followSettings(), moved)
        entity.teleports.last().x shouldBe (target.x plusOrMinus 1e-9)
        entity.teleports.last().z shouldBe (target.z plusOrMinus 1e-9)
    }

    test("3.12 a rig ticked every second tick puts FOLLOW where a rig ticked every tick would have: the speed is per tick") {
        val settings = followSettings()
        val every = spawn(AttachMode.FOLLOW, settings).also { spawned -> (1L..4L).forEach { spawned.rig.tick(PlayerPose(player.x + 6.0, player.y, player.z, player.bodyYaw), it) } }
        val second = spawn(AttachMode.FOLLOW, settings).also { spawned -> listOf(2L, 4L).forEach { spawned.rig.tick(PlayerPose(player.x + 6.0, player.y, player.z, player.bodyYaw), it) } }

        val everyTick = every.models.created.single().teleports.last()
        val everySecondTick = second.models.created.single().teleports.last()
        everySecondTick.x shouldBe (everyTick.x plusOrMinus 1e-6)
        everySecondTick.z shouldBe (everyTick.z plusOrMinus 1e-6)
    }

    test("3.15 a FOLLOW companion standing beside the player is sent no position while the player only turns on the spot") {
        val spawned = spawn(AttachMode.FOLLOW, followSettings())
        val entity = spawned.models.created.single()

        (1L..60L).forEach { tick -> spawned.rig.tick(PlayerPose(player.x, player.y, player.z, player.bodyYaw + tick * 7f), tick) }

        entity.teleports shouldBe emptyList()
    }

    test("3.15 a FOLLOW companion is sent nothing while the player stays within its comfort zone, and walks again once he leaves it") {
        val spawned = spawn(AttachMode.FOLLOW, followSettings())
        val entity = spawned.models.created.single()

        (1L..20L).forEach { spawned.rig.tick(PlayerPose(player.x + 1.5, player.y, player.z, player.bodyYaw), it) }
        entity.teleports shouldBe emptyList()

        (21L..24L).forEach { spawned.rig.tick(PlayerPose(player.x + 8.0, player.y, player.z, player.bodyYaw), it) }
        entity.teleports.size shouldBe 4
    }

    // --- 3.25 BONE of a model that is not one client entity (BetterModel): the displays are not what mounts the owner ---

    test("3.25 a BONE model that cannot be mounted follows its owner by position, at the top of his head, instead of riding him") {
        val models = RecordingEntities(firstId = 1000)
        val styled = mutableListOf<AttachStyle>()
        val settings = settings(AttachMode.BONE) { it.copy(offset = Vec3(0.0, -0.75, -0.15)) }
        val factory = AttachEntityFactory(
            newModel = { models.pending() },
            applyStyle = { _, style -> styled += style },
            rideOwner = { false },
        )
        val rig = AttachRig.spawn(AttachMode.BONE, settings, AttachStyle.of(AttachMode.BONE, settings, 2), player, "w", 0, factory)
        val sneaking = PlayerPose(player.x + 5.0, player.y + 1.0, player.z - 2.0, player.bodyYaw + 30f, height = 1.5)

        rig.tick(sneaking, 1)

        rig.ridesOwner shouldBe false
        val expected = AttachPose.at(AttachMode.BONE, settings, sneaking, 1, 0)
        val drawn = models.created.single().teleports.single()
        drawn.x shouldBe (expected.x plusOrMinus 1e-9)
        drawn.y shouldBe (expected.y + 1.5 plusOrMinus 1e-9)
        drawn.z shouldBe (expected.z plusOrMinus 1e-9)
        // It starts where the client would have put it too, and the offset is in its position, not also in a translation.
        models.created.single().spawnedAt!!.y shouldBe (player.y + PlayerPose.STANDING_HEIGHT + settings.offset.y plusOrMinus 1e-9)
        styled.single().translation shouldBe null
        styled.single().teleportTicks shouldBe 2
        rig.particlePoint.y shouldBe (expected.y + 1.5 plusOrMinus 1e-9)
    }

    test("3.25 a BONE model that can be mounted (EntityExtension) stays a passenger, with its offset as a translation") {
        val models = RecordingEntities(firstId = 1000)
        val styled = mutableListOf<AttachStyle>()
        val settings = settings(AttachMode.BONE) { it.copy(offset = Vec3(0.0, -0.75, -0.15)) }
        val factory = AttachEntityFactory(
            newModel = { models.pending() },
            applyStyle = { _, style -> styled += style },
            rideOwner = { true },
        )
        val rig = AttachRig.spawn(AttachMode.BONE, settings, AttachStyle.of(AttachMode.BONE, settings, 2), player, "w", 0, factory)

        (1L..3L).forEach { rig.tick(player, it) }

        rig.ridesOwner shouldBe true
        models.created.single().teleports shouldBe emptyList()
        styled.single().translation shouldBe Vec3(0.0, -0.75, -0.15)
        styled.single().teleportTicks shouldBe 0
    }

    test("3.25 only the entity extension wrappers can be mounted: any other entity is moved by position") {
        AttachDisplayProperties.canBeMounted(RecordingEntity(1)) shouldBe false
    }

    // --- 3.24 ORBIT and FLOAT: a player who only turns his head costs nothing ---

    test("3.24 an ORBIT or FLOAT whose player turns round on the spot is sent no position when its pivot is on his axis") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT).forEach { mode ->
            val spawned = spawn(mode, settings(mode) { it.copy(offset = Vec3(0.0, 1.0, 0.0)) })

            (1L..60L).forEach { tick -> spawned.rig.tick(PlayerPose(player.x, player.y, player.z, player.bodyYaw + tick * 7f), tick) }

            spawned.models.created.single().teleports shouldBe emptyList()
        }
    }

    test("3.24 an ORBIT whose pivot is beside the player is carried round him by the look, with a fixed yaw") {
        val settings = settings(AttachMode.ORBIT) { it.copy(offset = Vec3(1.0, 0.0, 0.0)) }
        val spawned = spawn(AttachMode.ORBIT, settings)
        val turned = PlayerPose(player.x, player.y, player.z, player.bodyYaw + 90f)

        spawned.rig.tick(turned, 1)

        val sent = spawned.models.created.single().teleports.single()
        hypot(sent.x - turned.x, sent.z - turned.z) shouldBe (1.0 plusOrMinus 1e-9)
        sent.yaw shouldBe 0f
    }

    // --- 3.19 particles: a passenger rides at the top of its owner's head ---

    test("3.19 the particles of a BONE model start where it rides, at the owner's height, and the others where they are posed") {
        val bone = settings(AttachMode.BONE) { it.copy(offset = Vec3(0.0, -0.75, -0.15)) }
        val spawned = spawn(AttachMode.BONE, bone)

        spawned.rig.tick(PlayerPose(player.x, player.y, player.z, player.bodyYaw, height = 1.5), 1)

        val posed = AttachPose.at(AttachMode.BONE, bone, player, 1, 0)
        spawned.rig.particlePoint.y shouldBe (posed.y + 1.5 plusOrMinus 1e-9)
        spawned.rig.particlePoint.x shouldBe (posed.x plusOrMinus 1e-9)
        spawned.rig.particlePoint.yaw shouldBe player.bodyYaw
        spawn(AttachMode.FLOAT, settings(AttachMode.FLOAT)).rig.particlePoint.y shouldBe (player.y plusOrMinus 1e-9)
    }

    // --- 3.7 smoothing: the teleport duration of a moving entity is the interval between two sends ---

    test("3.7 the teleport duration of ORBIT and FLOAT is the tracking period, and BONE needs none") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT).forEach { mode ->
            AttachStyle.of(mode, settings(mode), trackingPeriodTicks = 3).teleportTicks shouldBe 3
        }
        AttachStyle.of(AttachMode.BONE, settings(AttachMode.BONE), trackingPeriodTicks = 3).teleportTicks shouldBe 0
    }

    test("3.33 the duration handed to the model is the tracking period of its mode, 50 ms a tick, whatever the period") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT, AttachMode.FOLLOW).forEach { mode ->
            listOf(1, 2, 3).forEach { period ->
                val style = AttachStyle.of(mode, settings(mode), trackingPeriodTicks = period)
                AttachDisplayProperties.of(style).filterIsInstance<InterpolationDurationProperty>().single().duration.toMillis() shouldBe period * 50L
            }
        }
        AttachDisplayProperties.of(AttachStyle.of(AttachMode.BONE, settings(AttachMode.BONE), 1)).filterIsInstance<InterpolationDurationProperty>() shouldBe emptyList()
    }

    test("3.7 the style carries the scale, and the offset as a translation for BONE only") {
        val bone = settings(AttachMode.BONE) { it.copy(scale = 2.0, offset = Vec3(0.5, 1.0, 0.0)) }

        AttachStyle.of(AttachMode.BONE, bone, 1).scale shouldBe 2.0
        AttachStyle.of(AttachMode.BONE, bone, 1).translation shouldBe Vec3(0.5, 1.0, 0.0)
        AttachStyle.of(AttachMode.BONE, settings(AttachMode.BONE), 1).translation shouldBe null
        AttachStyle.of(AttachMode.FLOAT, bone, 1).translation shouldBe null
    }

    test("3.7 every model is given the style") {
        val spawned = spawn(AttachMode.FLOAT, settings(AttachMode.FLOAT), trackingPeriod = 2)

        spawned.styled.map { it.first } shouldContainExactly spawned.models.created
        spawned.styled.single().second.teleportTicks shouldBe 2
    }

    test("3.7 the style and the properties of the definition are given after the spawn, so an entity that ignores them before it keeps them") {
        val models = RecordingEntities(firstId = 1000, ignoresPropertiesBeforeSpawn = true)
        val settings = settings(AttachMode.FLOAT)
        val factory = AttachEntityFactory(
            newModel = { models.pending(listOf(MarkerProperty("definition of the model"))) },
            applyStyle = { entity, style -> entity.consumeProperties(MarkerProperty("style, ${style.teleportTicks} ticks")) },
            rideOwner = { false },
        )

        AttachRig.spawn(AttachMode.FLOAT, settings, AttachStyle.of(AttachMode.FLOAT, settings, 2), player, "w", 0, factory)

        // The model gets its definition, then its style, which replaces it (one property per type): both were applied.
        models.created.single().applied.filterIsInstance<MarkerProperty>()
            .shouldContainExactly(MarkerProperty("definition of the model"), MarkerProperty("style, 2 ticks"))
    }

    test("3.7 a model whose style fails to be applied is disposed, and the failure is reported") {
        val models = RecordingEntities()
        val factory = AttachEntityFactory(
            newModel = { models.pending() },
            applyStyle = { _, _ -> error("no style") },
        )
        val settings = settings(AttachMode.FLOAT)

        shouldThrow<IllegalStateException> { AttachRig.spawn(AttachMode.FLOAT, settings, AttachStyle.of(AttachMode.FLOAT, settings, 1), player, "w", 0, factory) }

        models.created.map { it.disposed } shouldContainExactly listOf(true)
    }

    // --- perf: what is sent to the clients at each tick ---

    test("perf: a player standing still, with no sway, is sent no position at all after the spawn") {
        listOf(AttachMode.FLOAT, AttachMode.FOLLOW).forEach { mode ->
            val spawned = spawn(mode, settings(mode) { it.copy(bobAmplitude = 0.0) })

            (1L..60L).forEach { spawned.rig.tick(player, it) }

            spawned.rig.entities.forEach { entity -> (entity as RecordingEntity).teleports shouldBe emptyList() }
        }
    }

    test("perf: ORBIT and FLOAT send nothing to a player standing still, with the default settings: the sway and the orbit are in the model") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT).forEach { mode ->
            val spawned = spawn(mode, settings(mode))

            (1L..120L).forEach { spawned.rig.tick(player, it) }

            spawned.models.created.forEach { it.teleports shouldBe emptyList() }
        }
    }

    // --- 3.34 ORBIT and FLOAT ride their owner as BONE does (bench ME 09/12: they lagged behind a walking player) ---

    test("3.34 an animated ORBIT or FLOAT that can ride is a passenger, never teleported, its offset from the feet turned into a translation from the top of the head") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT).forEach { mode ->
            val settings = settings(mode) { it.copy(offset = Vec3(0.2, 2.3, -0.1)) }
            val spawned = spawn(mode, settings, trackingPeriod = 1, rides = true)

            (1L..8L).forEach { spawned.rig.tick(walker(it), it) }

            withClue("$mode") {
                spawned.rig.ridesOwner shouldBe true
                spawned.models.created.single().teleports shouldBe emptyList()
                val style = spawned.styled.single().second
                style.translation!!.y shouldBe (2.3 - PlayerPose.STANDING_HEIGHT plusOrMinus 1e-9)
                style.translation!!.x shouldBe 0.2
                style.translation!!.z shouldBe -0.1
                style.teleportTicks shouldBe 0
                spawned.heldIdle shouldContainExactly spawned.models.created
            }
        }
    }

    test("3.34 a riding ORBIT or FLOAT puts its particles where the client carries it, lowered with a sneaking owner") {
        val settings = settings(AttachMode.FLOAT) { it.copy(offset = Vec3(0.0, 2.3, 0.0)) }
        val spawned = spawn(AttachMode.FLOAT, settings, rides = true)

        spawned.rig.tick(player.copy(height = 1.5), 1)

        spawned.rig.particlePoint.y shouldBe (player.y + 2.3 - 0.3 plusOrMinus 1e-9)
    }

    test("3.34 a plain item in ORBIT or FLOAT is still turned by the server, so it never rides even where it could") {
        listOf(AttachMode.ORBIT, AttachMode.FLOAT).forEach { mode ->
            val spawned = spawn(mode, settings(mode), trackingPeriod = 1, animated = false, rides = true)
            withClue("$mode") { spawned.rig.ridesOwner shouldBe false }
        }
    }

    test("3.34 a riding ORBIT or FLOAT whose offset is the height of a standing player needs no translation") {
        AttachStyle.of(AttachMode.FLOAT, settings(AttachMode.FLOAT), 1).riding(Vec3(0.0, PlayerPose.STANDING_HEIGHT, 0.0)).translation shouldBe null
    }

    test("disposing the rig disposes its models") {
        val spawned = spawn(AttachMode.FLOAT, settings(AttachMode.FLOAT))

        spawned.rig.dispose()

        spawned.models.created.all { it.disposed } shouldBe true
    }
})

package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachPoint
import btcrenaud.cosmetics.attach.AttachPose
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.FollowState
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.BoneTurn
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.doubles.shouldBeLessThanOrEqual
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** the pure pose of every attach mode, held to its invariants. */
class AttachPoseSpec : FunSpec({
    val epsilon = 1e-6
    val yaws = listOf(0f, 30f, 90f, 180f, -45f, 270f)
    val ticks = listOf(0L, 1L, 7L, 59L, 60L, 1234L)

    fun settings(category: CosmeticCategoryEntry = CosmeticCategoryEntry()) = AttachSettings.of(category)

    fun playerAt(yaw: Float) = PlayerPose(10.5, 64.0, -3.25, yaw)

    // The player's frame, written from the vanilla definition (yaw 0 faces +Z, yaw 90 faces -X): x = left, y = up, z = forward.
    fun expected(player: PlayerPose, local: Vec3): Vec3 {
        val yaw = Math.toRadians(player.bodyYaw.toDouble())
        val forward = Vec3(-sin(yaw), 0.0, cos(yaw))
        val left = Vec3(cos(yaw), 0.0, sin(yaw))
        return Vec3(
            player.x + left.x * local.x + forward.x * local.z,
            player.y + local.y,
            player.z + left.z * local.x + forward.z * local.z,
        )
    }

    fun AttachPoint.near(target: Vec3) {
        x shouldBe (target.x plusOrMinus epsilon)
        y shouldBe (target.y plusOrMinus epsilon)
        z shouldBe (target.z plusOrMinus epsilon)
    }

    fun AttachPoint.distanceTo(target: Vec3) = sqrt((x - target.x) * (x - target.x) + (y - target.y) * (y - target.y) + (z - target.z) * (z - target.z))

    // --- a plain item (no animation of its own) is turned and swayed by the server ---

    test("ORBIT of a plain item circles its centre at the orbit radius, and is back where it started after one period") {
        val category = CosmeticCategoryEntry(attachMode = AttachMode.ORBIT, offsetY = 1.2, orbitRadius = 0.8, orbitPeriodTicks = 80)
        val player = playerAt(30f)
        val centre = AttachPose.at(AttachMode.ORBIT, settings(category), player, 0, 0)
        val points = listOf(0L, 20L, 40L, 60L).map { AttachPose.at(AttachMode.ORBIT, settings(category), player, it, 0, selfMoved = true) }

        points.forEach { point ->
            point.y shouldBe (centre.y plusOrMinus epsilon)
            point.distanceTo(Vec3(centre.x, centre.y, centre.z)) shouldBe (0.8 plusOrMinus epsilon)
        }
        points[0].distanceTo(Vec3(points[2].x, points[2].y, points[2].z)) shouldBe (1.6 plusOrMinus epsilon)
        AttachPose.at(AttachMode.ORBIT, settings(category), player, 80, 0, selfMoved = true).near(Vec3(points[0].x, points[0].y, points[0].z))
    }

    test("FLOAT of a plain item sways up and down by the sway amplitude around its point") {
        val category = CosmeticCategoryEntry(attachMode = AttachMode.FLOAT, offsetY = 2.3, bobAmplitude = 0.15, bobPeriodTicks = 40)
        val player = playerAt(0f)
        val rest = AttachPose.at(AttachMode.FLOAT, settings(category), player, 0, 0)

        AttachPose.at(AttachMode.FLOAT, settings(category), player, 10, 0, selfMoved = true).y shouldBe (rest.y + 0.15 plusOrMinus epsilon)
        AttachPose.at(AttachMode.FLOAT, settings(category), player, 30, 0, selfMoved = true).y shouldBe (rest.y - 0.15 plusOrMinus epsilon)
        AttachPose.at(AttachMode.FLOAT, settings(category), player, 10, 0, selfMoved = true).x shouldBe (rest.x plusOrMinus epsilon)
    }

    test("an animated model keeps the fixed point: its animation turns and sways it") {
        val category = CosmeticCategoryEntry(attachMode = AttachMode.ORBIT, orbitRadius = 0.8)
        AttachPose.at(AttachMode.ORBIT, settings(category), playerAt(0f), 20, 0) shouldBe AttachPose.at(AttachMode.ORBIT, settings(category), playerAt(0f), 0, 0)
    }

    // --- 3.3 BONE ---

    test("3.3 BONE is the player plus the offset rotated by the body yaw, and takes the body yaw") {
        val offset = Vec3(0.5, 1.25, -0.75)
        val category = CosmeticCategoryEntry(attachMode = AttachMode.BONE, offsetX = offset.x, offsetY = offset.y, offsetZ = offset.z)
        yaws.forEach { yaw ->
            withClue("yaw $yaw") {
                val pose = AttachPose.at(AttachMode.BONE, settings(category), playerAt(yaw), tick = 0, index = 0)

                pose.near(expected(playerAt(yaw), offset))
                pose.yaw shouldBe yaw
            }
        }
    }

    test("3.3 BONE puts a forward offset in front of a player who faces west") {
        val category = CosmeticCategoryEntry(attachMode = AttachMode.BONE, offsetZ = 1.0)

        AttachPose.at(AttachMode.BONE, settings(category), PlayerPose(0.0, 0.0, 0.0, 90f), 0, 0).near(Vec3(-1.0, 0.0, 0.0))
    }

    test("3.3 BONE does not move with the tick") {
        val category = CosmeticCategoryEntry(attachMode = AttachMode.BONE, offsetX = 1.0)

        ticks.map { AttachPose.at(AttachMode.BONE, settings(category), playerAt(40f), it, 0) }.distinct().size shouldBe 1
    }

    // KO 6 of bench 6: a standing player whose body lags 47.8 degrees behind his look.
    val lagging = PlayerPose(10.5, 64.0, -3.25, bodyYaw = 72.2f, headYaw = 120f)

    test("KO6 BONE takes the look of the player by default: within 3 degrees of his head though his body lags 47.8 degrees") {
        val offset = Vec3(0.5, 1.25, -0.75)
        val category = CosmeticCategoryEntry(attachMode = AttachMode.BONE, offsetX = offset.x, offsetY = offset.y, offsetZ = offset.z)

        val pose = AttachPose.at(AttachMode.BONE, settings(category), lagging, tick = 0, index = 0)

        kotlin.math.abs(pose.yaw - lagging.headYaw) shouldBeLessThanOrEqual 3f
        pose.near(expected(playerAt(lagging.headYaw), offset))
    }

    test("KO6 BONE turns with the body of the player when the category asks for BODY, as before") {
        val category = CosmeticCategoryEntry(attachMode = AttachMode.BONE, boneTurn = BoneTurn.BODY, offsetX = 0.5)

        val pose = AttachPose.at(AttachMode.BONE, settings(category), lagging, tick = 0, index = 0)

        pose.yaw shouldBe lagging.bodyYaw
        pose.near(expected(playerAt(lagging.bodyYaw), Vec3(0.5, 0.0, 0.0)))
    }

    test("KO6 a turn picks the yaw it names, the same one for a ModelEngine anchor as for a pose") {
        BoneTurn.HEAD.yaw(headYaw = 120f, bodyYaw = 72.2f) shouldBe 120f
        BoneTurn.BODY.yaw(headYaw = 120f, bodyYaw = 72.2f) shouldBe 72.2f
    }

    // --- 3.5 ORBIT: a fixed centre; the turning around it is an animation of the model ---

    fun orbit(offset: Vec3 = Vec3.ZERO) = settings(
        CosmeticCategoryEntry(attachMode = AttachMode.ORBIT, offsetX = offset.x, offsetY = offset.y, offsetZ = offset.z),
    )

    test("3.5 ORBIT is the player plus the offset, which is given in the frame of the look, whatever the tick") {
        val settings = orbit(offset = Vec3(1.0, 1.2, -2.0))
        ticks.forEach { tick ->
            // Facing +Z (yaw 0), the frame's left is +X and its forward +Z.
            val pose = AttachPose.at(AttachMode.ORBIT, settings, playerAt(0f), tick, 0)

            pose.near(Vec3(10.5 + 1.0, 64.0 + 1.2, -3.25 - 2.0))
        }
    }

    test("3.24 ORBIT is the same in the frame of the look, wherever the player faces") {
        val settings = orbit(offset = Vec3(0.2, 0.3, 0.1))
        val reference = AttachPose.at(AttachMode.ORBIT, settings, playerAt(0f), 0, 0)
        yaws.forEach { yaw ->
            val pose = AttachPose.at(AttachMode.ORBIT, settings, playerAt(yaw), 0, 0)

            // Turned back by the yaw around the player, the pose is the one of a player who looks south.
            val back = AttachPose.rotated(-yaw, Vec3(pose.x - 10.5, pose.y - 64.0, pose.z + 3.25))
            withClue("yaw $yaw") {
                back.x shouldBe (reference.x - 10.5 plusOrMinus epsilon)
                back.y shouldBe (reference.y - 64.0 plusOrMinus epsilon)
                back.z shouldBe (reference.z + 3.25 plusOrMinus epsilon)
            }
        }
    }

    test("perf: ORBIT with no offset on the player's axis is the same pose whatever the tick and the yaw, so a player who only looks around sends nothing") {
        val settings = orbit(offset = Vec3(0.0, 1.0, 0.0))
        val reference = AttachPose.at(AttachMode.ORBIT, settings, playerAt(0f), 0, 0)

        ticks.forEach { tick -> yaws.forEach { yaw -> AttachPose.at(AttachMode.ORBIT, settings, playerAt(yaw), tick, 0) shouldBe reference } }
    }

    // --- 3.6 FLOAT ---

    fun floating(offset: Vec3 = Vec3(0.8, 1.9, 0.0)) = settings(
        CosmeticCategoryEntry(attachMode = AttachMode.FLOAT, offsetX = offset.x, offsetY = offset.y, offsetZ = offset.z),
    )

    test("3.6 FLOAT does not change when only the player's yaw changes") {
        val settings = floating()
        ticks.forEach { tick ->
            val reference = AttachPose.at(AttachMode.FLOAT, settings, playerAt(0f), tick, 0)
            yaws.forEach { yaw -> AttachPose.at(AttachMode.FLOAT, settings, playerAt(yaw), tick, 0) shouldBe reference }
        }
    }

    test("3.6 FLOAT is the player plus the offset in world axes, at every tick: the sway is the animation of the model") {
        val settings = floating()

        ticks.forEach { tick -> AttachPose.at(AttachMode.FLOAT, settings, playerAt(123f), tick, 0).near(Vec3(11.3, 65.9, -3.25)) }
    }

    // --- 3.18 particles: an offset given in the player's frame is turned with the model ---

    test("3.18 an offset behind the model stays behind it whichever way it faces") {
        val behind = Vec3(0.0, 0.5, -1.0)
        yaws.forEach { yaw ->
            val world = AttachPose.rotated(yaw, behind)
            val forward = Vec3(-sin(Math.toRadians(yaw.toDouble())), 0.0, cos(Math.toRadians(yaw.toDouble())))

            withClue("yaw $yaw") {
                (world.x * forward.x + world.z * forward.z) shouldBe (-1.0 plusOrMinus epsilon)
                world.y shouldBe 0.5
            }
        }
        // A model facing west (yaw 90) has the east behind it.
        AttachPose.rotated(90f, Vec3(0.0, 0.0, -1.0)).let { it.x shouldBe (1.0 plusOrMinus epsilon); it.z shouldBe (0.0 plusOrMinus epsilon) }
    }

    // --- 3.12 / 3.15 FOLLOW: a companion that rests while it is comfortable, and walks back when it is not ---

    fun following(
        side: Double = 0.8,
        ahead: Double = 0.6,
        comfort: Double = 3.0,
        minDistance: Double = 0.8,
        maxSpeed: Double = 0.4,
        teleport: Double = 12.0,
        offsetY: Double = 0.0,
    ) = settings(
        CosmeticCategoryEntry(
            attachMode = AttachMode.FOLLOW, followSide = side, followAhead = ahead, followComfortRadius = comfort,
            followMinDistance = minDistance, followMaxSpeed = maxSpeed, followTeleportDistance = teleport, offsetY = offsetY,
        ),
    )

    fun distance(a: AttachPoint, b: AttachPoint) = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))

    fun distanceToPlayer(point: AttachPoint, player: PlayerPose) = sqrt((point.x - player.x) * (point.x - player.x) + (point.y - player.y) * (point.y - player.y) + (point.z - player.z) * (point.z - player.z))

    fun restingAt(settings: AttachSettings, player: PlayerPose) = FollowState(AttachPose.followRest(settings, player))

    test("3.12 FOLLOW rests beside the player, on the right and a little ahead, at the height of the feet") {
        val settings = following(side = 0.8, ahead = 0.6)
        yaws.forEach { yaw ->
            withClue("yaw $yaw") { AttachPose.followRest(settings, playerAt(yaw)).near(expected(playerAt(yaw), Vec3(-0.8, 0.0, 0.6))) }
        }
        // Facing south (yaw 0): ahead is +Z, right is -X.
        AttachPose.followRest(settings, PlayerPose(0.0, 5.0, 0.0, 0f)).near(Vec3(-0.8, 5.0, 0.6))
    }

    test("3.12 FOLLOW rests in the frame of where the player looks") {
        val settings = following()
        val looking = PlayerPose(0.0, 0.0, 0.0, bodyYaw = 0f, headYaw = 90f)

        AttachPose.followRest(settings, looking).near(expected(PlayerPose(0.0, 0.0, 0.0, 90f), Vec3(-0.8, 0.0, 0.6)))
    }

    test("3.12 FOLLOW is placed at rest when it has no previous state (a spawn, or a new world)") {
        val settings = following()

        AttachPose.follow(settings, playerAt(40f), previous = null) shouldBe restingAt(settings, playerAt(40f))
    }

    test("3.15 FOLLOW does not move when the player only turns on the spot inside its comfort zone") {
        val settings = following()
        val state = restingAt(settings, playerAt(0f))

        yaws.forEach { yaw ->
            withClue("yaw $yaw") { AttachPose.follow(settings, playerAt(yaw), state) shouldBe state }
        }
    }

    test("3.15 FOLLOW does not move while the player stays within the comfort radius of it") {
        val settings = following(comfort = 3.0)
        val state = restingAt(settings, playerAt(0f))
        val steps = listOf(Vec3(1.5, 0.0, 0.0), Vec3(0.0, 0.0, -1.5), Vec3(-1.5, 0.0, 0.0), Vec3(0.5, 0.0, 0.5))

        steps.forEach { step ->
            val player = PlayerPose(10.5 + step.x, 64.0, -3.25 + step.z, 30f)
            distanceToPlayer(state.point, player) shouldBeLessThanOrEqual 3.0

            AttachPose.follow(settings, player, state) shouldBe state
        }
    }

    test("3.15 FOLLOW walks to its resting place when the player gets out of the comfort radius, and rests again there") {
        val settings = following(maxSpeed = 0.4)
        val start = restingAt(settings, playerAt(0f))
        val player = PlayerPose(10.5 + 6.0, 64.0, -3.25, 0f)
        var state = start
        var steps = 0

        while (steps < 400) {
            val next = AttachPose.follow(settings, player, state)
            if (next == state) break
            distance(state.point, next.point) shouldBeLessThanOrEqual 0.4 + epsilon
            state = next
            steps++
        }

        steps shouldBeGreaterThan 5
        state.walking shouldBe false
        state.point.near(Vec3(AttachPose.followRest(settings, player).x, AttachPose.followRest(settings, player).y, AttachPose.followRest(settings, player).z))
    }

    test("3.15 FOLLOW goes on to its resting place once it has started, even when it is comfortable on the way") {
        val settings = following(comfort = 3.0, teleport = 48.0)
        val player = PlayerPose(10.5, 64.0, -3.25, 0f)
        val rest = AttachPose.followRest(settings, player)
        val walking = FollowState(AttachPoint(rest.x + 2.0, rest.y, rest.z, 0f), walking = true)

        AttachPose.follow(settings, player, walking).point shouldNotBe walking.point
    }

    test("3.15 FOLLOW heads for the resting place of the moment: a walk that the player has left behind is not done to a stale goal") {
        val settings = following(comfort = 3.0, teleport = 48.0)
        val walking = FollowState(AttachPoint(0.0, 64.0, 0.0, 0f), walking = true)
        val player = PlayerPose(20.0, 64.0, 0.0, 0f)

        val next = AttachPose.follow(settings, player, walking)

        // Facing +Z, the resting place is a little to the player's right (-X) and ahead; the companion moves toward the player (+X).
        next.point.x shouldBeGreaterThan walking.point.x
    }

    test("3.15 FOLLOW steps out of the player's legs when it is closer than the minimum distance") {
        val settings = following(minDistance = 0.8, maxSpeed = 0.4)
        val player = playerAt(0f)
        val rest = AttachPose.followRest(settings, player)
        var state = FollowState(AttachPoint(player.x + 0.2, player.y, player.z + 0.1, 0f))

        repeat(150) { state = AttachPose.follow(settings, player, state) }

        state.walking shouldBe false
        distanceToPlayer(state.point, player) shouldBeGreaterThanOrEqual 0.8
        state.point.near(Vec3(rest.x, rest.y, rest.z))
    }

    test("3.12 a FOLLOW step never exceeds the maximum speed, whatever the player does within the teleport distance") {
        val settings = following(maxSpeed = 0.4, teleport = 48.0)
        var state = restingAt(settings, playerAt(0f))
        (1..200).forEach { n ->
            // A player who runs in a circle, faster than the companion.
            val player = PlayerPose(5.0 * cos(n / 10.0), 64.0, 5.0 * sin(n / 10.0), (n * 7 % 360).toFloat())
            val next = AttachPose.follow(settings, player, state)

            distance(state.point, next.point) shouldBeLessThanOrEqual 0.4 + epsilon
            state = next
        }
    }

    test("3.12 FOLLOW is put back at rest beyond the teleport distance, and walks up to it at that distance") {
        val settings = following(maxSpeed = 0.4, teleport = 12.0)
        val player = playerAt(0f)
        val rest = AttachPose.followRest(settings, player)

        AttachPose.follow(settings, player, FollowState(AttachPoint(rest.x + 12.5, rest.y, rest.z, 0f))) shouldBe FollowState(rest)
        val walking = AttachPose.follow(settings, player, FollowState(AttachPoint(rest.x + 12.0, rest.y, rest.z, 0f)))
        val covered = 12.0 - distance(walking.point, rest)
        covered shouldBeGreaterThan 0.0
        covered shouldBeLessThanOrEqual 0.4 + epsilon
    }

    test("3.12 FOLLOW looks the way it walks, and keeps its yaw while it rests") {
        val settings = following(maxSpeed = 0.4)
        val player = playerAt(0f)
        val rest = AttachPose.followRest(settings, player)

        // Vanilla yaw: 0 faces +Z, 90 faces -X, -90 faces +X.
        AttachPose.follow(settings, player, FollowState(AttachPoint(rest.x, rest.y, rest.z - 5.0, 123f))).point.yaw shouldBe (0f plusOrMinus 1e-3f)
        AttachPose.follow(settings, player, FollowState(AttachPoint(rest.x - 5.0, rest.y, rest.z, 123f))).point.yaw shouldBe (-90f plusOrMinus 1e-3f)
        AttachPose.follow(settings, player, FollowState(AttachPoint(rest.x + 5.0, rest.y, rest.z, 123f))).point.yaw shouldBe (90f plusOrMinus 1e-3f)
        AttachPose.follow(settings, player, FollowState(AttachPoint(rest.x, rest.y, rest.z, 123f))).point.yaw shouldBe 123f
    }

    test("3.12 the maximum speed is per tick: a step after several ticks may be that many times longer") {
        val settings = following(maxSpeed = 0.4, teleport = 12.0)
        val player = playerAt(0f)
        val rest = AttachPose.followRest(settings, player)
        // Already at full speed toward its resting place, so that the cap and not the spring is what limits the step.
        val start = FollowState(AttachPoint(rest.x + 6.0, rest.y, rest.z, 0f), walking = true, velocity = Vec3(-0.4, 0.0, 0.0))

        distance(start.point, AttachPose.follow(settings, player, start).point) shouldBeLessThanOrEqual 0.4 + epsilon
        distance(start.point, AttachPose.follow(settings, player, start, elapsedTicks = 2).point) shouldBeLessThanOrEqual 0.8 + epsilon
        distance(start.point, AttachPose.follow(settings, player, start, elapsedTicks = 5).point) shouldBe (2.0 plusOrMinus epsilon)
        // No tick elapsed, or a nonsensical count, never makes the companion walk backwards or stand frozen for ever.
        distance(start.point, AttachPose.follow(settings, player, start, elapsedTicks = 0).point) shouldBeGreaterThan 0.0
    }

    test("3.23 FOLLOW starts gently: its first step is a fraction of the maximum speed") {
        val settings = following(maxSpeed = 0.4)
        val player = playerAt(0f)
        val rest = AttachPose.followRest(settings, player)

        val first = AttachPose.follow(settings, player, FollowState(AttachPoint(rest.x + 4.0, rest.y, rest.z, 0f)))

        distance(AttachPoint(rest.x + 4.0, rest.y, rest.z, 0f), first.point) shouldBeLessThanOrEqual 0.4 / 2
    }

    // --- 3.23 FOLLOW: a player who keeps running is followed without stopping and starting again ---

    // The player runs straight ahead (facing +Z) at the speed of a sprint, in blocks per tick.
    fun runner(tick: Int, speed: Double = 0.28) = PlayerPose(10.5, 64.0, -3.25 + speed * tick, 0f)

    test("3.23 FOLLOW never stops while the player keeps running, and its speed changes gradually") {
        val settings = following(maxSpeed = 0.4)
        var state = restingAt(settings, runner(0))
        var speeds = emptyList<Double>()
        (1..300).forEach { tick ->
            val next = AttachPose.follow(settings, runner(tick), state)
            speeds = speeds + distance(state.point, next.point)
            state = next
        }

        val moving = speeds.dropWhile { it == 0.0 }
        withClue("it started to walk") { moving.isNotEmpty() shouldBe true }
        withClue("no tick without a step once it has started: ${moving.indexOfFirst { it == 0.0 }}") { moving.none { it == 0.0 } shouldBe true }
        moving.zipWithNext { before, after ->
            withClue("speed $before then $after") { Math.abs(after - before) shouldBeLessThanOrEqual 0.4 / 2 }
        }
        moving.forEach { it shouldBeLessThanOrEqual 0.4 + epsilon }
    }

    test("3.23 FOLLOW keeps close to a running player, within the comfort radius") {
        val settings = following(comfort = 3.0)
        var state = restingAt(settings, runner(0))
        (1..300).forEach { tick ->
            state = AttachPose.follow(settings, runner(tick), state)
            if (tick > 60) distanceToPlayer(state.point, runner(tick)) shouldBeLessThanOrEqual 3.0 + 1.0
        }
    }

    test("3.23 FOLLOW comes to rest on its resting place once the player stops running, and then stays put") {
        val settings = following()
        var state = restingAt(settings, runner(0))
        (1..120).forEach { state = AttachPose.follow(settings, runner(it), state) }
        val stopped = runner(120)

        repeat(400) { state = AttachPose.follow(settings, stopped, state) }

        state.walking shouldBe false
        state.point.near(AttachPose.followRest(settings, stopped).let { Vec3(it.x, it.y, it.z) })
        AttachPose.follow(settings, stopped, state) shouldBe state
    }

    test("3.23 FOLLOW covers the same ground whether the rig ticks once for two ticks or twice") {
        val settings = following(maxSpeed = 2.0, teleport = 48.0)
        val far = PlayerPose(10.5, 64.0, -3.25 + 5.0, 0f)
        val start = FollowState(AttachPoint(10.5, 64.0, -3.25, 0f))

        val twice = AttachPose.follow(settings, far, AttachPose.follow(settings, far, start, elapsedTicks = 1), elapsedTicks = 1)
        val once = AttachPose.follow(settings, far, start, elapsedTicks = 2)

        once.point.z shouldBe (twice.point.z plusOrMinus 1e-9)
    }

    test("3.12 FOLLOW does not read the terrain: it keeps the height of the player's feet plus the offset") {
        val settings = following(offsetY = 0.25)

        AttachPose.followRest(settings, PlayerPose(0.0, 70.0, 0.0, 0f)).y shouldBe (70.25 plusOrMinus epsilon)
    }
})
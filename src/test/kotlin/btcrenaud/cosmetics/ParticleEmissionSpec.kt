package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachPose
import btcrenaud.cosmetics.attach.AttachRig
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.AttachStyle
import btcrenaud.cosmetics.attach.AttachEntityFactory
import btcrenaud.cosmetics.attach.ParticleEmission
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlin.math.abs

/**
 * the smoke of the boiler backpack came back onto the head of the player. Two causes, one in the data and one
 * in the code. The particle starts from the pose of the model, which for BONE already holds the category offset
 * (0, -0.75, -0.15), so the page's chimney offset (0, 0.52, 0) put the start at 1.57 above the feet and 0.15 behind the
 * body axis: inside the head. And the smoke was sent with no velocity, so it stayed there instead of leaving.
 */
class ParticleEmissionSpec : FunSpec({
    test("3.31 a particle without a direction is sent as before: one call, the whole count, no spread") {
        ParticleEmission.of(count = 3, direction = Vec3.ZERO, frameYaw = 40f).let {
            it.emissions shouldBe 1
            it.packetCount shouldBe 3
            it.spread shouldBe Vec3.ZERO
        }
    }

    test("3.31 a particle with a direction is sent one by one as a direction, packet count 0") {
        ParticleEmission.of(count = 2, direction = Vec3(0.0, 1.0, 0.0), frameYaw = null).let {
            it.emissions shouldBe 2
            it.packetCount shouldBe 0
            it.spread shouldBe Vec3(0.0, 1.0, 0.0)
        }
        ParticleEmission.of(count = 0, direction = Vec3(0.0, 1.0, 0.0), frameYaw = null).emissions shouldBe 1
    }

    test("3.31 a direction behind the model stays behind it whichever way the model faces") {
        val behindAndUp = Vec3(0.0, 1.0, -0.3)
        listOf(0f, 90f, 180f, -90f, 37f).forEach { yaw ->
            val world = ParticleEmission.of(count = 1, direction = behindAndUp, frameYaw = yaw).spread
            val forward = Vec3(-Math.sin(Math.toRadians(yaw.toDouble())), 0.0, Math.cos(Math.toRadians(yaw.toDouble())))

            (world.x * forward.x + world.z * forward.z) shouldBe (-0.3 plusOrMinus 1e-9)
            world.y shouldBe 1.0
        }
    }

    test("3.31 the page JSON the editor writes carries the direction, and a particle written before it has none") {
        val definition = CosmeticPages.decodeDefinition(
            """{"id":"d","name":"d","type":"cosmetic_definition","cosmeticId":"d","particles":[
                {"type":"CAMPFIRE_COSY_SMOKE","offset":{"x":0.0,"y":0.6,"z":-0.3},"direction":{"x":0.0,"y":1.0,"z":-0.3},"count":1,"speed":0.04,"interval":4},
                {"type":"FLAME","offset":{"x":0.0,"y":1.0,"z":0.0},"count":2,"speed":0.0,"interval":5}]}""",
        )

        definition.particles[0].direction.let { Vec3(it.x, it.y, it.z) shouldBe Vec3(0.0, 1.0, -0.3) }
        definition.particles[0].speed shouldBe 0.04
        definition.particles[1].direction.let { Vec3(it.x, it.y, it.z) shouldBe Vec3.ZERO }
    }

    // The bench page of the boiler backpack: BONE offset (0, -0.75, -0.15), the player stands 1.8 high.
    val backpack = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.BONE, offsetY = -0.75, offsetZ = -0.15))
    val standing = PlayerPose(0.0, 64.0, 0.0, bodyYaw = 90f)

    fun smokeStart(chimney: Vec3): Vec3 {
        val entities = RecordingEntities(firstId = 1)
        val factory = AttachEntityFactory({ entities.pending() }, { _, _ -> })
        val rig = AttachRig.spawn(AttachMode.BONE, backpack, AttachStyle.of(AttachMode.BONE, backpack, 1), standing, "w", 0, factory)
        val point = rig.particlePoint
        val shift = AttachPose.rotated(point.yaw, chimney)
        // In the frame of the player, so that the facing does not matter: x left, y above the feet, z forward.
        val local = AttachPose.rotated(-point.yaw, Vec3(point.x + shift.x - standing.x, 0.0, point.z + shift.z - standing.z))
        return Vec3(local.x, point.y + shift.y - standing.y, local.z)
    }

    // The head of a standing player is a box of half-width 0.25 from 1.3 to 1.8 above the feet (the player model).
    fun insideHead(start: Vec3) = abs(start.x) < 0.25 && abs(start.z) < 0.25 && start.y in 1.3..1.8

    test("3.31 the chimney offset of the bench page starts the smoke inside the head of the player") {
        insideHead(smokeStart(Vec3(0.0, 0.52, 0.0))) shouldBe true
    }

    test("3.31 the corrected chimney offset starts the smoke behind the head, clear of its back face") {
        val start = smokeStart(Vec3(0.0, 0.6, -0.3))

        insideHead(start) shouldBe false
        start.z shouldBeLessThan -0.25
    }
})

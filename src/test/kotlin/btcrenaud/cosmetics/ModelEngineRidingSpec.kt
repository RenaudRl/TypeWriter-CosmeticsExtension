package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachEntityFactory
import btcrenaud.cosmetics.attach.AttachPose
import btcrenaud.cosmetics.attach.AttachRig
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.AttachStyle
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.UnspawnedEntity
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.modelengine.GlidePoint
import btcrenaud.cosmetics.modelengine.ModelEngineRiding
import btcrenaud.cosmetics.modelengine.besideOffset
import btcrenaud.cosmetics.modelengine.requireRiding
import btcrenaud.cosmetics.modelengine.riderShift
import btcrenaud.cosmetics.service.AttachDisplayProperties
import btcrenaud.cosmetics.service.WornModelBridge
import com.typewritermc.engine.paper.entry.entity.PositionProperty
import com.typewritermc.engine.paper.entry.entries.EntityProperty
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

// The listener is registered at the first riding model only, which a ModelEngine without the calls never has.
private fun noPlugin(): org.bukkit.plugin.Plugin = error("no listener without ModelEngine")

/** A ModelEngine model on a ModelEngine without the riding calls: its rideOwner fails as the real entity's does. */
internal class UnridableModelEngineEntity : BareEntity() {
    val teleports = mutableListOf<PositionProperty>()

    fun rideOwner() {
        requireRiding(runCatching { ModelEngineRiding(UnridableModelEngineEntity::class.java.classLoader, ::noPlugin) })
    }

    override fun applyProperties(properties: List<EntityProperty>) {
        teleports += properties.filterIsInstance<PositionProperty>()
    }
}

/** Bench 08/12: under ModelEngine the fairy wings trailed behind a walking player, BetterModel's rode him. */
class ModelEngineRidingSpec : FunSpec({
    test("a riding model is raised from above the cloud to the top of the head, plus its BONE offset") {
        // The bones sit 0.5 above the cloud at the top of the head, and ModelEngine lowers them by eye height x scale.
        val shift = riderShift(Vec3(0.1, -0.75, -0.15), eyeHeight = 1.5, scale = 2.0)

        shift.x shouldBe (0.1 plusOrMinus 1e-9)
        shift.y shouldBe ((-0.75 + 3.0 - 0.5) plusOrMinus 1e-9)
        shift.z shouldBe (-0.15 plusOrMinus 1e-9)
    }

    test("a ModelEngine without the riding calls cannot be bound, and says which call it lacks") {
        val binding = runCatching { ModelEngineRiding(ModelEngineRidingSpec::class.java.classLoader, ::noPlugin) }

        binding.isFailure shouldBe true
        binding.exceptionOrNull()!!.toString() shouldContain "com.ticxo.modelengine"
    }

    test("a BONE model that cannot ride is moved by position, as before, and is reported once") {
        val warnings = mutableListOf<String>()
        val bridge = WornModelBridge { warnings += it }
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.BONE))
        fun wings(): Pair<AttachRig, UnridableModelEngineEntity> {
            val model = UnridableModelEngineEntity()
            val factory = AttachEntityFactory({ UnspawnedEntity(model) }, { _, _ -> },{ AttachDisplayProperties.rideOwner(it, bridge) })
            val rig = AttachRig.spawn(AttachMode.BONE, settings, AttachStyle.of(AttachMode.BONE, settings, 1), PlayerPose(0.0, 64.0, 0.0, 0f), "w", 0, factory)
            return rig to model
        }

        val (rig, model) = wings()
        wings()
        val spawned = model.teleports.size
        (1L..3L).forEach { rig.tick(PlayerPose(it.toDouble(), 64.0, 0.0, 0f), it) }

        rig.ridesOwner shouldBe false
        model.teleports.size shouldBe spawned + 3
        warnings.size shouldBe 1
        warnings.single() shouldContain "rideOwner"
    }

    test("bench 09/12: a companion walking beside its owner is drawn where it walks, whichever way it faces") {
        listOf(0f, 37f, 90f, -135f, 270f).forEach { yaw ->
            val at = GlidePoint(12.3, 64.0, -4.1, yaw)
            val local = besideOffset(at, originX = 10.0, originY = 65.8, originZ = -2.0)
            // ModelEngine turns the bones by the model's yaw: turned back, the offset lands on the companion.
            val world = AttachPose.rotated(yaw, local)
            (10.0 + world.x) shouldBe (12.3 plusOrMinus 1e-9)
            (65.8 + world.y) shouldBe (64.0 plusOrMinus 1e-9)
            (-2.0 + world.z) shouldBe (-4.1 plusOrMinus 1e-9)
        }
    }

    test("bench 09/12: a FOLLOW model that walks beside its owner rides him, is still sent where it walks, and its particles start there") {
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.FOLLOW))
        val model = UnridableModelEngineEntity()
        val factory = AttachEntityFactory({ UnspawnedEntity(model) }, { _, _ -> }, rideOwner = { false }, walkBeside = { true })
        val rig = AttachRig.spawn(AttachMode.FOLLOW, settings, AttachStyle.of(AttachMode.FOLLOW, settings, 1), PlayerPose(0.0, 64.0, 0.0, 0f), "w", 0, factory)
        val spawned = model.teleports.size

        (1L..6L).forEach { rig.tick(PlayerPose(it * 0.5, 64.0, 0.0, 0f), it) }

        rig.ridesOwner shouldBe true
        (model.teleports.size > spawned) shouldBe true
        rig.particlePoint.x shouldBe (model.teleports.last().x plusOrMinus 1e-9)
    }

    test("bench 09/12: a FOLLOW model without the call is moved by position and rides nothing") {
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.FOLLOW))
        val factory = AttachEntityFactory({ UnspawnedEntity(UnridableModelEngineEntity()) }, { _, _ -> })
        val rig = AttachRig.spawn(AttachMode.FOLLOW, settings, AttachStyle.of(AttachMode.FOLLOW, settings, 1), PlayerPose(0.0, 64.0, 0.0, 0f), "w", 0, factory)

        rig.ridesOwner shouldBe false
        WornModelBridge { error("no warning: a display model never walks beside") }.walkBesideOwner(UnridableModelEngineEntity()) shouldBe false
    }
})
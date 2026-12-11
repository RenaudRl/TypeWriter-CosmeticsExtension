package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachEntityFactory
import btcrenaud.cosmetics.attach.AttachRig
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.AttachStyle
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.UnspawnedEntity
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.BoneTurn
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.RotationMode
import btcrenaud.cosmetics.service.ActiveCosmetic
import btcrenaud.cosmetics.service.AttachDisplayProperties
import btcrenaud.cosmetics.service.PassengerResends
import btcrenaud.cosmetics.service.ViewedEntity
import btcrenaud.cosmetics.service.ViewerKey
import btcrenaud.cosmetics.service.ViewerSyncPlan
import btcrenaud.cosmetics.service.WornModelBridge
import com.typewritermc.engine.paper.entry.entity.PositionProperty
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import java.util.UUID
import org.bukkit.entity.Player

/**
 * Like a BetterModel entity: its id (1, see [BareEntity]) is its Interaction hitbox, its bones are display entities of
 * their own, and it takes the calls Cosmetics makes by name. Kept in step with `BetterModelEntity` by
 * `WornModelContractTest` (BetterModelExtension).
 */
internal class DisplayDrawnEntity(private val displays: IntArray) : BareEntity() {
    var carriedByOwner = false
    var turnsWithBody = false
    var hitboxesDropped = false
    val teleports = mutableListOf<PositionProperty>()

    fun rideOwner() { carriedByOwner = true }
    fun turnWithBody() { turnsWithBody = true }
    fun dropHitboxes() { hitboxesDropped = true }
    fun displayIds(): IntArray = displays.clone()
    var generation = 1
    fun trackerGeneration(): Int = generation

    override fun applyProperties(properties: List<com.typewritermc.engine.paper.entry.entries.EntityProperty>) {
        teleports += properties.filterIsInstance<PositionProperty>()
    }
}

/** A BetterModel entity of an older BetterModelExtension: none of the calls of a worn model. */
internal class OldBetterModelEntity : BareEntity()

/** A BetterModel entity whose calls fail. */
internal class FailingBetterModelEntity : BareEntity() {
    fun dropHitboxes(): Unit = error("no tracker")
    fun displayIds(): IntArray = error("no tracker")
    fun trackerGeneration(): Int = error("no tracker")
}

/** KO 4 of the bench (06/12): the BONE bag dragged behind its owner, and its hitbox caught his clicks. */
class WornModelBridgeSpec : FunSpec({
    val bones = intArrayOf(101, 102, 103)
    val warnings = mutableListOf<String>()
    val bridge = WornModelBridge { warnings += it }
    beforeEach { warnings.clear() }

    fun rideOwner(entity: com.typewritermc.engine.paper.entry.entity.FakeEntity) = AttachDisplayProperties.rideOwner(entity, bridge)

    test("KO4 a model drawn by displays rides its owner by its displays, never by its hitbox") {
        val model = DisplayDrawnEntity(bones)

        bridge.riderIds(model).asList() shouldContainExactly listOf(101, 102, 103)
    }

    test("KO4 an entity drawn by the entity that holds its id rides by that id") {
        bridge.riderIds(RecordingEntity(7)).asList() shouldContainExactly listOf(7)
    }

    test("KO4 a model drawn by displays is readied to ride its owner, an entity without the call is not") {
        val model = DisplayDrawnEntity(bones)

        rideOwner(model) shouldBe true
        model.carriedByOwner shouldBe true
        rideOwner(RecordingEntity(7)) shouldBe false
    }

    test("KO6 a BONE model turns with the look of its owner by default, and is told to turn with his body only when the category asks") {
        val byDefault = DisplayDrawnEntity(bones)
        val onBody = DisplayDrawnEntity(bones)

        AttachDisplayProperties.rideOwner(byDefault, bridge) shouldBe true
        AttachDisplayProperties.rideOwner(onBody, bridge, BoneTurn.BODY) shouldBe true

        byDefault.carriedByOwner shouldBe true
        byDefault.turnsWithBody shouldBe false
        onBody.carriedByOwner shouldBe true
        onBody.turnsWithBody shouldBe true
    }

    test("KO6 a model that cannot ride is not told to turn: its body choice is not asked") {
        val old = OldBetterModelEntity()
        // Its own bridge: a bridge reports an entity class once, which would take the report of the test below.
        val fresh = WornModelBridge { warnings += it }

        AttachDisplayProperties.rideOwner(old, fresh, BoneTurn.BODY) shouldBe false
        warnings shouldHaveSize 1
        warnings.single().contains("rideOwner") shouldBe true
    }

    test("KO4 a BONE BetterModel model is a passenger of its owner, the client carries it: no position is ever sent") {
        val model = DisplayDrawnEntity(bones)
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.BONE)).copy(offset = Vec3(0.0, -0.75, -0.15))
        val styled = mutableListOf<AttachStyle>()
        val factory = AttachEntityFactory(
            newModel = { UnspawnedEntity(model) },
            applyStyle = { _, style -> styled += style },
            rideOwner = ::rideOwner,
        )
        val owner = PlayerPose(10.0, 64.0, 20.0, 90f)
        val rig = AttachRig.spawn(AttachMode.BONE, settings, AttachStyle.of(AttachMode.BONE, settings, 2), owner, "w", 0, factory)
        val spawnPosition = model.teleports.size

        (1L..10L).forEach { rig.tick(PlayerPose(owner.x + it, owner.y, owner.z, owner.bodyYaw + it), it) }

        rig.ridesOwner shouldBe true
        model.teleports.size shouldBe spawnPosition
        // The offset rides as a display translation, from the top of the head, and nothing glides.
        styled.single().translation shouldBe Vec3(0.0, -0.75, -0.15)
        styled.single().teleportTicks shouldBe 0
    }

    // --- the observer (bots of 06/12 09:00, NB-COS: a second player saw none of the bag's entities) ---

    val ownerId = UUID.nameUUIDFromBytes("owner".toByteArray())
    val ownerVehicle = 42

    fun boneBag(): ActiveCosmetic {
        val model = DisplayDrawnEntity(bones)
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.BONE))
        val factory = AttachEntityFactory({ UnspawnedEntity(model) }, { _, _ -> }, ::rideOwner)
        val rig = AttachRig.spawn(AttachMode.BONE, settings, AttachStyle.of(AttachMode.BONE, settings, 2), PlayerPose(0.0, 64.0, 0.0, 0f), "w", 0, factory)
        return ActiveCosmetic("bag", mockk<Player>(relaxed = true), rig.entities, CosmeticDefinitionEntry(), UUID.randomUUID(), ownerVehicle, rig)
    }

    fun ActiveCosmetic.viewed() = entities.associate { ViewerKey(ownerId, it.entityId) to ViewedEntity(this, it) }

    test("KO4 a second viewer is shown the bag, then sent the owner's passenger list naming the displays of its bones") {
        val bag = boneBag()

        val plan = ViewerSyncPlan.of(current = emptyMap(), desired = bag.viewed(), riderIds = bridge::riderIds)

        plan.added.values.map { it.entity } shouldContainExactly bag.entities
        plan.removed shouldBe emptyMap()
        plan.mounts.keys shouldContainExactly setOf(ownerVehicle)
        plan.mounts.getValue(ownerVehicle).asList() shouldContainExactly listOf(101, 102, 103)
    }

    test("KO4 a viewer who already sees the bag is planned its passenger list again, and one who leaves gets the vehicle emptied of it") {
        val bag = boneBag()
        val seen = bag.viewed()

        ViewerSyncPlan.of(current = seen, desired = seen, riderIds = bridge::riderIds).let { again ->
            again.added shouldBe emptyMap()
            again.mounts.getValue(ownerVehicle).asList() shouldContainExactly listOf(101, 102, 103)
        }
        ViewerSyncPlan.of(current = seen, desired = emptyMap(), riderIds = bridge::riderIds).let { left ->
            left.removed.keys shouldContainExactly seen.keys
            left.mounts.getValue(ownerVehicle).asList() shouldBe emptyList()
        }
    }

    test("a teleported cosmetic (FLOAT) is shown to a second viewer and sends no passenger list") {
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = AttachMode.FLOAT))
        // A FLOAT that cannot ride (a plain item, which the server sways): an animated one rides (AttachRigSpec 3.34).
        val factory = AttachEntityFactory({ UnspawnedEntity(DisplayDrawnEntity(bones)) }, { _, _ -> }, ::rideOwner, holdIdle = { false })
        val rig = AttachRig.spawn(AttachMode.FLOAT, settings, AttachStyle.of(AttachMode.FLOAT, settings, 2), PlayerPose(0.0, 64.0, 0.0, 0f), "w", 0, factory)
        val drone = ActiveCosmetic("drone", mockk<Player>(relaxed = true), rig.entities, CosmeticDefinitionEntry(), UUID.randomUUID(), ownerVehicle, rig)

        val plan = ViewerSyncPlan.of(emptyMap(), drone.viewed(), bridge::riderIds)

        plan.added.size shouldBe 1
        plan.mounts shouldBe emptyMap()
    }

    test("KO4 a worn model is told to drop its hitboxes; an entity without the call is left alone, unreported") {
        val model = DisplayDrawnEntity(bones)

        bridge.dropHitboxes(model) shouldBe true
        model.hitboxesDropped shouldBe true
        bridge.dropHitboxes(RecordingEntity(7)) shouldBe false
        warnings shouldBe emptyList()
    }

    // --- review of KO 4: what fails must be seen, and must not stop the sync ---

    test("a BetterModel entity without the calls is reported once: its hitbox would come back in silence") {
        val old = OldBetterModelEntity()

        bridge.dropHitboxes(old) shouldBe false
        bridge.dropHitboxes(old) shouldBe false
        bridge.rideOwner(old) shouldBe false

        warnings shouldHaveSize 2
        warnings[0].contains("dropHitboxes") shouldBe true
        warnings[1].contains("rideOwner") shouldBe true
    }

    test("a failing call is reported and answered as best it can: no box dropped, nothing carried, the sync goes on") {
        val failing = FailingBetterModelEntity()

        bridge.dropHitboxes(failing) shouldBe false
        bridge.riderIds(failing).asList() shouldBe emptyList()
        bridge.riderIds(failing).asList() shouldBe emptyList()

        warnings shouldHaveSize 2
    }

    test("a legacy body-relative BetterModel cosmetic is readied to turn with its owner, a head-relative one is not") {
        val riding = DisplayDrawnEntity(bones)
        val following = DisplayDrawnEntity(bones)

        bridge.readyLegacy(riding, RotationMode.RELATIVE_TO_BODY) shouldBe true
        bridge.readyLegacy(following, RotationMode.RELATIVE_TO_HEAD) shouldBe false

        riding.carriedByOwner shouldBe true
        following.carriedByOwner shouldBe false
        // Its rotation mode says body: it keeps turning with the body, whatever a BONE category defaults to.
        riding.turnsWithBody shouldBe true
    }

    // --- the sync runs on a change: a rebuilt tracker (new displays to mount) must be told by the entity, cheaply ---

    test("the generation of a tracker is asked by name, 0 for an entity without the call, and a failing call is reported once and answered 0") {
        val model = DisplayDrawnEntity(bones)

        bridge.trackerGeneration(model) shouldBe 1
        model.generation = 2
        bridge.trackerGeneration(model) shouldBe 2
        bridge.trackerGeneration(RecordingEntity(7)) shouldBe 0
        bridge.trackerGeneration(OldBetterModelEntity()) shouldBe 0
        warnings shouldBe emptyList()

        bridge.trackerGeneration(FailingBetterModelEntity()) shouldBe 0
        bridge.trackerGeneration(FailingBetterModelEntity()) shouldBe 0
        warnings shouldHaveSize 1
    }
    // --- review of KO 4: the passenger list leaves only when it changed, or for a client that may have lost it ---

    test("an unchanged passenger list is not sent again before the refresh, a changed one at once") {
        val resends = PassengerResends(refreshNanos = 2_000)
        val viewer = UUID.nameUUIDFromBytes("viewer".toByteArray())

        resends.shouldSend(viewer, ownerVehicle, bones, nowNanos = 0) shouldBe true
        resends.shouldSend(viewer, ownerVehicle, bones, nowNanos = 1_000) shouldBe false
        resends.shouldSend(viewer, ownerVehicle, intArrayOf(201, 202), nowNanos = 1_100) shouldBe true
        resends.shouldSend(viewer, ownerVehicle, intArrayOf(201, 202), nowNanos = 3_100) shouldBe true
        resends.shouldSend(UUID.randomUUID(), ownerVehicle, intArrayOf(201, 202), nowNanos = 3_200) shouldBe true
    }

    test("a viewer who comes back after leaving is sent the list again") {
        val resends = PassengerResends(refreshNanos = 2_000)
        val viewer = UUID.nameUUIDFromBytes("viewer".toByteArray())

        resends.shouldSend(viewer, ownerVehicle, bones, nowNanos = 0) shouldBe true
        resends.forget(viewer)

        resends.shouldSend(viewer, ownerVehicle, bones, nowNanos = 10) shouldBe true
    }
})

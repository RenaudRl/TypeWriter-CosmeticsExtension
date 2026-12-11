package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.AttachEntityFactory
import btcrenaud.cosmetics.attach.AttachRig
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.AttachStyle
import btcrenaud.cosmetics.attach.AttachVisibility
import btcrenaud.cosmetics.attach.PlayerAttachState
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.entries.AttachMode
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.service.ActiveCosmetic
import btcrenaud.cosmetics.service.CosmeticSessions
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.bukkit.entity.Player
import java.util.UUID

/** what the lifecycle table of the attach lifecycle decides, and that a removal leaves nothing behind. */
class AttachLifecycleSpec : FunSpec({
    val alive = PlayerAttachState(online = true, dead = false, invisible = false, spectator = false)

    // --- the decision "drawn or not", one test per row of the table ---

    test("3.8 connection: an online player who is alive and visible is drawn") {
        AttachVisibility.drawn(alive) shouldBe true
    }

    test("3.8 death: a dead player is not drawn, and is again once respawned") {
        AttachVisibility.drawn(alive.copy(dead = true)) shouldBe false
        AttachVisibility.drawn(alive.copy(dead = false)) shouldBe true
    }

    test("3.8 world change: a session built in another world is stale, one built in the current world is not") {
        val overworld = UUID.randomUUID()
        val nether = UUID.randomUUID()

        AttachVisibility.isStale(sessionWorld = overworld, currentWorld = nether) shouldBe true
        AttachVisibility.isStale(sessionWorld = overworld, currentWorld = overworld) shouldBe false
    }

    test("3.8 invisibility effect: an invisible player is not drawn while the effect lasts") {
        AttachVisibility.drawn(alive.copy(invisible = true)) shouldBe false
        AttachVisibility.drawn(alive.copy(invisible = false)) shouldBe true
    }

    test("3.8 spectator mode: a spectator is not drawn while the mode lasts") {
        AttachVisibility.drawn(alive.copy(spectator = true)) shouldBe false
        AttachVisibility.drawn(alive.copy(spectator = false)) shouldBe true
    }

    test("3.8 disconnection: a player who is no longer online is not drawn, whatever else holds") {
        AttachVisibility.drawn(alive.copy(online = false)) shouldBe false
    }

    // --- the registry after a removal ---

    val player = PlayerPose(0.0, 64.0, 0.0, 0f)

    fun attachedRig(mode: AttachMode, entities: RecordingEntities): AttachRig {
        val settings = AttachSettings.of(CosmeticCategoryEntry(attachMode = mode))
        // Only BONE rides here: FLOAT stands for a teleported cosmetic (an animated one would ride, see AttachRigSpec 3.34).
        val factory = AttachEntityFactory({ entities.pending() }, { _, _ -> }, { mode == AttachMode.BONE })
        return AttachRig.spawn(mode, settings, AttachStyle.of(mode, settings, 1), player, "world", 0, factory)
    }

    fun active(category: String, entities: List<FakeEntity>, rig: AttachRig?, owner: Player, vehicleId: Int = 5) =
        ActiveCosmetic(category, owner, entities, CosmeticDefinitionEntry(), UUID.randomUUID(), vehicleId, rig)

    test("3.8 after a player is removed, the registry holds no entity for them, and the others are untouched") {
        val sessions = CosmeticSessions()
        val ownerId = UUID.randomUUID()
        val otherId = UUID.randomUUID()
        val owner = mockk<Player>()

        val legacy = RecordingEntities(1)
        val bone = RecordingEntities(100)
        val float = RecordingEntities(200)
        val orbit = RecordingEntities(400)
        val legacyEntity = legacy.create()
        sessions.put(ownerId, "hats", active("hat", listOf(legacyEntity), null, owner))
        attachedRig(AttachMode.BONE, bone).let { sessions.put(ownerId, "packs", active("pack", it.entities, it, owner)) }
        attachedRig(AttachMode.FLOAT, float).let { sessions.put(ownerId, "totems", active("totem", it.entities, it, owner)) }
        attachedRig(AttachMode.ORBIT, orbit).let { sessions.put(otherId, "orbs", active("orbs", it.entities, it, owner)) }
        sessions.entityIdsOf(ownerId) shouldContainExactlyInAnyOrder listOf(1, 100, 200)

        val removed = sessions.removeAll(ownerId)
        removed.forEach(ActiveCosmetic::dispose)

        sessions.entityIdsOf(ownerId) shouldBe emptyList()
        sessions.entityIdsOf(otherId).size shouldBe 1
        (listOf(legacyEntity) + bone.created + float.created).all { it.disposed } shouldBe true
        orbit.created.none { it.disposed } shouldBe true
    }

    test("3.8 removing one category removes its entities and keeps the other categories") {
        val sessions = CosmeticSessions()
        val ownerId = UUID.randomUUID()
        val owner = mockk<Player>()
        val float = RecordingEntities(200)
        val bone = RecordingEntities(100)
        attachedRig(AttachMode.FLOAT, float).let { sessions.put(ownerId, "totems", active("totem", it.entities, it, owner)) }
        attachedRig(AttachMode.BONE, bone).let { sessions.put(ownerId, "packs", active("pack", it.entities, it, owner)) }

        sessions.remove(ownerId, "totems")?.dispose()

        sessions.entityIdsOf(ownerId) shouldContainExactly listOf(100)
        float.created.all { it.disposed } shouldBe true
        bone.created.none { it.disposed } shouldBe true
        sessions.remove(ownerId, "totems") shouldBe null
    }

    test("3.8 a BONE session is carried by the owner, a FLOAT one is not, and a legacy one follows its rotation mode") {
        val owner = mockk<Player>()
        val boneRig = attachedRig(AttachMode.BONE, RecordingEntities())
        val floatRig = attachedRig(AttachMode.FLOAT, RecordingEntities())

        active("pack", boneRig.entities, boneRig, owner).ridesOwner shouldBe true
        active("totem", floatRig.entities, floatRig, owner).ridesOwner shouldBe false
        active("legacy", listOf(RecordingEntity(1)), null, owner).ridesOwner shouldBe true
    }
})

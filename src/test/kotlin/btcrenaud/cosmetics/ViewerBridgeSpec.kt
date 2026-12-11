package btcrenaud.cosmetics

import btcrenaud.cosmetics.service.ViewerBridge
import com.typewritermc.engine.paper.entry.entity.EntityIdentity
import com.typewritermc.engine.paper.entry.entity.EntityState
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import com.typewritermc.engine.paper.entry.entries.EntityProperty
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import java.util.UUID
import org.bukkit.entity.Player

/** The client entity EntityLib keeps for a [LazyWrapperEntity]: it records who it was shown to. */
internal class ClientEntity {
    val viewers = mutableListOf<UUID>()
    fun addViewer(viewerId: UUID) { viewers += viewerId }
    fun removeViewer(viewerId: UUID) { viewers -= viewerId }
}

/** Plain FakeEntity with none of the abstract work: the shape that matters is what the subclasses add. */
internal abstract class BareEntity : FakeEntity(mockk<Player>(relaxed = true)) {
    override val identity = EntityIdentity(1, UUID.nameUUIDFromBytes("bare".toByteArray()))
    override val state = EntityState()
    override fun applyProperties(properties: List<EntityProperty>) {}
    override fun addPassenger(entity: FakeEntity) {}
    override fun removePassenger(entity: FakeEntity) {}
    override fun contains(entityId: Int) = false
}

/** Like EntityExtension's WrapperFakeEntity: `protected val entity by lazy`, so no field `entity`, only `entity$delegate` and `getEntity()`. */
internal class LazyWrapperEntity : BareEntity() {
    protected val entity: ClientEntity by lazy(LazyThreadSafetyMode.NONE) { ClientEntity() }
    val shownTo: List<UUID> get() = entity.viewers
}

/** Like a BetterModel entity: it takes viewers itself. */
internal class ViewerAwareEntity : BareEntity() {
    val shownTo = mutableListOf<UUID>()
    fun addViewer(viewerId: UUID) { shownTo += viewerId }
    fun removeViewer(viewerId: UUID) { shownTo -= viewerId }
}

class ViewerBridgeSpec : FunSpec({
    val other = UUID.nameUUIDFromBytes("second viewer".toByteArray())

    test("4.3 a wrapper whose client entity is a lazy delegate is shown to a second viewer") {
        val entity = LazyWrapperEntity()
        // The cause of the silent failure: the old lookup read a field called "entity", which a lazy property does not have.
        LazyWrapperEntity::class.java.declaredFields.map { it.name } shouldBe listOf("entity\$delegate")

        ViewerBridge.invoke(entity, "addViewer", other) shouldBe true
        entity.shownTo shouldBe listOf(other)

        ViewerBridge.invoke(entity, "removeViewer", other) shouldBe true
        entity.shownTo shouldBe emptyList()
    }

    test("4.3 an entity that takes viewers itself is shown to a second viewer") {
        val entity = ViewerAwareEntity()

        ViewerBridge.invoke(entity, "addViewer", other) shouldBe true
        entity.shownTo shouldBe listOf(other)
    }

    test("4.3 an entity that cannot take a viewer is reported, not ignored") {
        ViewerBridge.invoke(object : BareEntity() {}, "addViewer", other) shouldBe false
    }
})

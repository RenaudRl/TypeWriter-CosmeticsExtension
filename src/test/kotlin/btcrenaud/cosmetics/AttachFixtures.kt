package btcrenaud.cosmetics

import btcrenaud.cosmetics.attach.UnspawnedEntity
import com.typewritermc.engine.paper.entry.entity.EntityIdentity
import com.typewritermc.engine.paper.entry.entity.EntityState
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import com.typewritermc.engine.paper.entry.entity.PositionProperty
import com.typewritermc.engine.paper.entry.entries.EntityProperty
import io.mockk.mockk
import org.bukkit.entity.Player
import java.util.UUID

/** A [FakeEntity] that records what the attach code asks of it, with no packet and no server. */
internal class RecordingEntity(
    private val id: Int,
    player: Player = mockk(relaxed = true),
    /** Like a BetterModel entity, which has no tracker before its spawn: what it is given earlier is remembered by [FakeEntity] but never applied. */
    private val ignoresPropertiesBeforeSpawn: Boolean = false,
) : FakeEntity(player) {
    val applied = mutableListOf<EntityProperty>()
    var spawnedAt: PositionProperty? = null
    var ticks = 0
    var disposed = false

    val teleports: List<PositionProperty> get() = applied.filterIsInstance<PositionProperty>()

    override val identity = EntityIdentity(id, UUID.nameUUIDFromBytes(id.toString().toByteArray()))
    override val state = EntityState()

    override fun applyProperties(properties: List<EntityProperty>) {
        if (ignoresPropertiesBeforeSpawn && spawnedAt == null) return
        applied += properties
    }

    override fun spawn(location: PositionProperty) {
        super.spawn(location)
        spawnedAt = location
    }

    override fun tick() {
        ticks++
    }

    override fun addPassenger(entity: FakeEntity) {}

    override fun removePassenger(entity: FakeEntity) {}

    override fun contains(entityId: Int): Boolean = entityId == id

    override fun dispose() {
        super.dispose()
        disposed = true
    }
}

/** Hands out [RecordingEntity] with increasing ids, and remembers them in creation order. */
internal class RecordingEntities(firstId: Int = 1000, private val ignoresPropertiesBeforeSpawn: Boolean = false) {
    private var next = firstId
    val created = mutableListOf<RecordingEntity>()

    fun create(): RecordingEntity =
        RecordingEntity(next++, ignoresPropertiesBeforeSpawn = ignoresPropertiesBeforeSpawn).also { created += it }

    /** A new entity, not spawned, that will be given [properties] once it is. */
    fun pending(properties: List<EntityProperty> = emptyList()): UnspawnedEntity = UnspawnedEntity(create(), properties)
}

/** A property that no code of the extension knows: it only has to travel from the definition to the entity. */
internal data class MarkerProperty(val label: String) : EntityProperty

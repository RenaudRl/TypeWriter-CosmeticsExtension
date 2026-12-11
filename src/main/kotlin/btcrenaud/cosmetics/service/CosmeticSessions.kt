package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.attach.AttachRig
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.RotationMode
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import org.bukkit.entity.Player
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * One drawn category of one player. [entities] is everything spawned for it; [rig] is set for an
 * attached category and null for the historical one, which has a single entity.
 */
internal class ActiveCosmetic(
    val cosmeticId: String,
    val owner: Player,
    val entities: List<FakeEntity>,
    val definition: CosmeticDefinitionEntry,
    val worldId: UUID,
    val vehicleEntityId: Int,
    val rig: AttachRig?,
) {
    /** Whether the entities are passengers of the owner (the client places them) rather than teleported. */
    val ridesOwner: Boolean = rig?.ridesOwner ?: (definition.rotationMode == RotationMode.RELATIVE_TO_BODY)

    /**
     * Where the owner stood at its last tick, written by the owner's thread and read by the viewers' threads: an immutable
     * value in a volatile field, so no viewer ever has to read the owner's location (a region thread must not).
     */
    @Volatile
    var ownerPosition: Vec3? = null
        private set

    /** Publishes the position of the owner; call it on the owner's own thread. */
    fun publishOwnerPosition(pose: PlayerPose) {
        ownerPosition = Vec3(pose.x, pose.y, pose.z)
    }

    fun dispose() = entities.forEach(FakeEntity::dispose)
}

/** The registry of drawn categories, per player and category key. It owns the sessions until a caller removes one and disposes it. */
internal class CosmeticSessions {
    private val byPlayer = ConcurrentHashMap<UUID, MutableMap<String, ActiveCosmetic>>()
    private val changes = AtomicLong()

    /** Counts the sessions put and taken out: what the viewers' sync reads to know that the entities they are shown may have changed. */
    val version: Long get() = changes.get()

    /** The sessions of [playerId], created empty on first use. A caller that adds or takes one through this map goes through [put] and [remove] instead, which count. */
    fun of(playerId: UUID): MutableMap<String, ActiveCosmetic> = byPlayer.computeIfAbsent(playerId) { ConcurrentHashMap() }

    fun put(playerId: UUID, category: String, session: ActiveCosmetic) {
        of(playerId)[category] = session
        changes.incrementAndGet()
    }

    /** Takes one session out of the registry; the caller disposes it. */
    fun remove(playerId: UUID, category: String): ActiveCosmetic? = byPlayer[playerId]?.remove(category).also { changes.incrementAndGet() }

    /** Takes every session of the player out of the registry, leaving no entry for them; the caller disposes them. */
    fun removeAll(playerId: UUID): List<ActiveCosmetic> = byPlayer.remove(playerId)?.values?.toList().orEmpty().also { changes.incrementAndGet() }

    /** Takes everything out, for an unload. */
    fun removeEverything(): List<ActiveCosmetic> = byPlayer.keys.toList().flatMap(::removeAll)

    /** Whether [playerId] wears a category whose models ride him; reads only, so a player without sessions is not given an empty map. */
    fun hasRider(playerId: UUID): Boolean = byPlayer[playerId]?.values?.any { it.ridesOwner } == true

    fun entityIdsOf(playerId: UUID): List<Int> = byPlayer[playerId]?.values?.flatMap { session -> session.entities.map(FakeEntity::entityId) }.orEmpty()

    fun forEach(action: (ownerId: UUID, session: ActiveCosmetic) -> Unit) {
        byPlayer.forEach { (ownerId, sessions) -> sessions.values.forEach { action(ownerId, it) } }
    }
}

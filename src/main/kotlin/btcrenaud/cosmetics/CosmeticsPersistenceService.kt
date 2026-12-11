package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticCategoryMigration
import com.typewritermc.core.entries.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.bukkit.entity.Player
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * In-memory state and asynchronous persistence for cosmetics.
 *
 * Player/region threads only update immutable snapshots and schedule a write. AssetManager is
 * called from the IO scope, never through runBlocking from a command, listener, or region tick.
 */
object CosmeticsPersistenceService {
    private val logger = LoggerFactory.getLogger(CosmeticsPersistenceService::class.java)
    // Replaced by start() after a shutdown: a cancelled scope cannot launch anything again.
    @Volatile private var scope = newScope()
    private val stateLock = ReentrantLock()
    private val persistenceLock = Mutex()

    // Storage key (the player UUID) -> (Category -> CosmeticID)
    private val activeCosmeticsCache = ConcurrentHashMap<String, Map<String, String>>()
    // UUID -> Set(CosmeticID) -- Global Unlocks
    private val unlockedCosmeticsCache = ConcurrentHashMap<UUID, Set<String>>()

    /** Groups changes into one write per window; replaceable by tests. */
    internal var writer = newWriter()

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun newWriter() = CoalescingWriter(
        scope = scope,
        windowMillis = { setting(CosmeticsSettingsEntry.DEFAULT_SAVE_WINDOW_MS) { it.saveWindowMs }.toLong() },
        retryCount = { setting(CosmeticsSettingsEntry.DEFAULT_SAVE_RETRY_COUNT) { it.saveRetryCount } },
        retryDelayMillis = { setting(CosmeticsSettingsEntry.DEFAULT_SAVE_RETRY_DELAY_MS) { it.saveRetryDelayMs }.toLong() },
        write = ::persistLatest,
        report = { message, cause -> if (cause != null) logger.error(message, cause) else logger.error(message) },
    )

    internal val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    data class PlayerCosmeticData(
        val active: Map<String, String> = emptyMap(),
        val unlocked: Set<String> = emptySet(),
    )

    // Set only once the stored artifact was read and decoded (or does not exist yet); gates every write.
    @Volatile private var cosmeticsLoaded = false

    /** False until the cosmetics artifact was read: before that the active and unlocked maps are empty, not the player's. */
    internal val isCosmeticsDataLoaded: Boolean get() = cosmeticsLoaded

    /** Where the artifact lives; replaceable by tests. */
    internal var store: ArtifactStore = EngineArtifactStore

    /**
     * The single UUID -> storage key rule, shared by read, write, removal and reset. Replaceable by tests, and the seam a
     * server with per-profile data would hook into (one key per profile instead of one per player).
     */
    internal var keyResolver: (UUID) -> String = { it.toString() }

    fun getActiveKey(player: Player): String = keyResolver(player.uniqueId)

    /** Starts a delayed, asynchronous load after the Typewriter registry is ready. */
    fun loadDataAsync(): Job = scope.launch {
        loadCosmeticsData()
    }

    /** Flushes the latest state before shutdown. Safe to call from the extension coroutine. */
    suspend fun flush() {
        writer.cancelPending()
        persistLatest()
    }

    /** Writes what memory holds, then reads the stored data again (`/tw cosmetics reload`, after the artifact was edited by hand). */
    suspend fun reloadStoredData() {
        flush()
        loadCosmeticsData()
    }

    suspend fun shutdown() {
        flush()
        scope.cancel()
    }

    /**
     * Makes the service usable again after [shutdown], e.g. when the extension is reloaded: gives it a live
     * scope and a writer on it, and forgets that data was loaded. Does nothing on a running service.
     */
    fun start() {
        if (scope.isActive) return
        scope = newScope()
        writer = newWriter()
        cosmeticsLoaded = false
    }

    /**
     * Reads the artifact. Failure is logged here and returned, so the caller does not mark the data loaded;
     * a null content means nothing was ever stored, which is a clean start.
     */
    private suspend fun readArtifact(): Result<String?> {
        if (!store.isConfigured()) {
            logger.warn("Cosmetics persistence: the cosmetics artifact entry is missing or has no id; data cannot be loaded or saved.")
            return Result.failure(IllegalStateException("artifact not configured"))
        }
        return try {
            Result.success(store.read())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logger.error("Failed to load cosmetics data", error)
            Result.failure(error)
        }
    }

    /** The key of the category entry with this id, or null; replaceable by tests. */
    internal var categoryLookup: (String) -> String? = { id -> Query.findById(CosmeticCategoryEntry::class, id)?.key }

    /**
     * Active cosmetics are stored per category key. Keys written when a category was a short string (`hat`)
     * become the id of the category entry (`cosmetic_cat_hat`), by the rule of [CosmeticCategoryMigration].
     * A key that designates no category is kept, and a key already in current form wins over an old one.
     */
    internal fun migrateActiveCategories(active: Map<String, String>, lookup: (String) -> String?): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val renamed = mutableListOf<Pair<String, String>>()
        active.forEach { (key, cosmeticId) ->
            val target = CosmeticCategoryMigration.resolve(key, lookup) ?: key
            if (target == key) result[key] = cosmeticId else renamed += target to cosmeticId
        }
        renamed.forEach { (target, cosmeticId) -> result.putIfAbsent(target, cosmeticId) }
        return result
    }

    internal suspend fun loadCosmeticsData() {
        cosmeticsLoaded = false
        // What memory holds before the read: only the changes made after it (during the read) are kept over the stored data.
        val activeBefore = stateLock.withLock { activeCosmeticsCache.toMap() }
        val unlockedBefore = stateLock.withLock { unlockedCosmeticsCache.toMap() }
        val content = readArtifact().getOrElse { return }
        if (content.isNullOrBlank()) {
            cosmeticsLoaded = true
            return
        }

        runCatching { json.decodeFromString<Map<String, PlayerCosmeticData>>(content) }
            .onSuccess { data ->
                val active = mutableMapOf<String, Map<String, String>>()
                val unlocked = mutableMapOf<UUID, Set<String>>()
                var migrated = false
                data.forEach { (key, playerData) ->
                    val activeNow = migrateActiveCategories(playerData.active, categoryLookup)
                    if (activeNow != playerData.active) migrated = true
                    if (activeNow.isNotEmpty()) active[key] = activeNow
                    val uuid = key.toUuidOrNull()
                    if (uuid != null && playerData.unlocked.isNotEmpty()) {
                        unlocked[uuid] = playerData.unlocked.toSet()
                    } else if (playerData.unlocked.isNotEmpty()) {
                        logger.warn(
                            "Dropping {} unlocked cosmetic(s) for key '{}': not a player UUID.",
                            playerData.unlocked.size,
                            key,
                        )
                    }
                }
                val changedDuringLoad = stateLock.withLock {
                    val activeNow = activeCosmeticsCache.toMap()
                    val unlockedNow = unlockedCosmeticsCache.toMap()
                    activeCosmeticsCache.clear()
                    activeCosmeticsCache.putAll(mergeChanges(active, activeBefore, activeNow, ::mergeActive))
                    unlockedCosmeticsCache.clear()
                    unlockedCosmeticsCache.putAll(mergeChanges(unlocked, unlockedBefore, unlockedNow, ::mergeUnlocked))
                    activeNow != activeBefore || unlockedNow != unlockedBefore
                }
                cosmeticsLoaded = true
                logger.info("Loaded cosmetics data.")
                // The saves asked during the load were refused by the guard: the merged state is written now.
                if (changedDuringLoad) writer.request(null)
                if (migrated) {
                    logger.info("Migrated stored active-cosmetic category keys to category entry ids; the state will be rewritten.")
                    writer.request(null)
                }
            }
            .onFailure { logger.error("Failed to parse cosmetics data; the stored file is left untouched and cosmetics are not saved until it loads.", it) }
    }

    /**
     * [stored], with the changes memory saw between [before] and [now] replayed on it, player by player; a player whose
     * value did not change keeps the stored one. [merge] replays one player's change and returns null for nothing left.
     */
    internal fun <K, V> mergeChanges(
        stored: Map<K, V>,
        before: Map<K, V>,
        now: Map<K, V>,
        merge: (stored: V?, before: V?, now: V?) -> V?,
    ): Map<K, V> {
        val result = stored.toMutableMap()
        (before.keys + now.keys).filter { before[it] != now[it] }.forEach { key ->
            val merged = merge(stored[key], before[key], now[key])
            if (merged == null) result.remove(key) else result[key] = merged
        }
        return result
    }

    /** Categories equipped or unequipped meanwhile replace or drop the stored ones; the others stay as stored. */
    internal fun mergeActive(stored: Map<String, String>?, before: Map<String, String>?, now: Map<String, String>?): Map<String, String>? {
        val was = before.orEmpty()
        val nowOrEmpty = now.orEmpty()
        val result = stored.orEmpty().toMutableMap()
        (was.keys + nowOrEmpty.keys).filter { was[it] != nowOrEmpty[it] }.forEach { category ->
            val cosmetic = nowOrEmpty[category]
            if (cosmetic == null) result.remove(category) else result[category] = cosmetic
        }
        return result.takeIf { it.isNotEmpty() }
    }

    /** Unlocks given meanwhile are added to the stored ones, the ones revoked meanwhile are taken away. */
    internal fun mergeUnlocked(stored: Set<String>?, before: Set<String>?, now: Set<String>?): Set<String>? {
        val was = before.orEmpty()
        val nowOrEmpty = now.orEmpty()
        return (stored.orEmpty() + (nowOrEmpty - was) - (was - nowOrEmpty)).takeIf { it.isNotEmpty() }
    }

    fun getActiveCosmetics(player: Player): Map<String, String> =
        activeCosmeticsCache[getActiveKey(player)].orEmpty()

    private class KeyAt(val key: String, val atNanos: Long)

    private val tickKeys = ConcurrentHashMap<UUID, KeyAt>()

    // Technical pacing, not a gameplay value: the storage key of a player is asked again this often by the drawing task.
    private const val TICK_KEY_WINDOW_NANOS = 1_000_000_000L

    /**
     * [getActiveCosmetics] for the drawing task, which asks at every tick: the storage key is kept for a second, so a
     * [keyResolver] that does real work (a profile lookup) is not called 20 times a second per player. Reads and writes of
     * the cosmetics of a player, menus and commands, keep resolving the key each time.
     */
    internal fun getActiveCosmeticsAtTick(player: Player, nowNanos: Long = System.nanoTime()): Map<String, String> {
        val cached = tickKeys[player.uniqueId]
        val key = if (cached != null && nowNanos - cached.atNanos < TICK_KEY_WINDOW_NANOS) {
            cached.key
        } else {
            getActiveKey(player).also { tickKeys[player.uniqueId] = KeyAt(it, nowNanos) }
        }
        return activeCosmeticsCache[key].orEmpty()
    }

    /** Drops the key kept for [uuid]: only the quit of the player calls it. */
    internal fun forgetTickKey(uuid: UUID) {
        tickKeys.remove(uuid)
    }

    fun getActiveCosmetics(key: String): Map<String, String> =
        activeCosmeticsCache[key].orEmpty()

    fun equipCosmetic(player: Player, category: String, cosmeticId: String) {
        stateLock.withLock {
            val key = getActiveKey(player)
            activeCosmeticsCache[key] = activeCosmeticsCache[key].orEmpty() + (category to cosmeticId)
        }
        scheduleSave(player.uniqueId)
    }

    fun unequipCosmetic(player: Player, category: String) {
        stateLock.withLock {
            val key = getActiveKey(player)
            val current = activeCosmeticsCache[key]?.toMutableMap() ?: return@withLock
            current.remove(category)
            if (current.isEmpty()) activeCosmeticsCache.remove(key)
            else activeCosmeticsCache[key] = current.toMap()
        }
        scheduleSave(player.uniqueId)
    }

    fun getUnlockedCosmetics(uuid: UUID): Set<String> =
        unlockedCosmeticsCache[uuid].orEmpty()

    fun unlockCosmetic(uuid: UUID, cosmeticId: String) {
        stateLock.withLock { unlockedCosmeticsCache[uuid] = unlockedCosmeticsCache[uuid].orEmpty() + cosmeticId }
        scheduleSave(uuid)
    }

    /**
     * Adds an unlock and waits until the updated artifact has been written successfully.
     * Repeating an already granted unlock is a successful no-op, which makes shop retries safe.
     * The in-memory change is rolled back when durable persistence fails.
     */
    suspend fun unlockPersisted(uuid: UUID, cosmeticId: String): Boolean {
        if (cosmeticId.isBlank()) return false
        return persistenceLock.withLock {
            val alreadyPresent = stateLock.withLock { cosmeticId in unlockedCosmeticsCache[uuid].orEmpty() }
            if (!alreadyPresent) stateLock.withLock {
                unlockedCosmeticsCache[uuid] = unlockedCosmeticsCache[uuid].orEmpty() + cosmeticId
            }
            val persisted = runCatching { persistLatestLocked() }.getOrDefault(false)
            if (!persisted && !alreadyPresent) stateLock.withLock {
                unlockedCosmeticsCache.computeIfPresent(uuid) { _, current ->
                    current - cosmeticId
                }.also { current -> if (current?.isEmpty() == true) unlockedCosmeticsCache.remove(uuid) }
            }
            persisted
        }
    }

    fun revokeCosmetic(uuid: UUID, cosmeticId: String) {
        stateLock.withLock {
            val current = unlockedCosmeticsCache[uuid]?.toMutableSet() ?: return@withLock
            current.remove(cosmeticId)
            if (current.isEmpty()) unlockedCosmeticsCache.remove(uuid)
            else unlockedCosmeticsCache[uuid] = current.toSet()
        }
        scheduleSave(uuid)
    }

    fun resetCosmetics(uuid: UUID) {
        stateLock.withLock {
            unlockedCosmeticsCache.remove(uuid)
            activeCosmeticsCache.remove(keyResolver(uuid))
            activeCosmeticsCache.remove(uuid.toString()) // a key resolver that maps to profiles may have left UUID-keyed entries
        }
        scheduleSave(uuid)
    }

    private fun scheduleSave(owner: UUID) = writer.request(owner)

    /** Reads one tuning value from the settings entry; the default applies when the registry is not readable. */
    private fun setting(default: Int, read: (CosmeticsSettingsEntry) -> Int): Int =
        runCatching { read(CosmeticsSettingsEntry.read()) }.getOrDefault(default)

    private suspend fun persistLatest(): Boolean {
        return persistenceLock.withLock { persistLatestLocked() }
    }

    /** Writes the artifact; false when it could not be written, after logging why. */
    private suspend fun persistLatestLocked(): Boolean {
        if (!store.isConfigured()) return false
        // The in-memory state is empty until the stored one is loaded: writing it would erase the stored data.
        if (!cosmeticsLoaded) {
            logger.warn("Refusing to write cosmetics data: the stored data was not loaded successfully, so it is left untouched.")
            return false
        }
        return try {
            store.write(json.encodeToString(snapshotCosmetics()))
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            logger.error("Failed to save cosmetics data", error)
            false
        }
    }

    private fun snapshotCosmetics(): Map<String, PlayerCosmeticData> = stateLock.withLock {
        val result = mutableMapOf<String, PlayerCosmeticData>()
        activeCosmeticsCache.forEach { (key, active) ->
            result[key] = (result[key] ?: PlayerCosmeticData()).copy(active = active.toMap())
        }
        unlockedCosmeticsCache.forEach { (uuid, unlocked) ->
            val key = uuid.toString()
            result[key] = (result[key] ?: PlayerCosmeticData()).copy(unlocked = unlocked.toSet())
        }
        result.toMap()
    }

    private fun String.toUuidOrNull(): UUID? = runCatching { UUID.fromString(this) }.getOrNull()
}

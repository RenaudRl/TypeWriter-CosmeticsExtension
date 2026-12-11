package btcrenaud.cosmetics.service

import btcrenaud.cosmetics.CosmeticsPersistenceService
import btcrenaud.cosmetics.attach.AttachBounds
import btcrenaud.cosmetics.attach.AttachBudget
import btcrenaud.cosmetics.attach.AttachDependency
import btcrenaud.cosmetics.attach.AttachEntityFactory
import btcrenaud.cosmetics.attach.AttachPlan
import btcrenaud.cosmetics.attach.AttachPose
import btcrenaud.cosmetics.attach.AttachRequest
import btcrenaud.cosmetics.attach.AttachRig
import btcrenaud.cosmetics.attach.AttachSettings
import btcrenaud.cosmetics.attach.AttachStyle
import btcrenaud.cosmetics.attach.AttachVisibility
import btcrenaud.cosmetics.attach.FlightHold
import btcrenaud.cosmetics.attach.ParticleEmission
import btcrenaud.cosmetics.attach.PlayerAttachState
import btcrenaud.cosmetics.attach.PlayerPose
import btcrenaud.cosmetics.attach.SendFilter
import btcrenaud.cosmetics.attach.UnspawnedEntity
import btcrenaud.cosmetics.attach.Vec3
import btcrenaud.cosmetics.attach.wornItem
import btcrenaud.cosmetics.entries.AttachDependencyKind
import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.entries.RotationMode
import btcrenaud.cosmetics.menu.CosmeticsMenuCatalog
import com.typewritermc.core.entries.Query
import com.typewritermc.core.entries.priority
import com.typewritermc.engine.paper.entry.entries.EntityDefinitionEntry
import com.typewritermc.engine.paper.entry.entity.FakeEntity
import com.typewritermc.engine.paper.entry.entity.toProperty
import com.typewritermc.engine.paper.events.TypewriterUnloadEvent
import com.typewritermc.engine.paper.TypewriterPaperPlugin
import com.typewritermc.engine.paper.entry.entries.EntityProperty
import org.bukkit.Location
import io.papermc.paper.event.player.PlayerTrackEntityEvent
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass
import com.github.retrooper.packetevents.PacketEvents
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPassengers
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerRespawnEvent
import java.util.concurrent.atomic.AtomicReference
import org.slf4j.LoggerFactory

/**
 * Service responsible for spawning and managing cosmetic entities that follow players.
 * 
 * Simplified approach:
 * - RELATIVE_TO_HEAD / FIXED: Entity is teleported every tick to calculated position
 * - RELATIVE_TO_BODY: Entity is mounted on player (via riding packets) with offset handled by entity properties
 */
class CosmeticDisplayService : Listener {

    private val logger = LoggerFactory.getLogger(CosmeticDisplayService::class.java)
    private val plugin = JavaPlugin.getPlugin(TypewriterPaperPlugin::class.java)

    private val sessions = CosmeticSessions()
    private val playerTasks = PlayerTaskRegistry()
    private val trackers = ConcurrentHashMap<UUID, ActiveTracker>()

    /** Per player, created when he first wears an attached cosmetic; dropped with his tasks (stopPlayer) and on unload. */
    private val flightHolds = ConcurrentHashMap<UUID, FlightHold>()
    private val viewerEntities = ConcurrentHashMap<UUID, MutableMap<ViewerKey, ViewedEntity>>()
    private val viewerSync = ViewerSyncGate()

    /** The attached categories served to each player, kept until what they depend on changes. */
    private val servedPlans = ServedPlanMemo()

    /** The permission and criteria verdicts of the worn cosmetics that are not stored unlocks, asked again every `ownershipRecheckTicks`. */
    private val ownershipVerdicts = RecentVerdicts()
    private val unavailableViewerMethods = ConcurrentHashMap.newKeySet<String>()

    /** Broken cosmetics already reported: the attempt comes back every tick, the warning only once. */
    private val reportedBroken = ConcurrentHashMap.newKeySet<String>()

    /** Attached cosmetics whose rig could not be built: they are not retried (every tick) until the next reload. */
    private val failedRigs = ConcurrentHashMap.newKeySet<String>()

    /** `player|category` already reported as not drawn for lack of room under the cap: a single log, no in-game message. */
    private val reportedOverBudget = ConcurrentHashMap.newKeySet<String>()

    /** The calls made by name on the worn BetterModel models; what is missing or fails is logged once. */
    private val wornModels = WornModelBridge { message -> logger.warn("[Cosmetics] $message") }

    /** The passenger lists already sent: one goes again only when it changed, or after PASSENGER_REFRESH_NANOS. */
    private val passengerResends = PassengerResends(PASSENGER_REFRESH_NANOS)

    /** The entries of the worn cosmetics, resolved once instead of at each tick of each player; dropped on unload and when a cosmetic is taken off, bounded by the number of definitions. */
    private val resolutions = CosmeticResolutions(
        resolve = { cosmeticId ->
            CosmeticResolutions.resolveFrom(CosmeticsMenuCatalog.definition(cosmeticId), { it.categoryEntry() }, { category -> category.priority })
        },
        readSettings = { CosmeticsSettingsEntry.read() },
    )

    private companion object {
        // Technical pacing, not a gameplay value: lets the respawned player's new entity settle before its tasks restart.
        const val RESPAWN_RESTART_DELAY_TICKS = 2L

        // A server tick is 50 ms (protocol): the safety net of the viewer sync is set in ticks.
        const val NANOS_PER_TICK = 50_000_000L

        // Technical pacing: an unchanged passenger list is sent again this often, for a client that lost it (owner sent again to it).
        const val PASSENGER_REFRESH_NANOS = 2_000_000_000L

        // The name under which the cosmetics claim their passengers in the ledger shared with the nameplates.
        const val PASSENGER_SOURCE = "cosmetics"
    }

    init {
        // One task pair per player keeps all Bukkit/entity access on the owning region thread: players already
        // online (a reload) are seeded from their own entity scheduler, later ones by the join event.
        OnlinePlayerSeeding.seedAll(plugin, ::schedulePlayer)
        logger.info("[Cosmetics] CosmeticDisplayService initialized")
    }

    /** Starts the player's two tasks on its entity scheduler: the entity tracking and the periodic item refresh. */
    private fun schedulePlayer(player: Player) {
        if (playerTasks.contains(player.uniqueId)) return

        // The scheduler reports a retirement (the player left, or died and came back as a new entity) for these tasks only.
        val mine = AtomicReference<List<RepeatingHandle>>(emptyList())
        val handles = PlayerTasks.startAll(
            host = player.taskHost(plugin) {
                if (playerTasks.retire(player.uniqueId, mine.get())) {
                    trackers.remove(player.uniqueId)
                    flightHolds.remove(player.uniqueId)
                }
            },
            readSettings = { CosmeticsSettingsEntry.read() },
            onSettingsFailure = { logger.warn("[Cosmetics] Settings entry unreadable, using the defaults for ${player.name}: ${it.message}", it) },
            tracking = { runForOnlinePlayer(player, "updating") { updatePlayerCosmetics(player) } },
            // Item refreshes also run on events (ItemRefreshListener); this one only catches what no event reported.
            itemRefresh = { runForOnlinePlayer(player, "refreshing items of") { CosmeticItemModelService.refresh(player) } },
        )
        if (handles.isEmpty()) return
        mine.set(handles)
        if (!playerTasks.register(player.uniqueId, handles)) handles.forEach(RepeatingHandle::cancel)
    }

    /**
     * After a respawn the player's tasks may have been retired with the dead entity, and nothing else would start them
     * again. They are replaced a couple of ticks later, from the player's own entity scheduler, once the new entity is in place.
     */
    @EventHandler
    fun onPlayerRespawn(event: PlayerRespawnEvent) {
        val player = event.player
        EntityTasks.runAtEntityLater(player, RESPAWN_RESTART_DELAY_TICKS) {
            if (!player.isOnline) return@runAtEntityLater
            playerTasks.stop(player.uniqueId)
            schedulePlayer(player)
        }
    }

    private fun runForOnlinePlayer(player: Player, what: String, action: () -> Unit) {
        if (!player.isOnline) {
            stopPlayer(player)
            return
        }
        runCatching(action).onFailure { error ->
            logger.warn("[Cosmetics] Error $what ${player.name}: ${error.message}", error)
        }
    }

    private fun stopPlayer(player: Player) {
        playerTasks.stop(player.uniqueId)
        trackers.remove(player.uniqueId)
        flightHolds.remove(player.uniqueId)
    }

    private fun updatePlayerCosmetics(player: Player) {
        val activeMap = CosmeticsPersistenceService.getActiveCosmeticsAtTick(player)
        // The menu only writes the cache: equip and unequip are read here, and applied to the real items.
        // Armor/tool cosmetics are represented by the item_model component on the real item and must never
        // enter the FakeEntity lifecycle below.
        followMenuChanges(player, activeMap)
        // Use-time control: a cosmetic the player no longer owns (a revocation) is not drawn.
        val renderable = withoutHiddenAttached(player, activeMap, renderableActive(activeMap) { cosmeticId -> stillDrawn(player, cosmeticId) })
        val playerSessions = sessions.of(player.uniqueId)

        // Remove cosmetics that are no longer active or if player changed world
        val categoriesToRemove = playerSessions.keys.filter { category ->
            val active = playerSessions[category]
            active == null ||
                active.definition.isItemModelCosmetic ||
                renderable[category] != active.cosmeticId ||
                AttachVisibility.isStale(active.worldId, player.world.uid)
        }

        categoriesToRemove.forEach { category ->
            removeCosmetic(player, category)
        }

        // Add cosmetics that are new
        renderable.forEach { (category, cosmeticId) ->
            val definition = resolutions.of(cosmeticId)?.definition
            // A vanished definition passes too: spawnCosmetic reports it, only once.
            if (definition?.isEntityCosmetic != false && !playerSessions.containsKey(category)) {
                spawnCosmetic(player, category, cosmeticId)
            }
        }
        
        // Tick active cosmetics
        playerSessions.values.forEach { active ->
            tickCosmetic(player, active)
        }

        // Fake entities are spawned for their owner. Each viewer adds/removes them from
        // its own region thread, which preserves visibility without a global-region loop.
        syncViewer(player)
    }
    
    private fun followMenuChanges(player: Player, activeMap: Map<String, String>) {
        val change = trackers.computeIfAbsent(player.uniqueId) { ActiveTracker(activeMap) }.observe(activeMap)
        if (!change.isEmpty) CosmeticItemModelService.onActiveChanged(player, change)
    }

    /**
     * Whether the entity cosmetic [cosmeticId] may still be drawn for [player]. Item cosmetics and definitions
     * that cannot be read pass: the former are not entities, the latter are reported once by [spawnCosmetic].
     */
    private fun stillDrawn(player: Player, cosmeticId: String): Boolean {
        val definition = resolutions.of(cosmeticId)?.definition ?: return true
        if (!definition.isEntityCosmetic) return true
        val recheckNanos = resolutions.settings().ownershipRecheckTicks.coerceIn(AttachBounds.OWNERSHIP_RECHECK_TICKS) * NANOS_PER_TICK
        return CosmeticOwnership.ownsAtTick(player, definition, ownershipVerdicts, System.nanoTime(), recheckNanos)
    }

    /**
     * [renderable] without the attached categories that must not be drawn right now :the player
     * is dead, invisible or a spectator, the dependency of the category is not met, or the cap of attached entities
     * leaves no room for it. Historical (NONE) categories are never touched.
     */
    private fun withoutHiddenAttached(player: Player, activeMap: Map<String, String>, renderable: Map<String, String>): Map<String, String> {
        if (renderable.none { (_, cosmeticId) -> resolutions.of(cosmeticId)?.attach != null }) return renderable

        val settings = resolutions.settings()
        val drawn = AttachVisibility.drawn(PlayerAttachState.of(player, inFlight = heldForFlight(player, settings)))
        val cap = settings.maxAttachedEntitiesPerPlayer
        // What the dependencies read of the worn items is not an event: it is looked at at each tick, and a change of it works the plan out again.
        val worn = wornDependencyVerdicts(player, renderable)
        servedPlans.cached(player.uniqueId, activeMap, renderable, drawn, cap, worn)?.let { return it }

        val attached = renderable.mapNotNull { (key, cosmeticId) -> resolutions.of(cosmeticId)?.attach?.let { key to it } }
        val requests = if (!drawn) {
            emptyList()
        } else {
            attached
                .filter { (_, attach) -> AttachDependency.isMet(attach.category, player::wornItem, activeMap.keys) }
                .map { (key, attach) -> AttachRequest(key, attach.priority, attach.cost) }
        }
        val served = AttachBudget.serve(requests, cap)
        served.refused.forEach { key ->
            if (reportedOverBudget.add("${player.uniqueId}|$key")) {
                logger.warn("[Cosmetics] Category '$key' is not drawn for ${player.name}: the cap of attached entities per player is reached.")
            }
        }
        val hidden = attached.map { it.first }.toSet() - served.granted
        return renderable.filterKeys { it !in hidden }.also { servedPlans.store(player.uniqueId, activeMap, renderable, drawn, cap, worn, it) }
    }

    /** The verdicts of the dependencies on a worn item of the attached categories, folded in one number: only these read the inventory, the others follow the maps. */
    private fun wornDependencyVerdicts(player: Player, renderable: Map<String, String>): Long {
        var verdicts = 0L
        for ((_, cosmeticId) in renderable) {
            val category = resolutions.of(cosmeticId)?.attach?.category ?: continue
            if (category.dependency != AttachDependencyKind.WORN_ITEM) continue
            verdicts = verdicts * 3 + if (AttachDependency.isMet(category, player::wornItem, emptySet())) 1 else 2
        }
        return verdicts
    }

    /** Whether the attached cosmetics are cut for a flight of [player], which lasts [CosmeticsSettingsEntry.flightReturnDelayTicks] after the landing. */
    private fun heldForFlight(player: Player, settings: CosmeticsSettingsEntry): Boolean {
        val held = flightHolds.computeIfAbsent(player.uniqueId) { FlightHold() }
            .holds(PlayerAttachState.isFlying(player), player.ticksLived.toLong(), settings.flightReturnDelayTicks)
        return held && settings.hideAttachedInFlight
    }

    private fun spawnCosmetic(player: Player, category: String, cosmeticId: String) {
        val resolved = resolutions.of(cosmeticId)
        val definition = resolved?.definition
        if (definition == null) {
            // A definition that exists but is refused (broken or invalid category) was already reported by the catalogue.
            val missing = Query.findById(CosmeticDefinitionEntry::class, cosmeticId) == null
            if (missing && reportedBroken.add(cosmeticId)) logger.warn("[Cosmetics] Definition not found for $cosmeticId")
            return
        }
        if (!definition.isEntityCosmetic) return

        val modelRef = definition.model
        val entityEntry = modelRef.get()
        if (entityEntry == null) {
            if (reportedBroken.add(cosmeticId)) logger.warn("[Cosmetics] Entity model not found for $cosmeticId")
            return
        }
        
        val attachedCategory = resolved.attach?.category
        if (attachedCategory != null) {
            spawnAttached(player, category, definition, attachedCategory, entityEntry)
            return
        }

        // Create entity with player as owner/reference
        val pending = createConfiguredEntity(entityEntry, player)
        val entity = pending.entity
        // A legacy body-relative cosmetic rides its owner (mountOwnRiders below): a BetterModel one must also turn with his body.
        wornModels.readyLegacy(entity, definition.rotationMode)
        val loc = calculateLocation(player, definition)

        // Spawn for the owner first, then give it its properties (the order of the engine: BetterModel ignores them before the spawn)
        pending.spawn(loc.toProperty())

        // The owner is visible immediately; other viewers are attached by syncViewer
        // on their own region thread.
        
        logger.debug("[Cosmetics] Spawned cosmetic $cosmeticId for ${player.name} (EntityID: ${entity.entityId})")
        
        val active = ActiveCosmetic(cosmeticId, player, listOf(entity), definition, player.world.uid, player.entityId, rig = null)
        sessions.put(player.uniqueId, category, active)

        // For body-relative cosmetics, mount on player
        if (definition.rotationMode == RotationMode.RELATIVE_TO_BODY) {
            EntityTasks.runAtEntityLater(player, 2L) { mountOwnRiders(player) }
        }
    }

    /** Builds the rig of an attached category: its models. A failure is reported once per cosmetic. */
    private fun spawnAttached(
        player: Player,
        category: String,
        definition: CosmeticDefinitionEntry,
        categoryEntry: CosmeticCategoryEntry,
        modelEntry: EntityDefinitionEntry,
    ) {
        if (definition.cosmeticId in failedRigs) return
        val mode = categoryEntry.attachMode
        val settings = AttachSettings.of(categoryEntry)
        val factory = AttachEntityFactory(
            newModel = { createConfiguredEntity(modelEntry, player) },
            applyStyle = ::applyAttachStyle,
            rideOwner = { model -> AttachDisplayProperties.rideOwner(model, wornModels, settings.boneTurn) },
            holdIdle = { model -> wornModels.holdIdle(model) },
            walkBeside = { model -> wornModels.walkBesideOwner(model) },
            glide = AttachDisplayProperties::glide,
        )
        val global = CosmeticsSettingsEntry.read()
        val sendEvery = AttachPlan.sendEveryTicks(mode, global.orbitSendEveryTicks, global.floatSendEveryTicks, global.followSendEveryTicks)
        val style = AttachStyle.of(mode, settings, global.entityTrackingPeriodTicks, sendEvery)
        val filter = SendFilter.of(global.followMinMoveMilliblocks, global.followMinTurnDegrees, global.attachJumpDistance)
        val rig = runCatching {
            AttachRig.spawn(mode, settings, style, player.pose(), player.world.uid.toString(), player.ticksLived.toLong(), factory, sendEvery, filter)
        }.onFailure { error ->
            // Remembered until the reload: the next ticks do not build (and dispose) the same broken entities again.
            if (failedRigs.add(definition.cosmeticId)) {
                logger.warn("[Cosmetics] Cannot draw ${definition.cosmeticId} for ${player.name} in the $mode category '$category': ${error.message}", error)
            }
        }.getOrNull() ?: return

        logger.debug("[Cosmetics] Spawned ${definition.cosmeticId} for ${player.name} ($mode, ${rig.entities.size} entities)")
        val active = ActiveCosmetic(definition.cosmeticId, player, rig.entities, definition, player.world.uid, player.entityId, rig)
        active.publishOwnerPosition(player.pose())
        sessions.put(player.uniqueId, category, active)
        if (rig.ridesOwner) {
            EntityTasks.runAtEntityLater(player, 2L) { mountOwnRiders(player) }
        }
    }

    /**
     * Dresses an attached model with its scale, translation and teleport duration. These are EntityExtension display
     * properties: an entity that does not take them, or a server without the extension, only loses the styling.
     */
    private fun applyAttachStyle(entity: FakeEntity, style: AttachStyle) {
        runCatching {
            AttachDisplayProperties.of(style).forEach { property ->
                runCatching { entity.consumeProperties(property) }.onFailure { error -> reportStyleLoss(entity, error) }
            }
        }.onFailure { error -> reportStyleLoss(entity, error) }
    }

    private fun reportStyleLoss(entity: FakeEntity, error: Throwable) {
        if (reportedBroken.add("style|${entity.javaClass.name}")) {
            logger.warn("[Cosmetics] Display style not applied to ${entity.javaClass.name}, attached cosmetics keep their own look: ${error.message}")
        }
    }

    private fun Player.pose(): PlayerPose = location.let { PlayerPose(it.x, it.y, it.z, bodyYaw, it.yaw, height) }

    /**
     * Brings [viewer] up to date with the entities around it, but only when something changed. At each tick the gate is
     * asked, from a counter of the sessions and a clock, whether the entities the viewer is shown are worth fingerprinting
     * (nothing allocated, nothing walked): when the sessions changed, when asked for ([onPlayerTracksPlayer]), once per
     * `viewerSyncMinIntervalTicks` for a viewer who may have crossed the radius, and at the safety net. The pass itself
     * runs on a change of the fingerprint and every `viewerSyncSafetyNetTicks`; the minimum interval only holds back the changes the
     * registry of sessions did not announce (a viewer crossing the radius), not an equipped cosmetic, a return from flight or a request.
     */
    private fun syncViewer(viewer: Player) {
        // Everything below reads the viewer on its own thread, and the owners only through what they published.
        val settings = resolutions.settings()
        val minIntervalNanos = settings.viewerSyncMinIntervalTicks.coerceIn(AttachBounds.VIEWER_SYNC_MIN_INTERVAL_TICKS) * NANOS_PER_TICK
        val safetyNetNanos = settings.viewerSyncSafetyNetTicks.coerceIn(AttachBounds.VIEWER_SYNC_SAFETY_NET_TICKS) * NANOS_PER_TICK
        val version = sessions.version
        val now = System.nanoTime()
        if (!viewerSync.check(viewer.uniqueId, version, now, minIntervalNanos, safetyNetNanos, minIntervalNanos)) return

        val current = viewerEntities.computeIfAbsent(viewer.uniqueId) { ConcurrentHashMap() }
        val view = ViewerView(
            viewer.uniqueId, viewer.world.uid, Vec3(viewer.x, viewer.y, viewer.z), settings.attachedViewRadius, settings.attachedViewHysteresis,
            seen = { ownerId, active -> active.entities.any { current.containsKey(ViewerKey(ownerId, it.entityId)) } },
        )
        val reason = viewerSync.admit(viewer.uniqueId, view.fingerprint(sessions, wornModels::trackerGeneration), version, now, safetyNetNanos, minIntervalNanos) ?: return
        // A pass that fails is asked for again: it must not count as done.
        try {
            syncViewerPass(viewer, view, current, reason)
        } catch (failure: Throwable) {
            viewerSync.markDirty(viewer.uniqueId, urgent = false)
            throw failure
        }
    }

    private fun syncViewerPass(viewer: Player, view: ViewerView, current: MutableMap<ViewerKey, ViewedEntity>, reason: SyncReason) {
        // A client that lost a passenger list with no event to tell us (an owner sent to it again) gets every list again at the net.
        if (reason == SyncReason.SAFETY_NET) passengerResends.forget(viewer.uniqueId)

        val desired = mutableMapOf<ViewerKey, ViewedEntity>()
        sessions.forEach { ownerId, active ->
            if (view.shows(ownerId, active)) active.entities.forEach { entity -> desired[ViewerKey(ownerId, entity.entityId)] = ViewedEntity(active, entity) }
        }

        val plan = ViewerSyncPlan.of(current, desired, wornModels::riderIds)
        plan.removed.forEach { (key, viewed) ->
            current.remove(key)
            removeViewer(viewed.entity, viewer.uniqueId)
        }
        plan.added.forEach { (key, viewed) ->
            current[key] = viewed
            addViewer(viewed.entity, viewer.uniqueId)
        }
        plan.mounts.forEach { (vehicleEntityId, passengerIds) -> mountPassengers(viewer, vehicleEntityId, passengerIds) }
    }

    /**
     * A client that starts to track an owner is sent him again, and with him loses the passengers that were mounted on
     * him: its next sync sends them again at once, instead of waiting for the safety net.
     */
    @EventHandler(ignoreCancelled = true)
    fun onPlayerTracksPlayer(event: PlayerTrackEntityEvent) {
        val owner = event.entity as? Player ?: return
        if (!sessions.hasRider(owner.uniqueId)) return
        passengerResends.forget(event.player.uniqueId)
        viewerSync.markDirty(event.player.uniqueId)
    }

    /** Makes the entities of the owner's riding categories ride the owner for the owner's own client. */
    private fun mountOwnRiders(player: Player) {
        val riders = sessions.of(player.uniqueId).values.filter { it.ridesOwner }.flatMap { it.entities }.flatMap { wornModels.riderIds(it).asList() }
        mountPassengers(player, player.entityId, riders.toIntArray())
    }

    /**
     * Sets what the cosmetics make ride [vehicleEntityId] for [viewer]. The client keeps one list per vehicle, so what is
     * sent is the union of the cosmetics and of the other systems that mount on the same entity (the nameplates).
     */
    private fun mountPassengers(viewer: Player, vehicleEntityId: Int, cosmeticIds: IntArray) {
        // Queued on the viewer's entity scheduler like the nameplate's own mount, and carrying the union of the moment it runs.
        PassengerLedger.shared.claimThenSend(
            viewer.uniqueId, vehicleEntityId, PASSENGER_SOURCE, cosmeticIds,
            enqueue = { task -> EntityTasks.runAtEntity(viewer) { task.run() } },
            send = { everyone ->
                if (viewer.isOnline && passengerResends.shouldSend(viewer.uniqueId, vehicleEntityId, everyone, System.nanoTime())) {
                    sendPassengerPacket(viewer, vehicleEntityId, everyone)
                }
            },
        )
    }
    
    // Add new listener to handle players joining/changing world to see existing cosmetics
    @EventHandler
    fun onPlayerJoinWorld(event: PlayerChangedWorldEvent) {
         schedulePlayer(event.player)
         updatePlayerCosmetics(event.player)
    }
    
    @EventHandler
    fun onPlayerJoin(event: org.bukkit.event.player.PlayerJoinEvent) {
        schedulePlayer(event.player)
    }

    private fun removeCosmetic(player: Player, category: String) {
        val active = sessions.remove(player.uniqueId, category) ?: return

        // The owner's client is told on its next packets (the other viewers at their next sync); the riders that stay, and the nameplate, stay mounted.
        if (active.ridesOwner) mountOwnRiders(player)

        active.dispose()
        resolutions.forget(active.cosmeticId)
        logger.debug("[Cosmetics] Removed cosmetic ${active.cosmeticId} from ${player.name}")
    }

    /** Table of § B.4, death: the attached categories leave at once; the tracking task brings them back once the player lives again. */
    @EventHandler
    fun onPlayerDeath(event: PlayerDeathEvent) {
        val player = event.player
        sessions.of(player.uniqueId).filterValues { it.rig != null }.keys.toList().forEach { removeCosmetic(player, it) }
    }

    private fun tickCosmetic(player: Player, active: ActiveCosmetic) {
        if (!player.isOnline) return

        val rig = active.rig
        if (rig != null) {
            val pose = player.pose()
            active.publishOwnerPosition(pose)
            rig.tick(pose, player.ticksLived.toLong())
        } else {
            val mode = active.definition.rotationMode

            when (mode) {
                RotationMode.RELATIVE_TO_BODY -> {
                    // Mount packets are synchronized per viewer by syncViewer.
                }
                RotationMode.RELATIVE_TO_HEAD, RotationMode.FIXED -> {
                    // Manually teleport entity to follow player
                    val targetLoc = calculateLocation(player, active.definition)
                    active.entities.forEach { it.consumeProperties(listOf(targetLoc.toProperty())) }
                }
            }

            // Tick the entity (for animations, etc.)
            active.entities.forEach(FakeEntity::tick)
        }

        // Particles
        if (active.definition.particles.isNotEmpty()) {
            active.definition.particles.forEach { pConfig ->
                val interval = pConfig.interval.coerceAtLeast(1)
                if (Math.random() < (1.0 / interval)) {
                    val pLoc = particleLocation(player, active, pConfig.offset.x, pConfig.offset.y, pConfig.offset.z)
                    val burst = ParticleEmission.of(
                        pConfig.count,
                        Vec3(pConfig.direction.x, pConfig.direction.y, pConfig.direction.z),
                        active.rig?.particlePoint?.yaw,
                    )
                    try {
                        repeat(burst.emissions) {
                            // The player's own region: the particle point is next to him, read on his entity scheduler.
                            player.world.spawnParticle(
                                pConfig.type,
                                pLoc,
                                burst.packetCount,
                                burst.spread.x,
                                burst.spread.y,
                                burst.spread.z,
                                pConfig.speed,
                            )
                        }
                    } catch (e: IllegalArgumentException) {
                        // A particle that needs data (dust, block) and was given none: reported once, the cosmetic keeps drawing.
                        if (reportedBroken.add("particle|${pConfig.type}")) {
                            logger.warn("[Cosmetics] Particle ${pConfig.type} of ${active.cosmeticId} cannot be spawned without data: ${e.message}")
                        }
                    }
                }
            }
        }
    }

    /**
     * Where a particle of [active] starts. An attached category gives its offset in the frame of its model (X left, Y up,
     * Z forward), turned with it, so a chimney set behind the model stays behind it whichever way the player faces;
     * the legacy categories keep their offset in world axes.
     */
    private fun particleLocation(player: Player, active: ActiveCosmetic, offsetX: Double, offsetY: Double, offsetZ: Double): Location {
        val point = active.rig?.particlePoint ?: return calculateLocation(player, active.definition).add(offsetX, offsetY, offsetZ)
        val shift = AttachPose.rotated(point.yaw, Vec3(offsetX, offsetY, offsetZ))
        return Location(player.world, point.x + shift.x, point.y + shift.y, point.z + shift.z)
    }

    private fun sendPassengerPacket(viewer: Player, vehicleEntityId: Int, passengerIds: IntArray) {
        val packet = WrapperPlayServerSetPassengers(vehicleEntityId, passengerIds)
        PacketEvents.getAPI().playerManager.sendPacket(viewer, packet)
    }

    private fun calculateLocation(player: Player, definition: CosmeticDefinitionEntry): Location {
        val offset = definition.offset
        val rotationOffset = definition.rotationOffset
        val mode = definition.rotationMode
        
        val playerLoc = player.location.clone()
        
        var baseYaw = 0f
        var basePitch = 0f

        when (mode) {
            RotationMode.RELATIVE_TO_BODY -> {
                baseYaw = player.bodyYaw
                basePitch = 0f
            }
            RotationMode.RELATIVE_TO_HEAD -> {
                baseYaw = playerLoc.yaw
                basePitch = playerLoc.pitch
            }
            RotationMode.FIXED -> {
                baseYaw = 0f
                basePitch = 0f
            }
        }
        
        val offsetVec = org.bukkit.util.Vector(offset.x, offset.y, offset.z)
        val rotatedOffset = rotateVector(offsetVec, baseYaw)
        
        return playerLoc.add(rotatedOffset).apply {
            this.yaw = baseYaw + rotationOffset.y.toFloat()
            this.pitch = basePitch + rotationOffset.x.toFloat()
        }
    }
    
    private fun rotateVector(v: org.bukkit.util.Vector, yawDegrees: Float): org.bukkit.util.Vector {
        val rad = Math.toRadians(-yawDegrees.toDouble())
        val currentX = v.x
        val currentZ = v.z
        val newX = currentX * Math.cos(rad) - currentZ * Math.sin(rad)
        val newZ = currentX * Math.sin(rad) + currentZ * Math.cos(rad)
        return org.bukkit.util.Vector(newX, v.y, newZ)
    }

    /** The entity of [entry] for [player], not spawned, with the properties of its data: [UnspawnedEntity.spawn] gives them after the spawn. */
    private fun createConfiguredEntity(entry: EntityDefinitionEntry, player: Player): UnspawnedEntity {
        // Before the spawn, so no box is ever sent: one that stands on the wearer catches his own clicks (the menu item needed many).
        val entity = entry.create(player).also { wornModels.dropHitboxes(it) }
        val appliedTypes = mutableSetOf<KClass<out EntityProperty>>()
        val properties = mutableListOf<EntityProperty>()

        // Sort by priority (higher priority first) to respect data ordering
        val prioritizedData = entry.data.mapNotNull { dataRef ->
            val entryData = dataRef.get()
            if (entryData == null) {
                logger.warn("[Cosmetics] Unable to apply entity data '${dataRef.id}' for entity '${entry.id}': entry not found.")
                null
            } else {
                dataRef.id to entryData
            }
        }.sortedByDescending { (_, entryData) -> entryData.priority }

        for ((dataId, entryData) in prioritizedData) {
            if (!entryData.canApply(player)) continue
            
            val type = entryData.type()
            if (type in appliedTypes) continue

            val property = runCatching { entryData.build(player) }
                .onFailure { ex ->
                    logger.warn("[Cosmetics] Failed to build entity data '$dataId' for entity '${entry.id}': ${ex.message}")
                }
                .getOrNull() ?: continue
                
            appliedTypes += type
            properties += property
        }

        return UnspawnedEntity(entity, properties)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        stopPlayer(event.player)
        viewerEntities.remove(event.player.uniqueId)?.values?.forEach {
            removeViewer(it.entity, event.player.uniqueId)
        }
        viewerSync.forget(event.player.uniqueId)
        ownershipVerdicts.forget(event.player.uniqueId)
        servedPlans.forget(event.player.uniqueId)
        CosmeticsPersistenceService.forgetTickKey(event.player.uniqueId)
        passengerResends.forget(event.player.uniqueId)
        PassengerLedger.shared.forget(event.player.uniqueId)
        sessions.removeAll(event.player.uniqueId).forEach(ActiveCosmetic::dispose)
        reportedOverBudget.removeIf { it.startsWith("${event.player.uniqueId}|") }
    }
    
    @EventHandler
    fun onUnload(event: TypewriterUnloadEvent) {
        playerTasks.stopAll()
        trackers.clear()
        flightHolds.clear()
        viewerEntities.forEach { (viewerId, viewers) ->
            viewers.values.forEach { viewed ->
                removeViewer(viewed.entity, viewerId)
                if (viewed.active.ridesOwner) PassengerLedger.shared.release(viewerId, viewed.active.vehicleEntityId, PASSENGER_SOURCE)
            }
        }
        viewerEntities.clear()
        viewerSync.clear()
        ownershipVerdicts.clear()
        servedPlans.clear()
        passengerResends.clear()
        sessions.removeEverything().forEach(ActiveCosmetic::dispose)
        reportedOverBudget.clear()
        failedRigs.clear()
        resolutions.clear()
        HandlerList.unregisterAll(this)
        btcrenaud.cosmetics.modelengine.ModelEngineApi.releaseHooks()
        logger.info("[Cosmetics] CosmeticDisplayService shutdown")
    }

    /**
     * EntityLib is an implementation detail of EntityExtension and is not exposed by
     * the official FakeEntity API. Resolve the wrapper only when the implementation
     * provides the compatible viewer method; otherwise the owner-only visibility is
     * retained and the missing capability is observable in a one-time warning.
     */
    private fun addViewer(entity: FakeEntity, viewerId: UUID) = invokeViewerMethod(entity, "addViewer", viewerId)

    private fun removeViewer(entity: FakeEntity, viewerId: UUID) = invokeViewerMethod(entity, "removeViewer", viewerId)

    private fun invokeViewerMethod(entity: FakeEntity, methodName: String, viewerId: UUID) {
        val reason = runCatching { if (ViewerBridge.invoke(entity, methodName, viewerId)) null else "no such method" }
            .getOrElse { error -> error.cause?.message ?: error.message ?: error.javaClass.simpleName }
        if (reason != null && unavailableViewerMethods.add("$methodName:${entity.javaClass.name}")) {
            logger.warn("[Cosmetics] Viewer method {} unavailable for {}; owner-only fallback active: {}", methodName, entity.javaClass.name, reason)
        }
    }
}

package btcrenaud.cosmetics

import btcrenaud.cosmetics.commands.CosmeticsPermissions
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import btcrenaud.cosmetics.menu.CosmeticsSortStateCleaner
import btcrenaud.cosmetics.menu.OmniGuiMenuHooks
import btcrenaud.cosmetics.service.CosmeticDisplayService
import btcrenaud.cosmetics.service.ItemRefreshListener
import com.typewritermc.core.extension.Initializable
import com.typewritermc.core.extension.annotations.Singleton
import com.typewritermc.engine.paper.plugin
import org.bukkit.Bukkit
import org.bukkit.event.HandlerList
import org.slf4j.LoggerFactory
import java.util.concurrent.TimeUnit

/**
 * Singleton entry point for the Cosmetics Extension.
 */
@Singleton
object CosmeticsExtension : Initializable {
    private val logger = LoggerFactory.getLogger(CosmeticsExtension::class.java)

    // Technical pacing, not a gameplay value: the stored data is read once the entry registry is ready.
    private const val LOAD_DELAY_MILLIS = 1_000L

    private val sortStateCleaner = CosmeticsSortStateCleaner()
    private var displayService: CosmeticDisplayService? = null
    private var itemRefreshListener: ItemRefreshListener? = null

    override suspend fun initialize() {
        logger.info("[Cosmetics] Initializing Extension...")

        // A reload is shutdown() then initialize(): shutdown cancelled the persistence scope.
        CosmeticsPersistenceService.start()

        val pluginManager = Bukkit.getPluginManager()
        CosmeticsPermissions.register(pluginManager, CosmeticsSettingsEntry.read())
        OmniGuiMenuHooks.register()
        pluginManager.registerEvents(sortStateCleaner, plugin)
        displayService = CosmeticDisplayService().also { pluginManager.registerEvents(it, plugin) }
        itemRefreshListener = ItemRefreshListener().also { pluginManager.registerEvents(it, plugin) }

        // The AssetManager I/O runs on the persistence IO scope; this delayed callback never blocks a region thread.
        Bukkit.getAsyncScheduler().runDelayed(plugin, {
            logger.info("[Cosmetics] Loading persisted data...")
            CosmeticsPersistenceService.loadDataAsync()
        }, LOAD_DELAY_MILLIS, TimeUnit.MILLISECONDS)

        logger.info("[Cosmetics] Extension initialized successfully!")
    }

    override suspend fun shutdown() {
        logger.info("[Cosmetics] Shutting down Extension...")

        HandlerList.unregisterAll(sortStateCleaner)
        CosmeticsPermissions.unregister(Bukkit.getPluginManager())
        OmniGuiMenuHooks.unregister()

        // Flush pending data without blocking a region thread. Initializable shutdown runs in
        // Typewriter's coroutine context, so the suspend boundary is preserved end-to-end.
        CosmeticsPersistenceService.shutdown()

        displayService?.let(HandlerList::unregisterAll)
        displayService = null
        itemRefreshListener?.let(HandlerList::unregisterAll)
        itemRefreshListener = null

        logger.info("[Cosmetics] Extension shut down.")
    }
}

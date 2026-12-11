package btcrenaud.cosmetics.modelengine

import org.bukkit.Bukkit

/**
 * Whether ModelEngine runs, asked without loading any ModelEngine type: Cosmetics does not compile against it, and only
 * [ModelEngineApi] touches its classes, by reflection, once this probe has found them.
 */
internal object ModelEngineProbe {
    const val API_CLASS = "com.ticxo.modelengine.api.ModelEngineAPI"

    // The name ModelEngine 4 registers its plugin under.
    private const val PLUGIN_NAME = "ModelEngine"

    /**
     * The API class of the enabled ModelEngine plugin, or null when it does not run. Its class loader is asked rather
     * than ours: the extension loader may not see the classes of a plugin it does not depend on.
     */
    fun find(): Class<*>? {
        val loader = runCatching {
            Bukkit.getPluginManager().getPlugin(PLUGIN_NAME)?.takeIf { it.isEnabled }?.javaClass?.classLoader
        }.getOrNull() ?: return null
        return apiClass(loader)
    }

    /** [className] as [loader] sees it, not initialized; null when it is not there. */
    fun apiClass(loader: ClassLoader, className: String = API_CLASS): Class<*>? =
        runCatching { Class.forName(className, false, loader) }.getOrNull()
}

/** Why a ModelEngine cosmetic is drawn by its fallback item instead of its model. */
internal enum class FallbackReason(val explanation: String) {
    NO_BLUEPRINT_ID("its blueprint id is blank"),
    ENGINE_ABSENT("ModelEngine is not running"),
    UNKNOWN_BLUEPRINT("ModelEngine has no blueprint of that id (not imported, or a typo)"),
}

/** What draws a ModelEngine cosmetic: its model, through the bound [engine], or its fallback item. */
internal sealed interface ModelEngineRender<out T> {
    data class Model<T>(val engine: T) : ModelEngineRender<T>
    data class Fallback(val reason: FallbackReason) : ModelEngineRender<Nothing>
}

/**
 * Chooses what draws a cosmetic of [blueprintId]: the model when [engine] (null = ModelEngine absent) knows the
 * blueprint, else the fallback item. [blueprintExists] is asked only when there is an engine to ask.
 */
internal fun <T : Any> chooseRender(engine: T?, blueprintId: String, blueprintExists: (T, String) -> Boolean): ModelEngineRender<T> = when {
    blueprintId.isBlank() -> ModelEngineRender.Fallback(FallbackReason.NO_BLUEPRINT_ID)
    engine == null -> ModelEngineRender.Fallback(FallbackReason.ENGINE_ABSENT)
    !blueprintExists(engine, blueprintId) -> ModelEngineRender.Fallback(FallbackReason.UNKNOWN_BLUEPRINT)
    else -> ModelEngineRender.Model(engine)
}

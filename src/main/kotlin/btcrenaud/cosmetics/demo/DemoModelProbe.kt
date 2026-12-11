package btcrenaud.cosmetics.demo

import btcrenaud.cosmetics.modelengine.ModelEngineApi
import btcrenaud.cosmetics.modelengine.ModelEngineProbe
import org.bukkit.Bukkit

/** Asks a model engine whether it loaded the model [modelId] (a file of `demo-models/`). */
internal fun interface DemoModelProbe {
    fun isLoaded(modelId: String): Boolean
}

/**
 * The probes of the engines, bound by reflection: Cosmetics does not compile against BetterModel nor ModelEngine. A
 * probe is null when its engine cannot be asked (not running, API of another shape): the caller then reports nothing
 * rather than guess that models are missing.
 */
internal object DemoModelProbes {
    private const val BETTER_MODEL_PLUGIN = "BetterModel"

    // BetterModel.modelOrNull(String): the static registry lookup BetterModelExtension itself calls (BetterModel 3.x API).
    private const val BETTER_MODEL_API = "kr.toxicity.model.api.BetterModel"
    private const val BETTER_MODEL_LOOKUP = "modelOrNull"

    fun of(engine: DemoEngine): DemoModelProbe? = when (engine) {
        DemoEngine.BETTER_MODEL -> betterModel()
        DemoEngine.MODEL_ENGINE -> ModelEngineProbe.find()?.let(ModelEngineApi::bound)?.let { api -> DemoModelProbe(api::hasBlueprint) }
    }

    // The loader of the BetterModel plugin, as ModelEngineProbe does: the extension loader may not see its classes.
    private fun betterModel(): DemoModelProbe? = runCatching {
        val loader = Bukkit.getPluginManager().getPlugin(BETTER_MODEL_PLUGIN)?.takeIf { it.isEnabled }?.javaClass?.classLoader
            ?: return null
        val lookup = Class.forName(BETTER_MODEL_API, false, loader).getMethod(BETTER_MODEL_LOOKUP, String::class.java)
        DemoModelProbe { modelId -> lookup.invoke(null, modelId) != null }
    }.getOrNull()
}

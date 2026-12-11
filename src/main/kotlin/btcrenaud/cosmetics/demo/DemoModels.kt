package btcrenaud.cosmetics.demo

/** The model engine a demo install writes its 3D cosmetics for, and where that engine reads model files from. */
internal enum class DemoEngine(val label: String, val modelFolder: String) {
    BETTER_MODEL("BetterModel", "plugins/BetterModel/models/"),
    MODEL_ENGINE("ModelEngine", "plugins/ModelEngine/blueprints/");

    companion object {
        /**
         * The engine the demo is written for: BetterModel when its Typewriter extension is loaded, else ModelEngine when it
         * runs, else none. One set of definitions only, even when both engines are installed.
         */
        fun pick(betterModelDeclared: Boolean, modelEngineRunning: Boolean): DemoEngine? = when {
            betterModelDeclared -> BETTER_MODEL
            modelEngineRunning -> MODEL_ENGINE
            else -> null
        }
    }
}

/**
 * One model of the demo pack. [id] is the model file name (BetterModel model id, ModelEngine blueprint id), [categoryKey]
 * the suffix of the demo category of its attach mode (`cosmetics_demo_cat_<key>`) and [icon] the material of its menu icon.
 * [displayName] is written into the demo page, which an admin then edits in the web editor like any other entry.
 */
internal data class DemoModel(val id: String, val displayName: String, val categoryKey: String, val icon: String)

/** The eight models shipped in `demo-models/`, two per attach mode. */
internal object DemoModels {
    val ALL: List<DemoModel> = listOf(
        DemoModel("cosdemo_backpack", "Adventurer's Backpack", "back", "BUNDLE"),
        DemoModel("cosdemo_fairy_wings", "Fairy Wings", "back", "FEATHER"),
        DemoModel("cosdemo_crystals", "Crystals", "orbit", "AMETHYST_SHARD"),
        DemoModel("cosdemo_leaves", "Whirling Leaves", "orbit", "OAK_LEAVES"),
        DemoModel("cosdemo_rain_cloud", "Rain Cloud", "float", "WATER_BUCKET"),
        DemoModel("cosdemo_grimoire", "Grimoire", "float", "ENCHANTED_BOOK"),
        DemoModel("cosdemo_fox", "Fox", "follow", "SWEET_BERRIES"),
        DemoModel("cosdemo_slime", "Slime", "follow", "SLIME_BALL"),
    )
}

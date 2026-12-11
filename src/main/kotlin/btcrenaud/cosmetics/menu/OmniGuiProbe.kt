package btcrenaud.cosmetics.menu

/**
 * Whether OmniGUI is loaded, asked without loading any OmniGUI type: OmniGUI is a compileOnly dependency, and a class
 * that references it fails with NoClassDefFoundError wherever it is first touched (often in a scheduled lambda, out of
 * reach of a try around the call). Everything that touches OmniGUI asks this first.
 */
internal object OmniGuiProbe {
    /** A class OmniGUI has shipped since the menus became sessions; its presence stands for the whole extension. */
    const val MARKER = "btcrenaud.gui.services.MenuSessionService"

    fun isPresent(marker: String = MARKER): Boolean =
        runCatching { Class.forName(marker, false, OmniGuiProbe::class.java.classLoader) }.isSuccess
}

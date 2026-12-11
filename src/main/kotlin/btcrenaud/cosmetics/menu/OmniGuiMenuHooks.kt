package btcrenaud.cosmetics.menu

import btcrenaud.gui.editor.api.ButtonTypeRegistry
import org.slf4j.LoggerFactory

/**
 * Tells the OmniGUI web editor about the Cosmetics buttons when OmniGUI runs. This object names no OmniGUI type in its
 * own signatures: the registry is touched only behind [OmniGuiProbe], so a server without OmniGUI never loads it.
 */
internal object OmniGuiMenuHooks {
    private val logger = LoggerFactory.getLogger("Cosmetics")
    @Volatile private var registered = false

    fun register() {
        if (!OmniGuiProbe.isPresent()) {
            logger.info("[Cosmetics] OmniGUI is not installed: the cosmetics menu is unavailable, commands and attached cosmetics still work.")
            return
        }
        ButtonTypeRegistry.register(CosmeticsEditorButtonTypes.contribution())
        registered = true
    }

    fun unregister() {
        if (!registered) return
        ButtonTypeRegistry.unregister(CosmeticsEditorButtonTypes.EXTENSION_ID)
        registered = false
    }
}
package btcrenaud.cosmetics.service

import org.bukkit.inventory.ItemStack
import java.lang.reflect.Method

/**
 * Reads the CraftEngine id of an item the player is actually holding.
 *
 * **Why by reflection.** CraftEngine is a soft dependency: this extension must keep loading on a
 * server that does not run it. The same approach is already used elsewhere in the repository
 * (`AdvancedMenusExtension.ResourceService`), so this is the established pattern here, not a new one.
 *
 * **Why an id rather than an engine `Item`.** A CraftEngine item is identified by its id and by
 * nothing else that survives on the stack — its material is a carrier, its components are display.
 * Matching one through an engine `Item`, which describes an item to *build*, compares the wrong
 * thing and fails **silently**: the cosmetic stops applying and nothing says so.
 *
 * The method is resolved by name and arity rather than by an exact signature, because the id may be
 * returned as a `Key` or as a `String` depending on the CraftEngine version; [idOf] normalises both
 * through `toString()`. Resolving on the exact parameter type would break on a version bump for no
 * gain.
 */
object CraftEngineItemBridge {

    /** Null when CraftEngine is absent, or when the method could not be resolved. */
    private val getCustomItemId: Method? by lazy {
        runCatching {
            Class.forName("net.momirealms.craftengine.bukkit.api.CraftEngineItems")
                .methods
                .firstOrNull { it.name == "getCustomItemId" && it.parameterCount == 1 }
        }.getOrNull()
    }

    /** Whether CraftEngine is reachable at all. Lets a caller skip the id list entirely. */
    val isAvailable: Boolean get() = getCustomItemId != null

    /**
     * The CraftEngine id of [item], e.g. `armors:enderite_helmet`, or null when it is not a
     * CraftEngine item — which is the common case and not an error.
     */
    fun idOf(item: ItemStack): String? {
        val method = getCustomItemId ?: return null
        return runCatching { method.invoke(null, item)?.toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /** Whether [item] is the CraftEngine item named by [id]. Comparison is case-insensitive. */
    fun matches(item: ItemStack, id: String): Boolean {
        if (id.isBlank()) return false
        val actual = idOf(item) ?: return false
        return actual.equals(id, ignoreCase = true)
    }
}

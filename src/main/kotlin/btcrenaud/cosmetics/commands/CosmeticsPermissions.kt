package btcrenaud.cosmetics.commands

import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import org.bukkit.permissions.Permission
import org.bukkit.permissions.PermissionDefault
import org.bukkit.plugin.PluginManager

/** A permission node and who holds it when no permission plugin says otherwise. */
internal data class PermissionDeclaration(val node: String, val default: PermissionDefault)

/**
 * Declares the command nodes to the server. A node Bukkit does not know is granted to operators only, which would
 * close `/tw cosmetics` to every player: the player node is declared as everyone's, the admin node as the operators'.
 */
internal object CosmeticsPermissions {
    private val registered = mutableListOf<Permission>()

    fun declarations(settings: CosmeticsSettingsEntry): List<PermissionDeclaration> = listOf(
        PermissionDeclaration(settings.usePermissionNode, PermissionDefault.TRUE),
        PermissionDeclaration(settings.adminPermissionNode, PermissionDefault.OP),
    )

    /** Declares the nodes of [settings]; a node another plugin already declared is left as that plugin set it. */
    @Synchronized
    fun register(pluginManager: PluginManager, settings: CosmeticsSettingsEntry) {
        declarations(settings)
            .filter { pluginManager.getPermission(it.node) == null }
            .forEach { declaration ->
                val permission = Permission(declaration.node, declaration.default)
                pluginManager.addPermission(permission)
                registered += permission
            }
    }

    /** Takes back the nodes [register] declared, so a reload with other node names leaves no stale one. */
    @Synchronized
    fun unregister(pluginManager: PluginManager) {
        registered.forEach(pluginManager::removePermission)
        registered.clear()
    }
}

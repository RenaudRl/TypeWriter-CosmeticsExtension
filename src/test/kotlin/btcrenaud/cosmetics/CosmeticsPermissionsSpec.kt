package btcrenaud.cosmetics

import btcrenaud.cosmetics.commands.CosmeticsPermissions
import btcrenaud.cosmetics.commands.PermissionDeclaration
import btcrenaud.cosmetics.entries.CosmeticsSettingsEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import org.bukkit.permissions.PermissionDefault

/**
 * A node Bukkit does not know defaults to operators only: declared, the player node is everyone's and the admin node
 * stays the operators'. Both node names come from the settings entry.
 */
class CosmeticsPermissionsSpec : FunSpec({
    test("by default every player may use the cosmetics and only operators administer them") {
        CosmeticsPermissions.declarations(CosmeticsSettingsEntry()) shouldContainExactly listOf(
            PermissionDeclaration("cosmetics.use", PermissionDefault.TRUE),
            PermissionDeclaration("cosmetics.admin", PermissionDefault.OP),
        )
    }

    test("the declared nodes are the ones the settings name") {
        val settings = CosmeticsSettingsEntry(usePermission = "server.wardrobe", adminPermission = "server.wardrobe.admin")

        CosmeticsPermissions.declarations(settings) shouldContainExactly listOf(
            PermissionDeclaration("server.wardrobe", PermissionDefault.TRUE),
            PermissionDeclaration("server.wardrobe.admin", PermissionDefault.OP),
        )
    }

    test("a blank node falls back to the default one, so an emptied field never opens the admin commands") {
        CosmeticsPermissions.declarations(CosmeticsSettingsEntry(usePermission = " ", adminPermission = "")) shouldContainExactly listOf(
            PermissionDeclaration("cosmetics.use", PermissionDefault.TRUE),
            PermissionDeclaration("cosmetics.admin", PermissionDefault.OP),
        )
    }
})

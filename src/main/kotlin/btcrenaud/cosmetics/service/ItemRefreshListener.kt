package btcrenaud.cosmetics.service

import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent
import org.bukkit.event.EventHandler
import org.bukkit.event.Event
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerItemHeldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerRespawnEvent

/**
 * Refreshes the item cosmetics of a player after the events that can change what the player carries or may
 * see. Which events count, and for whom, is [RefreshTriggers]; the refresh itself runs on the player's own
 * entity scheduler, one tick later, which also lets an equipment change settle before it is read.
 */
class ItemRefreshListener : Listener {

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) = refresh(event)

    @EventHandler
    fun onRespawn(event: PlayerRespawnEvent) = refresh(event)

    @EventHandler
    fun onWorldChange(event: PlayerChangedWorldEvent) = refresh(event)

    @EventHandler
    fun onArmorChange(event: PlayerArmorChangeEvent) = refresh(event)

    @EventHandler
    fun onHeldItemChange(event: PlayerItemHeldEvent) = refresh(event)

    @EventHandler
    fun onInventoryClose(event: InventoryCloseEvent) = refresh(event)

    private fun refresh(event: Event) {
        RefreshTriggers.playerToRefresh(event)?.let(CosmeticItemModelService::requestRefresh)
    }
}

package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticUnlockOutcome
import btcrenaud.cosmetics.service.ActiveChange
import btcrenaud.cosmetics.service.ActiveTracker
import btcrenaud.cosmetics.service.RefreshTriggers
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent
import io.papermc.paper.event.player.PlayerTradeEvent
import org.bukkit.entity.HumanEntity
import org.bukkit.entity.Player
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerItemHeldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerRespawnEvent

class RefreshTriggersSpec : FunSpec({
    val thePlayer = mockk<Player>()

    // 4.4 — one test per trigger.
    test("4.4 joining refreshes the joining player's items") {
        RefreshTriggers.playerToRefresh(mockk<PlayerJoinEvent> { every { this@mockk.player } returns thePlayer }) shouldBe thePlayer
    }

    test("4.4 respawning refreshes the respawned player's items") {
        RefreshTriggers.playerToRefresh(mockk<PlayerRespawnEvent> { every { this@mockk.player } returns thePlayer }) shouldBe thePlayer
    }

    test("4.4 changing world refreshes the player's items") {
        RefreshTriggers.playerToRefresh(mockk<PlayerChangedWorldEvent> { every { this@mockk.player } returns thePlayer }) shouldBe thePlayer
    }

    // 4.5
    test("4.5 an armor change refreshes the wearer's items") {
        RefreshTriggers.playerToRefresh(mockk<PlayerArmorChangeEvent> { every { this@mockk.player } returns thePlayer }) shouldBe thePlayer
    }

    test("4.5 a change of held item refreshes the player's items") {
        RefreshTriggers.playerToRefresh(mockk<PlayerItemHeldEvent> { every { this@mockk.player } returns thePlayer }) shouldBe thePlayer
    }

    // 4.6
    test("4.6 closing an inventory refreshes the player who closed it") {
        RefreshTriggers.playerToRefresh(mockk<InventoryCloseEvent> { every { this@mockk.player } returns thePlayer }) shouldBe thePlayer
    }

    test("4.6 a non-player closing an inventory refreshes nobody") {
        val human = mockk<HumanEntity>()
        RefreshTriggers.playerToRefresh(mockk<InventoryCloseEvent> { every { this@mockk.player } returns human }) shouldBe null
    }

    // 4.7 — equip and unequip happen in the menu, which only writes the cache: the tracker reads the change.
    test("4.7 an equip through the menu is noticed once two readings agree") {
        val tracker = ActiveTracker(initial = emptyMap())
        val active = mapOf("sword" to "cos_sword_a")

        tracker.observe(active) shouldBe ActiveChange.NONE
        tracker.observe(active) shouldBe ActiveChange(equipped = setOf("cos_sword_a"), removed = emptySet())
        tracker.observe(active) shouldBe ActiveChange.NONE
    }

    test("4.7 an unequip through the menu is noticed once two readings agree") {
        val tracker = ActiveTracker(initial = mapOf("sword" to "cos_sword_a"))

        tracker.observe(emptyMap()) shouldBe ActiveChange.NONE
        tracker.observe(emptyMap()) shouldBe ActiveChange(equipped = emptySet(), removed = setOf("cos_sword_a"))
    }

    test("4.7 replacing a cosmetic of a category removes the old one and equips the new one") {
        val tracker = ActiveTracker(initial = mapOf("sword" to "cos_sword_a"))
        val replaced = mapOf("sword" to "cos_sword_b")

        tracker.observe(replaced)
        tracker.observe(replaced) shouldBe ActiveChange(equipped = setOf("cos_sword_b"), removed = setOf("cos_sword_a"))
    }

    test("4.7 a one-reading blip, such as a data reload, is not taken for an unequip") {
        val worn = mapOf("sword" to "cos_sword_a")
        val tracker = ActiveTracker(initial = worn)

        tracker.observe(emptyMap()) shouldBe ActiveChange.NONE
        tracker.observe(worn) shouldBe ActiveChange.NONE
        tracker.observe(worn) shouldBe ActiveChange.NONE
    }

    test("4.7 an unlock refreshes the items only when the cosmetic was really granted") {
        RefreshTriggers.afterUnlock(CosmeticUnlockOutcome.UNLOCKED) shouldBe true
        RefreshTriggers.afterUnlock(CosmeticUnlockOutcome.ALREADY_OWNED) shouldBe false
        RefreshTriggers.afterUnlock(CosmeticUnlockOutcome.FAILED) shouldBe false
    }

    // 4.12 — no transfer event is a trigger, so nothing is ever stripped when an item changes hands.
    test("4.12 dropping, dying, picking up and trading trigger no refresh and no removal") {
        RefreshTriggers.playerToRefresh(mockk<PlayerDropItemEvent>()) shouldBe null
        RefreshTriggers.playerToRefresh(mockk<PlayerDeathEvent>()) shouldBe null
        RefreshTriggers.playerToRefresh(mockk<EntityPickupItemEvent>()) shouldBe null
        RefreshTriggers.playerToRefresh(mockk<PlayerTradeEvent>()) shouldBe null
    }
})

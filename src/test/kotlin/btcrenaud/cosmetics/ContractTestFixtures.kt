package btcrenaud.cosmetics

import btcrenaud.cosmetics.entries.CosmeticCategoryEntry
import btcrenaud.cosmetics.entries.CosmeticDefinitionEntry
import com.typewritermc.core.entries.Ref
import io.kotest.core.spec.style.FunSpec
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.bukkit.entity.Player
import java.util.UUID

/**
 * Makes the persistence service run in memory for the whole spec: no write ever happens and a player's storage key is their
 * UUID. Restores the real writer and resolver afterwards. Shared by the contract specs (same seam as `CosmeticsResetSpec`).
 */
internal fun FunSpec.useInMemoryPersistence() {
    val service = CosmeticsPersistenceService
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    val originalWriter = service.writer
    val originalResolver = service.keyResolver

    beforeSpec {
        service.writer = CoalescingWriter(scope, windowMillis = { 0L }, write = { true }, pause = { awaitCancellation() })
        service.keyResolver = { it.toString() }
    }
    afterSpec {
        service.writer = originalWriter
        service.keyResolver = originalResolver
        scope.cancel()
    }
}

/** A player with a fresh UUID who holds exactly the permissions of [held]. */
internal fun playerHolding(held: Set<String> = emptySet()): Player {
    val player = mockk<Player>(relaxed = true)
    every { player.uniqueId } returns UUID.randomUUID()
    every { player.hasPermission(any<String>()) } answers { firstArg<String>() in held }
    return player
}

/** A definition of [category] (a category key), decoded without the registry. */
internal fun definitionIn(id: String, category: String, permission: String = ""): CosmeticDefinitionEntry =
    CosmeticDefinitionEntry(id = id, name = id, permission = permission, category = Ref(category, CosmeticCategoryEntry::class))

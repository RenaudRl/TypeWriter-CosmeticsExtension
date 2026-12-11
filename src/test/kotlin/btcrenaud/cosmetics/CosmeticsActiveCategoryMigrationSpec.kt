package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel

/** Active cosmetics stored under the old short category string (`chapeau`) follow the categories that became references. */
class CosmeticsActiveCategoryMigrationSpec : FunSpec({
    val service = CosmeticsPersistenceService
    val categories = setOf("cosmetic_cat_chapeau", "cosmetic_cat_misc")
    val lookup: (String) -> String? = { id -> id.takeIf { it in categories } }

    test("an old short category key becomes cosmetic_cat_<lower case>") {
        val migrated = service.migrateActiveCategories(mapOf("Chapeau" to "crown"), lookup)

        migrated shouldBe mapOf("cosmetic_cat_chapeau" to "crown")
    }

    test("a key that already designates a category is left as it is") {
        service.migrateActiveCategories(mapOf("cosmetic_cat_chapeau" to "crown"), lookup) shouldBe
            mapOf("cosmetic_cat_chapeau" to "crown")
    }

    test("a key that designates no category is kept, never dropped") {
        service.migrateActiveCategories(mapOf("unknown" to "x"), lookup) shouldBe mapOf("unknown" to "x")
    }

    test("when the old and the new key both exist, the new one wins") {
        service.migrateActiveCategories(mapOf("chapeau" to "old", "cosmetic_cat_chapeau" to "new"), lookup) shouldBe
            mapOf("cosmetic_cat_chapeau" to "new")
    }

    context("on load") {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val originalWriter = service.writer
        val originalStore = service.store
        val originalLookup = service.categoryLookup
        afterSpec {
            service.writer = originalWriter
            service.store = originalStore
            service.categoryLookup = originalLookup
            scope.cancel()
        }

        test("stored keys are migrated and the state is marked for rewrite") {
            val scheduled = mutableListOf<Long>()
            service.writer = CoalescingWriter(
                scope,
                windowMillis = { 3000L },
                write = { true },
                pause = { scheduled += it; awaitCancellation() },
            )
            service.categoryLookup = lookup
            service.store = FakeArtifactStore(
                cosmeticsContent = """{"profile-migrated":{"active":{"chapeau":"crown"}}}""",
            )

            service.loadCosmeticsData()

            service.getActiveCosmetics("profile-migrated") shouldBe mapOf("cosmetic_cat_chapeau" to "crown")
            scheduled shouldBe listOf(3000L)
        }

        test("nothing is rewritten when no key needed migrating") {
            val scheduled = mutableListOf<Long>()
            service.writer = CoalescingWriter(
                scope,
                windowMillis = { 3000L },
                write = { true },
                pause = { scheduled += it; awaitCancellation() },
            )
            service.categoryLookup = lookup
            service.store = FakeArtifactStore(
                cosmeticsContent = """{"profile-current":{"active":{"cosmetic_cat_misc":"charm"}}}""",
            )

            service.loadCosmeticsData()

            service.getActiveCosmetics("profile-current") shouldBe mapOf("cosmetic_cat_misc" to "charm")
            scheduled shouldBe emptyList()
        }
    }
})

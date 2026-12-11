package btcrenaud.cosmetics

import btcrenaud.cosmetics.CosmeticsPersistenceService.PlayerCosmeticData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeLessThan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.util.UUID
import kotlin.io.path.deleteIfExists
import kotlin.io.path.fileSize
import kotlin.time.measureTimedValue

private const val WRITE_CRITERION_MS = 500L
private const val COLD_HANG_GUARD_MS = 5_000L

/**
 * 5.6 measurement: size and write duration of the single cosmetics artifact for 1 000 players of 100
 * cosmetics each (synthetic data), off the game thread. The criterion is 500 ms (spec cosmetiques-persistance) and it
 * is asserted on the warm median, the steady state of every save after the first: measured at about 22 ms, so the
 * margin keeps a slow CI machine from making it flaky. A wall-clock budget cannot be made deterministic with an
 * injected clock, which would only test the comparison itself.
 */
class CosmeticsArtifactSizeSpec : FunSpec({
    val players = 1_000
    val cosmeticsPerPlayer = 100
    val activeSlots = listOf("hat", "back", "wings", "aura", "pet", "trail", "nameplate", "cloak")

    fun syntheticState(): Map<String, PlayerCosmeticData> = (0 until players).associate {
        UUID.randomUUID().toString() to PlayerCosmeticData(
            active = activeSlots.associateWith { slot -> "cosmetic_${slot}_${it % cosmeticsPerPlayer}" },
            unlocked = (0 until cosmeticsPerPlayer).map { n -> "cosmetic_${activeSlots[n % activeSlots.size]}_$n" }.toSet(),
        )
    }

    test("measure artifact size and write duration for 1000 players of 100 cosmetics") {
        val state = syntheticState()
        val file = Files.createTempFile("cosmetics-artifact", ".json")
        try {
            val compactJson = Json { encodeDefaults = true }

            // Cold run first: the first save after a restart is the worst case the JIT has not seen.
            val cold = withContext(Dispatchers.IO) {
                measureTimedValue {
                    val text = CosmeticsPersistenceService.json.encodeToString(state)
                    Files.writeString(file, text)
                }.duration.inWholeMilliseconds
            }
            val warm = withContext(Dispatchers.IO) {
                (1..5).map {
                    measureTimedValue {
                        val text = CosmeticsPersistenceService.json.encodeToString(state)
                        Files.writeString(file, text)
                    }.duration.inWholeMilliseconds
                }.sorted()[2]
            }
            val prettyBytes = file.fileSize()
            val compactBytes = compactJson.encodeToString(state).toByteArray().size

            println("[5.6] players=$players cosmetics/player=$cosmeticsPerPlayer")
            println("[5.6] size pretty=$prettyBytes B (${prettyBytes / 1024} KiB), compact=$compactBytes B (${compactBytes / 1024} KiB)")
            println("[5.6] encode+write cold=$cold ms, warm median=$warm ms (target < 500 ms)")

            warm shouldBeLessThan WRITE_CRITERION_MS
            // Cold is the first write after a restart, JIT included: it is reported above and only guarded against a hang here.
            cold shouldBeLessThan COLD_HANG_GUARD_MS
        } finally {
            file.deleteIfExists()
        }
    }
})

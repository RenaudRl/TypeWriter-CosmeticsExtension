package btcrenaud.cosmetics

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import java.io.File

/**
 * the extension's own sources never reach for the global scheduler, the global player list or
 * the global world. Comments and string literals are stripped first, so a log line or a KDoc that merely
 * names a symbol is not a violation.
 */
class FoliaSourceScanSpec : FunSpec({
    // Gradle runs the tests from the module directory.
    val sources = File("src/main/kotlin")

    val forbidden = listOf(
        "Bukkit scheduler" to Regex("""\b(Bukkit|server|getServer\(\))\s*\.\s*(getScheduler\s*\(|scheduler\b)"""),
        "BukkitRunnable" to Regex("""\bBukkitRunnable\b"""),
        "Dispatchers.Sync" to Regex("""\bDispatchers\s*\.\s*Sync\b"""),
        "global world access" to Regex("""\bBukkit\s*\.\s*(getWorlds?\s*\(|worlds\b|getEntity\s*\()"""),
    )
    // The one place allowed to read the online list: it hands every player to its own entity scheduler at once.
    val onlinePlayers = Regex("""\b(getOnlinePlayers|onlinePlayers)\b""")
    val onlinePlayersAllowedIn = "OnlinePlayerSeeding.kt"

    fun kotlinFiles(): List<File> = sources.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    fun code(file: File): String = file.readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""//[^\n]*"""), "")
        .replace(Regex(""""(?:\\.|[^"\\\n])*""""), "\"\"")

    test("the scanner finds the sources of the extension") {
        sources.isDirectory shouldBe true
        kotlinFiles().isNotEmpty() shouldBe true
    }

    test("no source uses the global scheduler, Dispatchers.Sync or a global world lookup") {
        val violations = kotlinFiles().flatMap { file ->
            val text = code(file)
            forbidden.filter { (_, pattern) -> pattern.containsMatchIn(text) }
                .map { (label, _) -> "${file.name}: $label" }
        }
        violations.shouldBeEmpty()
    }

    test("the online player list is read only where each player is handed to its own entity scheduler") {
        val outside = kotlinFiles()
            .filter { onlinePlayers.containsMatchIn(code(it)) }
            .map { it.name }
            .filter { it != onlinePlayersAllowedIn }
        outside.shouldBeEmpty()
    }
})

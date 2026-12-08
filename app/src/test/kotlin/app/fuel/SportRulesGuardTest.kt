package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou des règles par sport (ticket 111, CA8, ADR 013 § 3) : dans le code livré des quatre modules, aucune
 * construction `SportRules(` hors de `engine/.../SportRules.kt`. Les règles d'un sport se choisissent dans
 * `SportRules.defaultFor` (avec une nouvelle `ENGINE_VERSION`) et se lisent par `EngineParameters.rulesFor` : une règle
 * construite ailleurs (un écran, un ViewModel) échapperait au versionnement des paramètres. Commentaires et contenu des
 * chaînes ignorés ([BackgroundScopeRules.codeOnly]).
 */
class SportRulesGuardTest {
    @Test
    fun `shipped code builds sport rules only in their own file`() {
        val root = listOf(File("."), File("..")).first { File(it, "engine/src/main").isDirectory }
        val sources = MODULES.flatMap { module ->
            val dir = File(root, "$module/src/main")
            assertTrue("dossier introuvable : $dir", dir.isDirectory)
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { module to it }.toList()
        }
        assertTrue("trop peu de sources trouvées sous $root", sources.size > 50)
        val own = sources.filter { (_, file) -> file.invariantSeparatorsPath.endsWith(RULES_FILE) }
        assertEquals("fichier des règles introuvable", 1, own.size)

        val violations = (sources - own.toSet()).flatMap { (module, file) ->
            SportRulesRules.violations("$module/${file.name}", file.readText())
        }

        assertEquals(
            "Règles de sport construites hors de `SportRules.kt` (ticket 111) : passer par `SportRules.defaultFor` " +
                "et `EngineParameters.rulesFor`",
            emptyList<String>(),
            violations
        )
    }

    @Test
    fun `faulty samples are caught`() {
        val sample = """
            fun bad(p: EngineParameters) {
                val a = SportRules(duringEffort = DuringEffortPolicy.NEVER)
                val b = app.fuel.engine.SportRules ()
                val c = p.rulesFor(sport).copy(maxWaterMlPerHour = 400.0) + SportRules(
                )
            }
        """.trimIndent()

        assertEquals(
            listOf("Sample.kt:2 : SportRules(", "Sample.kt:3 : SportRules(", "Sample.kt:4 : SportRules("),
            SportRulesRules.violations("Sample.kt", sample)
        )
    }

    @Test
    fun `reading, defaults, references, comments and strings are accepted`() {
        val sample = """
            import app.fuel.engine.SportRules
            // Avant : SportRules(intakeIntervalMinutes = 30.0)
            /** Jamais `SportRules()` ici. */
            fun ok(p: EngineParameters, rules: SportRules): SportRules {
                val text = "SportRules()"
                val all = Sport.entries.associateWith(SportRules::defaultFor)
                val common = SportRules.COMMON
                val mySportRules = rulesFor(Sport.CYCLING)
                return p.rulesFor(Sport.RUNNING)
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), SportRulesRules.violations("Ok.kt", sample))
    }

    private companion object {
        val MODULES = listOf("app", "data", "network", "engine")

        /** Le seul fichier où les règles se construisent (chemin relatif au module). */
        const val RULES_FILE = "engine/src/main/kotlin/app/fuel/engine/SportRules.kt"
    }
}

/** Règles du garde-fou [SportRulesGuardTest], testables sur un texte. */
internal object SportRulesRules {
    private val construction = Regex("""\bSportRules\s*\(""")

    fun violations(fileName: String, source: String): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        return construction.findAll(code).map { match ->
            val line = code.substring(0, match.range.first).count { it == '\n' } + 1
            "$fileName:$line : SportRules("
        }.toList()
    }
}

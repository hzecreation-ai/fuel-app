package app.fuel

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Garde-fou de la porte d'entrée du moteur (ticket 110, ADR 013 § 3) : hors de `engine/src/main`, le code livré
 * (`src/main` de `:app`, `:data`, `:network`) n'appelle ni n'importe directement `CyclingCarbCalculator`,
 * `PerceivedEffortCarbCalculator` ou `HydrationCalculator` : le calcul d'une séance passe par `SessionEngine`
 * (dans l'appli, par l'adaptateur `SessionCalculator`). Commentaires et contenu des chaînes ignorés
 * ([BackgroundScopeRules.codeOnly]). Aucune exception.
 */
class EngineEntryGuardTest {
    @Test
    fun `shipped code outside the engine never calls a calculator directly`() {
        val root = listOf(File("."), File("..")).first { File(it, "engine/src/main").isDirectory }
        val sources = MODULES.flatMap { module ->
            val dir = File(root, "$module/src/main")
            assertTrue("dossier introuvable : $dir", dir.isDirectory)
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { module to it }.toList()
        }
        assertTrue("trop peu de sources trouvées sous $root", sources.size > 50)

        val violations = sources.flatMap { (module, file) ->
            EngineEntryRules.violations("$module/${file.name}", file.readText())
        }

        assertEquals(
            "Calculateur du moteur appelé hors de `:engine` (ticket 110, ADR 013) : passer par `SessionEngine` " +
                "(dans l'appli, `SessionCalculator`)",
            emptyList<String>(),
            violations
        )
    }

    @Test
    fun `faulty samples are caught`() {
        val sample = """
            import app.fuel.engine.hydration.HydrationCalculator
            import app.fuel.engine.cycling.*
            fun bad(p: EngineParameters) {
                val a = CyclingCarbCalculator(p.cycling, p.recovery)
                val b = app.fuel.engine.perceived.PerceivedEffortCarbCalculator()
                val c = ::HydrationCalculator
            }
        """.trimIndent()

        assertEquals(
            listOf(
                "Sample.kt:1 : HydrationCalculator",
                "Sample.kt:4 : CyclingCarbCalculator",
                "Sample.kt:5 : PerceivedEffortCarbCalculator",
                "Sample.kt:6 : HydrationCalculator"
            ),
            EngineEntryRules.violations("Sample.kt", sample)
        )
    }

    @Test
    fun `engine entry, other engine types, comments and strings are accepted`() {
        val sample = """
            import app.fuel.engine.session.SessionEngine
            import app.fuel.engine.hydration.HydrationResult
            import app.fuel.engine.hydration.HydrationPlanChecker
            // Avant le ticket 110 : CyclingCarbCalculator(parameters.cycling).calculate(input)
            /** Jamais `HydrationCalculator` ici. */
            fun ok(p: EngineParameters, r: HydrationResult) {
                val result = SessionEngine(p).calculate(input)
                val text = "PerceivedEffortCarbCalculator"
                val checker = HydrationPlanChecker(p.hydration)
                val myHydrationCalculatorLike = 1
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), EngineEntryRules.violations("Ok.kt", sample))
    }

    /**
     * Ticket 111 (CA13, décision D1 de l'architecte) : les trois calculateurs sont `internal` à `:engine`, ce qui fait
     * refuser par le compilateur tout contournement (`typealias` public, fonction publique qui en renvoie un…). Ce
     * test empêche de retirer `internal` sans qu'aucun test ne rougisse.
     */
    @Test
    fun `the three calculators are declared internal in the engine`() {
        val root = listOf(File("."), File("..")).first { File(it, "engine/src/main").isDirectory }
        val declarations = File(root, "engine/src/main").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { EngineEntryRules.calculatorDeclarations(it.name, it.readText()) }
            .toList()

        assertEquals(
            "Calculateur du moteur non `internal` (ticket 111, ADR 013 § 3)",
            listOf(
                "CyclingCarbCalculator.kt : CyclingCarbCalculator : internal",
                "HydrationCalculator.kt : HydrationCalculator : internal",
                "PerceivedEffortCarbCalculator.kt : PerceivedEffortCarbCalculator : internal"
            ),
            declarations.sorted()
        )
    }

    @Test
    fun `calculator declarations without internal are caught, internal ones accepted`() {
        val faulty = """
            /** internal class HydrationCalculator (commentaire ignoré) */
            class HydrationCalculator(private val p: HydrationParameters) {
            public class CyclingCarbCalculator(
            open class PerceivedEffortCarbCalculator
        """.trimIndent()
        assertEquals(
            listOf(
                "F.kt : HydrationCalculator : public",
                "F.kt : CyclingCarbCalculator : public",
                "F.kt : PerceivedEffortCarbCalculator : public"
            ),
            EngineEntryRules.calculatorDeclarations("F.kt", faulty)
        )

        val valid = """
            internal class HydrationCalculator(
            internal open class CyclingCarbCalculator(
            data class HydrationCalculatorInput(val x: Int)
        """.trimIndent()
        assertEquals(
            listOf("V.kt : HydrationCalculator : internal", "V.kt : CyclingCarbCalculator : internal"),
            EngineEntryRules.calculatorDeclarations("V.kt", valid)
        )
    }

    private companion object {
        /** Modules dont le code livré est contrôlé : tous sauf `:engine`. */
        val MODULES = listOf("app", "data", "network")
    }
}

/** Règles du garde-fou [EngineEntryGuardTest], testables sur un texte. */
internal object EngineEntryRules {
    private val calculator = Regex("""\b(CyclingCarbCalculator|PerceivedEffortCarbCalculator|HydrationCalculator)\b""")

    fun violations(fileName: String, source: String): List<String> {
        val code = BackgroundScopeRules.codeOnly(source)
        return calculator.findAll(code).map { match ->
            val line = code.substring(0, match.range.first).count { it == '\n' } + 1
            "$fileName:$line : ${match.value}"
        }.distinct().toList()
    }

    /** Déclaration d'un calculateur : modificateurs (en minuscules) avant `class`, puis le nom. */
    private val declaration = Regex(
        """(?m)^[ \t]*((?:[a-z]+[ \t]+)*)class[ \t]+(CyclingCarbCalculator|PerceivedEffortCarbCalculator|""" +
            """HydrationCalculator)\b"""
    )

    /** Calculateurs déclarés dans [source] : « fichier : nom : internal | public » (commentaires ignorés). */
    fun calculatorDeclarations(fileName: String, source: String): List<String> =
        declaration.findAll(BackgroundScopeRules.codeOnly(source)).map { match ->
            val visibility = if ("internal" in match.groupValues[1].split(Regex("""\s+"""))) "internal" else "public"
            "$fileName : ${match.groupValues[2]} : $visibility"
        }.toList()
}

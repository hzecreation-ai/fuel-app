package app.fuel.engine.perceived

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import java.io.File
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Génère les tableaux de la méthode sans capteur destinés au porteur (validation D1 course) à partir du moteur
 * réel : `engine/build/reports/reference-tables-perceived.md`. Rapport, pas assertion métier.
 */
class PerceivedReferenceTablesReportTest {
    private val calculator = PerceivedEffortCarbCalculator()
    private val hours = listOf(1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0)
    private val levelNames = mapOf(
        IntensityLevel.VERY_EASY to "Très facile",
        IntensityLevel.EASY to "Facile",
        IntensityLevel.TEMPO to "Tempo",
        IntensityLevel.THRESHOLD to "Seuil",
        IntensityLevel.RACE to "Course"
    )

    private fun fr(value: Double, decimals: Int): String = String.format(Locale.FRANCE, "%.${decimals}f", value)

    private fun target(input: PerceivedEffortInput): PerceivedEffortCarbResult =
        (calculator.calculate(input) as EngineResult.Success).value

    private fun cell(result: PerceivedEffortCarbResult) =
        fr(result.values.targetGramsPerHour, 1) + if (result.values.capped) " (plafond)" else ""

    private fun header(first: String) = "| $first | " + hours.joinToString(" | ") { "${fr(it, 1)} h" } + " |\n" +
        "|---|" + hours.joinToString("") { "---|" }

    private fun levelTable(out: StringBuilder, sport: EnduranceSport, title: String) {
        out.appendLine("### $title — cible g/h par niveau × durée (moteur v$ENGINE_VERSION)")
        out.appendLine()
        out.appendLine(header("Niveau \\ durée"))
        for (level in IntensityLevel.entries) {
            val index = calculator.intensityIndex(PerceivedIntensity.Level(level))
            val cells = hours.map { h ->
                cell(target(PerceivedEffortInput(sport, PerceivedIntensity.Level(level), durationMinutes = h * 60.0)))
            }
            out.appendLine("| ${levelNames.getValue(level)} (${fr(index, 0)}) | " + cells.joinToString(" | ") + " |")
        }
        out.appendLine()
    }

    @Test
    fun `writes perceived effort reference tables report`() {
        val out = StringBuilder()
        levelTable(out, EnduranceSport.RUNNING, "Course à pied")
        levelTable(out, EnduranceSport.TRAIL, "Trail (durée saisie)")

        out.appendLine("### RPE 1–10 × durée — cible g/h (tous sports)")
        out.appendLine()
        out.appendLine(header("RPE \\ durée"))
        for (v in 1..10) {
            val cells = hours.map { h ->
                cell(target(PerceivedEffortInput(EnduranceSport.RUNNING, PerceivedIntensity.Rpe(v), h * 60.0)))
            }
            out.appendLine("| $v | " + cells.joinToString(" | ") + " |")
        }
        out.appendLine()

        out.appendLine("### Trail — durée estimée (8 km-effort/h par défaut) et cible g/h")
        out.appendLine()
        out.appendLine("| Parcours | km-effort | Durée estimée | Facile g/h (total) | Tempo g/h (total) |")
        out.appendLine("|---|---|---|---|---|")
        val courses = listOf(15.0 to 600.0, 22.0 to 2_000.0, 30.0 to 1_500.0, 42.0 to 2_500.0, 60.0 to 3_500.0)
        for ((km, dPlus) in courses) {
            val course = TrailCourse(km, dPlus)
            val easy =
                target(
                    PerceivedEffortInput(
                        EnduranceSport.TRAIL,
                        PerceivedIntensity.Level(IntensityLevel.EASY),
                        course = course
                    )
                )
            val tempo =
                target(
                    PerceivedEffortInput(
                        EnduranceSport.TRAIL,
                        PerceivedIntensity.Level(IntensityLevel.TEMPO),
                        course = course
                    )
                )
            val effortKm = requireNotNull(easy.step(StepId.EFFORT_DISTANCE))
            val duration = requireNotNull(easy.step(StepId.DURATION))
            out.appendLine(
                "| ${fr(km, 0)} km / ${fr(dPlus, 0)} m D+ | ${fr(effortKm, 0)} | ${fr(duration, 2)} h | " +
                    "${cell(
                        easy
                    )} (${fr(easy.values.totalGrams, 0)} g) | ${cell(tempo)} (${fr(tempo.values.totalGrams, 0)} g) |"
            )
        }

        val file = File("build/reports/reference-tables-perceived.md")
        file.parentFile.mkdirs()
        file.writeText(out.toString(), Charsets.UTF_8)
        println(out)
        assertTrue(file.length() > 0)
    }
}

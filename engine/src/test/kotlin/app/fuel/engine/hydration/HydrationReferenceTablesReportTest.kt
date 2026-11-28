package app.fuel.engine.hydration

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import java.io.File
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Génère les tableaux eau / sodium destinés au porteur (validation D1 hydratation/sodium) à partir du moteur réel :
 * `engine/build/reports/reference-tables-hydration.md`. Rapport, pas assertion métier.
 */
class HydrationReferenceTablesReportTest {
    private val calculator = HydrationCalculator()
    private val temperatures = listOf(10.0, 20.0, 25.0, 30.0, 35.0)
    private val profileNames = mapOf(
        SweatProfile.LIGHT to "Léger",
        SweatProfile.MEDIUM to "Moyen",
        SweatProfile.HEAVY to "Fort"
    )

    private fun fr(value: Double): String = String.format(Locale.FRANCE, "%.0f", value)

    @Test
    fun `writes hydration reference tables report`() {
        val out = StringBuilder()
        for (hours in listOf(1.0, 4.0)) {
            for (mass in listOf(70.0, null)) {
                val massLabel = if (mass == null) "sans poids (référence 70 kg)" else "70 kg saisis"
                out.appendLine(
                    "### ${fr(hours)} h, Tempo, 50 % d'humidité, sueur moyennement salée, $massLabel " +
                        "— eau mL/h / sodium mg/h (moteur v$ENGINE_VERSION)"
                )
                out.appendLine()
                out.appendLine(
                    "| Température | " + SweatProfile.entries.joinToString(" | ") {
                        profileNames.getValue(it)
                    } + " |"
                )
                out.appendLine("|---|---|---|---|")
                for (t in temperatures) {
                    val cells = SweatProfile.entries.map { profile ->
                        val r = calculator.calculate(
                            HydrationInput(
                                hours * 60.0,
                                HydrationIntensity.Level(IntensityLevel.TEMPO),
                                t,
                                50.0,
                                profile,
                                SweatSaltiness.AVERAGE,
                                mass
                            )
                        )
                        val v = (r as EngineResult.Success).value
                        val flag = if (v.warnings.isEmpty()) "" else " *"
                        "${fr(v.values.waterMlPerHour)} / ${fr(v.values.sodiumMgPerHour)} " +
                            "(sueur ${fr(v.values.sweatRateMlPerHour)})$flag"
                    }
                    out.appendLine("| ${fr(t)} °C | " + cells.joinToString(" | ") + " |")
                }
                out.appendLine()
            }
        }
        out.appendLine("`*` : au moins un avertissement (chaleur ≥ 30 °C, eau limitée par la perte, plafond…).")

        val file = File("build/reports/reference-tables-hydration.md")
        file.parentFile.mkdirs()
        file.writeText(out.toString(), Charsets.UTF_8)
        println(out)
        assertTrue(file.length() > 0)
    }
}

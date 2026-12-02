package app.fuel.engine.cycling

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import java.io.File
import java.util.Locale
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Génère les tableaux de référence destinés au porteur (validation des tables, décision D1) à partir du moteur
 * réel : `engine/build/reports/reference-tables.md`. Ce n'est pas une assertion métier, mais un rapport.
 */
class ReferenceTablesReportTest {
    private val parameters = EngineParameters.DEFAULT.cycling

    private fun fr(value: Double, decimals: Int): String = String.format(Locale.FRANCE, "%.${decimals}f", value)

    @Test
    fun `writes reference tables report`() {
        val out = StringBuilder()

        out.appendLine("### Part glucidique de la dépense selon l'IF (table par défaut)")
        out.appendLine()
        out.appendLine("| IF | Part glucidique |")
        out.appendLine("|---|---|")
        for (step in 10..21) {
            val intensityFactor = step * 0.05
            val share = parameters.carbShareByIntensityFactor.valueAt(intensityFactor)
            out.appendLine("| ${fr(intensityFactor, 2)} | ${fr(share * 100, 1)} % |")
        }
        out.appendLine()

        out.appendLine("### Facteur de remplacement selon la durée (table par défaut)")
        out.appendLine()
        out.appendLine("| Durée (h) | Facteur |")
        out.appendLine("|---|---|")
        for (halfHours in 1..12) {
            val hours = halfHours * 0.5
            val factor = parameters.replacementFactorByDurationHours.valueAt(hours)
            out.appendLine("| ${fr(hours, 1)} | ${fr(factor, 3)} |")
        }
        out.appendLine()

        // Ticket 097 : plafond selon la durée (intestin non entraîné / entraîné).
        out.appendLine("### Plafond selon la durée (g/h, ticket 097)")
        out.appendLine()
        out.appendLine("| Durée (h) | Défaut | Intestin entraîné |")
        out.appendLine("|---|---|---|")
        for (quarterHours in 2..16) {
            val hours = quarterHours * 0.25
            val normal = parameters.softCapAt(hours, trainedGut = false)
            val trained = parameters.softCapAt(hours, trainedGut = true)
            out.appendLine("| ${fr(hours, 2)} | ${fr(normal, 1)} | ${fr(trained, 1)} |")
        }
        out.appendLine()

        val durations = listOf(0.75, 1.0, 1.5, 2.0, 3.0, 4.0, 5.0)
        val intensities = listOf(0.55, 0.65, 0.70, 0.75, 0.76, 0.85, 0.90)
        val calculator = CyclingCarbCalculator(parameters)
        for ((ftp, trainedGut) in listOf(210.0 to false, 300.0 to false, 300.0 to true)) {
            val gut = if (trainedGut) ", intestin entraîné" else ""
            out.appendLine("### Cible g/h — FTP ${fr(ftp, 0)} W, VI 1,0$gut (moteur v$ENGINE_VERSION)")
            out.appendLine()
            out.appendLine("| IF \\ durée | " + durations.joinToString(" | ") { "${fr(it, 2)} h" } + " |")
            out.appendLine("|---|" + durations.joinToString("") { "---|" })
            for (intensityFactor in intensities) {
                val cells = durations.map { hours ->
                    val result = calculator.calculate(
                        CyclingInput(
                            hours * 60.0,
                            ftp,
                            CyclingIntensity.ByIntensityFactor(intensityFactor),
                            trainedGut = trainedGut
                        )
                    )
                    val value = (result as EngineResult.Success).value.values
                    fr(value.targetGramsPerHour, 1) + if (value.capped) " (plafond)" else ""
                }
                out.appendLine("| ${fr(intensityFactor, 2)} | " + cells.joinToString(" | ") + " |")
            }
            out.appendLine()
        }

        val file = File("build/reports/reference-tables.md")
        file.parentFile.mkdirs()
        file.writeText(out.toString(), Charsets.UTF_8)
        println(out)
        assertTrue(file.length() > 0)
    }
}

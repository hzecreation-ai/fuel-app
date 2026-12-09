package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.golden.GoldenProducts
import app.fuel.domain.toResult
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.compositionTargets
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Charge de chaque arrêt en eau libre avec ravitaillement (revue + QA du 084-j, question du PO : « grosse prise d'un
 * coup », point 15 de l'inventaire, reporté à la v9). Le moteur répartit le total de la séance sur les **seuls**
 * arrêts de la fenêtre (45 min → fin − 15 min) : ce test **documente** la plus grosse prise (glucides, eau) et le nombre
 * d'arrêts, à l'intervalle par défaut (30 min), sans « intestin entraîné », par la même surface que l'appli
 * (`SessionCalculator`, `compositionTargets`, `PlanComposer.proposePlan` sur les favoris du corpus, `IntakeScheduler`
 * du sport). Il n'affirme que la structure (fenêtre, nombre d'arrêts, cas limite « aucun arrêt ») et imprime le
 * tableau ; les quantités sont celles du moteur v8, à reprendre par la fiche de la v9.
 */
class SwimmingStopLoadTableTest {
    private val parameters = EngineParameters.DEFAULT
    private val sport = Sport.entries.first { it.waterVenues.isNotEmpty() }
    private val schedule = parameters.scheduleFor(sport)

    private data class Row(
        val minutes: Int,
        val level: IntensityLevel,
        val waterCelsius: Double,
        val interval: Double,
        val targetCarbs: Double,
        val targetWater: Double,
        val slots: Int,
        val stops: Int,
        val maxCarbs: Double,
        val maxWater: Double,
        val unplaced: Boolean
    )

    private fun row(minutes: Int, level: IntensityLevel, waterCelsius: Double, interval: Double? = null): Row {
        val request = SessionRequest(
            sport = sport,
            intensityMode = IntensityMode.LEVEL,
            durationMinutes = minutes.toDouble(),
            level = level,
            bodyMassKg = 70.0,
            waterVenue = WaterVenue.OPEN_WATER,
            waterTemperatureCelsius = waterCelsius,
            feedSupport = true
        )
        val calculation = (SessionCalculator(parameters).calculate(request) as SessionOutcome.Success).calculation
        assertEquals(IntakesDuringEffort.Allowed, calculation.intakesDuring)
        val targets = calculation.toResult().compositionTargets()
        val proposal = (
            PlanComposer(parameters.composition).proposePlan(GoldenProducts.FAVORITES, targets) as
                EngineResult.Success
            ).value
        val chosen = interval ?: parameters.intervalFor(sport, null)
        val scheduler = IntakeScheduler(schedule)
        val result = (
            scheduler.schedule(proposal.lines, minutes.toDouble(), GoldenProducts.NAMES, chosen) as
                EngineResult.Success
            ).value
        return Row(
            minutes,
            level,
            waterCelsius,
            chosen,
            calculation.carbs.values.totalGrams,
            calculation.hydration.values.waterTotalMl,
            scheduler.carbSlots(minutes.toDouble(), chosen).size,
            result.intakes.size,
            result.intakes.maxOfOrNull { it.carbsGrams } ?: 0.0,
            result.intakes.maxOfOrNull { it.waterMl } ?: 0.0,
            WarningCode.ITEMS_NOT_SCHEDULED in result.warnings
        )
    }

    /** Cible de la séance divisée par le nombre de créneaux de la fenêtre (indépendant des produits favoris). */
    private fun perStop(r: Row): String = if (r.slots == 0) {
        "—"
    } else {
        String.format(Locale.ROOT, "%.1f g · %.0f mL", r.targetCarbs / r.slots, r.targetWater / r.slots)
    }

    @Test
    fun `open water with feed support - biggest stop and number of stops (table for the v9 ticket)`() {
        val rows = listOf(91, 95, 104, 130, 180).flatMap { minutes ->
            listOf(IntensityLevel.TEMPO, IntensityLevel.THRESHOLD, IntensityLevel.RACE).flatMap { level ->
                listOf(22.0, 30.0).map { celsius -> row(minutes, level, celsius) }
            }
        } + row(91, IntensityLevel.THRESHOLD, 22.0, interval = 40.0) +
            row(94, IntensityLevel.THRESHOLD, 22.0, interval = 40.0)

        println(
            "| Durée | Niveau | Eau | Intervalle | Cible glucides | Cible eau | Arrêts | Cible / arrêt | " +
                "Plus grosse prise (plan) | Non placé |"
        )
        println("|---|---|---|---|---|---|---|---|---|---|")
        rows.forEach { r ->
            println(
                String.format(
                    Locale.ROOT,
                    "| %d min | %s | %.0f °C | %.0f min | %.1f g | %.0f mL | %d | %s | %.1f g · %.0f mL | %s |",
                    r.minutes,
                    r.level,
                    r.waterCelsius,
                    r.interval,
                    r.targetCarbs,
                    r.targetWater,
                    r.stops,
                    perStop(r),
                    r.maxCarbs,
                    r.maxWater,
                    if (r.unplaced) "oui" else "non"
                )
            )
        }

        // Structure : un arrêt par créneau de la fenêtre (45 min → fin − 15 min) quand le plan a quelque chose.
        rows.filter { !it.unplaced }.forEach { assertTrue("$it", it.stops <= it.slots) }
        // 1 h 31 à 1 h 44 à 30 min : un seul créneau (60 min).
        rows.filter { it.minutes in 91..104 && it.interval == 30.0 }.forEach { assertEquals("$it", 1, it.slots) }
        // 1 h 31 et 1 h 34 à 40 min : aucun créneau (40 < 45 et 80 > fin − 15), tout est « non placé ».
        rows.filter { it.interval == 40.0 }.forEach {
            assertEquals("$it", 0, it.slots)
            assertEquals("$it", 0, it.stops)
            assertTrue("$it", it.unplaced)
        }
    }
}

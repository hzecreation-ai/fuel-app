package app.fuel.engine.session

import app.fuel.engine.AssumptionCode
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * BUG-205 : hypothèses d'une séance sans prise pendant l'effort. Le moteur classe aussi les hypothèses
 * ([noIntakeScope]) ; celles qui décrivent une cible pendant l'effort ne sont pas présentées
 * ([IntakesDuringEffort.shownAssumptions]). Le résultat du calcul garde la liste complète (corpus v8 inchangé).
 */
class NoIntakeAssumptionsTest {
    private val engine = SessionEngine(EngineParameters.DEFAULT)

    private fun success(input: SessionInput): SessionResult {
        val result = engine.calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    private fun swim(minutes: Double, venue: WaterVenue, feedSupport: Boolean = false, bodyMassKg: Double? = 70.0) =
        SessionInput(
            Sport.SWIMMING,
            SessionIntensity.Perceived.Level(IntensityLevel.TEMPO),
            minutes,
            athlete = Athlete(bodyMassKg = bodyMassKg),
            water = WaterConditions(venue, null, false),
            feedSupport = feedSupport
        )

    @Test
    fun `pool 60 min - neither the carb target estimate nor the salt assumption is shown`() {
        val result = success(swim(60.0, WaterVenue.POOL))
        assertTrue(result.intakesDuring is IntakesDuringEffort.None)
        // Le calcul garde tout (corpus figé v8) …
        assertTrue(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE in result.carbs.assumptions)
        assertTrue(AssumptionCode.DEFAULT_SWEAT_SALTINESS in result.hydration.assumptions)
        // … mais seules les hypothèses de la perte et du poids sont présentées.
        assertEquals(
            listOf(
                AssumptionCode.HYDRATION_ESTIMATE,
                AssumptionCode.DEFAULT_WATER_TEMPERATURE,
                AssumptionCode.BODY_MASS_USED_IN_WATER
            ),
            result.shownAssumptions
        )
    }

    @Test
    fun `open water without feed support, no body mass - the reference body mass stays`() {
        val result = success(swim(180.0, WaterVenue.OPEN_WATER, bodyMassKg = null))
        assertEquals(
            listOf(
                AssumptionCode.HYDRATION_ESTIMATE,
                AssumptionCode.DEFAULT_WATER_TEMPERATURE,
                AssumptionCode.REFERENCE_BODY_MASS
            ),
            result.shownAssumptions
        )
    }

    @Test
    fun `open water with feed support - every assumption is shown`() {
        val result = success(swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true))
        assertEquals(IntakesDuringEffort.Allowed, result.intakesDuring)
        assertEquals((result.carbs.assumptions + result.hydration.assumptions).distinct(), result.shownAssumptions)
        assertTrue(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE in result.shownAssumptions)
    }

    @Test
    fun `land sports - shown assumptions are the whole list, unchanged`() {
        val inputs = listOf(
            SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(6), 90.0),
            SessionInput(Sport.TRAIL, SessionIntensity.Perceived.Level(IntensityLevel.EASY), 240.0),
            SessionInput(
                Sport.CYCLING,
                SessionIntensity.Power.ByIntensityFactor(intensityFactor = 0.7, ftpWatts = 210.0),
                120.0
            )
        )
        inputs.forEach { input ->
            val result = success(input)
            assertEquals(
                (result.carbs.assumptions + result.hydration.assumptions).distinct(),
                result.shownAssumptions,
                "${input.sport}"
            )
        }
    }

    @Test
    fun `every assumption describing a target during the effort is removed without intakes`() {
        val all = AssumptionCode.entries.toList()
        val shown = IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT).shownAssumptions(all)
        assertEquals(
            listOf(
                AssumptionCode.DEFAULT_VARIABILITY_INDEX,
                AssumptionCode.MECHANICAL_WORK_AS_KCAL,
                AssumptionCode.PLANNED_WORK_USED,
                AssumptionCode.PERCEIVED_EFFORT_ESTIMATE,
                AssumptionCode.DEFAULT_SWEAT_SALTINESS,
                AssumptionCode.CARB_TYPE_UNKNOWN
            ),
            all - shown.toSet()
        )
        assertTrue(AssumptionCode.BODY_MASS_USED_IN_WATER in shown)
        assertEquals(all, IntakesDuringEffort.Allowed.shownAssumptions(all + all))
    }
}

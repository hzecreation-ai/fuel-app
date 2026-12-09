package app.fuel.engine.composition

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.hydration.HydrationPlanChecker
import app.fuel.engine.hydration.HydrationResult
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import app.fuel.engine.session.SessionResult
import app.fuel.engine.session.WaterConditions
import app.fuel.engine.session.compositionTargets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private val GEL = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)
private val DRINK = FuelItem("drink", carbsGrams = 30.0, sodiumMg = 250.0, waterMl = 500.0, fructoseRatio = 0.5)
private val WATER = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)
private val CAPS = FuelItem("caps", carbsGrams = 0.0, sodiumMg = 200.0)

/**
 * BUG-201 (ticket 084-g) : la composition d'une séance **sans prise pendant** ne lève plus d'exception. Depuis le
 * 084-b, une telle séance n'a plus d'étape `WATER_CEILING` ; `PlanComposer` (proposition, évaluation d'un plan vide ou
 * non) et `HydrationPlanChecker` la lisaient par `requireNotNull`. Garde-fou du moteur : plafond d'eau 0
 * (`HydrationResult.waterCeilingMlPerHour`), résultat typé. Séances réelles, `EngineParameters.DEFAULT`.
 */
class NoIntakeCompositionTest {
    private val engine = SessionEngine(EngineParameters.DEFAULT)
    private val composer = PlanComposer(EngineParameters.DEFAULT.composition)

    private fun swim(minutes: Double, venue: WaterVenue, feedSupport: Boolean = false): SessionResult {
        val input = SessionInput(
            Sport.SWIMMING,
            SessionIntensity.Perceived.Level(IntensityLevel.TEMPO),
            minutes,
            water = WaterConditions(venue),
            feedSupport = feedSupport
        )
        val result = engine.calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    /** Piscine 2 h, eau libre sans ravitaillement 3 h, avec ravitaillement 1 h 15 (trop courte) : rien pendant. */
    private val noIntakeSessions: List<SessionResult>
        get() = listOf(
            swim(120.0, WaterVenue.POOL),
            swim(180.0, WaterVenue.OPEN_WATER),
            swim(75.0, WaterVenue.OPEN_WATER, feedSupport = true)
        )

    @Test
    fun `the BUG-201 probe no longer throws`() {
        // Sonde de la QA (fiche BUG-201), telle qu'écrite : piscine 2 h, Rpe 5.
        val input = SessionInput(
            Sport.SWIMMING,
            SessionIntensity.Perceived.Rpe(5),
            durationMinutes = 120.0,
            water = WaterConditions(WaterVenue.POOL)
        )
        val result = engine.calculate(input) as EngineResult.Success
        val targets = result.value.compositionTargets()
        assertTrue(PlanComposer().evaluate(emptyList(), targets) is EngineResult.Success)
        assertTrue(PlanComposer().proposePlan(emptyList(), targets, emptyMap()) is EngineResult.Success)
    }

    @Test
    fun `an empty plan of a session without intakes is evaluated with neutral gauges`() {
        for (session in noIntakeSessions) {
            assertTrue(session.intakesDuring is IntakesDuringEffort.None)
            assertEquals(null, session.hydration.step(StepId.WATER_CEILING))
            val evaluation = (
                composer.evaluate(
                    emptyList(),
                    session.compositionTargets()
                ) as EngineResult.Success
                ).value
            val gauges = evaluation.gauges.associateBy { it.nutrient }
            assertEquals(0.0, gauges.getValue(Nutrient.CARBS).targetTotal)
            assertEquals(GaugeStatus.BY_THIRST, gauges.getValue(Nutrient.WATER).status)
            assertEquals(0.0, gauges.getValue(Nutrient.SODIUM).targetTotal)
            assertEquals(emptyList<WarningCode>(), evaluation.warnings)
        }
    }

    @Test
    fun `the proposal of a session without intakes is an empty plan`() {
        for (session in noIntakeSessions) {
            val proposal = composer.proposePlan(listOf(GEL, DRINK, WATER, CAPS), session.compositionTargets())
            check(proposal is EngineResult.Success) { "attendu un succès, obtenu $proposal" }
            assertEquals(emptyList<PlanLine>(), proposal.value.lines)
        }
    }

    @Test
    fun `a plan with a drink on a session without intakes is flagged above the ceiling, without exception`() {
        for (session in noIntakeSessions) {
            val evaluation = composer.evaluate(listOf(PlanLine(DRINK, 1.0)), session.compositionTargets())
            check(evaluation is EngineResult.Success) { "attendu un succès, obtenu $evaluation" }
            assertTrue(WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING in evaluation.value.warnings)
            val check = HydrationPlanChecker.check(session.hydration, 250.0, 100.0)
            assertTrue(check is EngineResult.Success)
        }
    }

    @Test
    fun `with intakes the water ceiling is the step value, unchanged`() {
        val fed = swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true)
        assertEquals(IntakesDuringEffort.Allowed, fed.intakesDuring)
        assertEquals(fed.hydration.step(StepId.WATER_CEILING), fed.hydration.waterCeilingMlPerHour())
        assertEquals(0.0, HydrationResult.NO_INTAKE_WATER_CEILING_ML_PER_HOUR)
    }
}

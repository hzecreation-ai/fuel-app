package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.domain.golden.GoldenMultisportResources
import app.fuel.domain.golden.GoldenParameters
import app.fuel.domain.golden.GoldenResources
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportEngine
import app.fuel.engine.multisport.MultisportLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Situer les erreurs du moteur sur leur segment (ticket 085-d1, revue de l'architecte du 085-d § 1) : test
 * d'équivalence sur les 11 cas `tri-invalid` du corpus v10 et sur des saisies fabriquées. L'union des erreurs situées est
 * exactement l'ensemble des erreurs de `MultisportEngine` ; ce que la relance ne retrouve dans aucun segment est
 * seulement ce que le moteur multisport ajoute lui-même (transitions, incohérence).
 */
class TriathlonErrorsTest {
    private val invalidCases by lazy {
        val text = GoldenResources.text(GoldenResources.MULTISPORT_CASES, GoldenResources.DIR_V10)
        GoldenResources.lines(text).map(GoldenMultisportResources::decode).filter { it.case.family == "tri-invalid" }
    }

    private fun engineErrors(request: MultisportRequest, parameters: EngineParameters): List<InputError> =
        (MultisportEngine(parameters).calculate(request.toInput()) as EngineResult.Invalid).errors

    private fun assertEquivalent(label: String, request: MultisportRequest, parameters: EngineParameters) {
        val errors = engineErrors(request, parameters)
        val located = TriathlonErrors.locate(request, errors, parameters)
        assertEquals("$label : union des erreurs situées", errors.toSet(), located.all)
        val relaunched = TriathlonErrors.relaunch(request, parameters)
        assertEquals(
            "$label : non situées = erreurs propres au multisport",
            errors.toSet() - relaunched,
            located.unlocated.toSet()
        )
        // Une erreur n'est jamais à deux endroits (segment et commune, ou commune et non située).
        assertTrue(label, located.shared.none { e -> located.byLeg.values.any { e in it } })
        assertTrue(label, located.unlocated.none { e -> e in located.shared || located.byLeg.values.any { e in it } })
    }

    @Test
    fun `the 11 tri-invalid cases of the v10 corpus are located without loss`() {
        assertEquals(11, invalidCases.size)
        invalidCases.forEach { line ->
            assertEquivalent(line.case.id, line.case.request, GoldenParameters.of(line.case.parameters))
        }
    }

    private val valid = MultisportRequest(
        swim = SessionRequest(Sport.SWIMMING, IntensityMode.LEVEL, durationMinutes = 32.0, level = IntensityLevel.RACE),
        t1Minutes = 4.0,
        bike = SessionRequest(
            Sport.CYCLING,
            IntensityMode.IF,
            durationMinutes = 75.0,
            ftpWatts = 230.0,
            intensityFactor = 0.85
        ),
        t2Minutes = 2.0,
        run = SessionRequest(Sport.RUNNING, IntensityMode.LEVEL, durationMinutes = 52.0, level = IntensityLevel.RACE),
        preset = TriathlonPreset.STANDARD,
        conditions = MultisportConditions(bodyMassKg = 70.0)
    )

    @Test
    fun `fabricated inputs are located without loss`() {
        val p = EngineParameters.DEFAULT
        val cases = mapOf(
            "vélo IF hors bornes" to valid.copy(bike = valid.bike.copy(intensityFactor = 2.5)),
            "course RPE hors bornes" to
                valid.copy(run = valid.run.copy(intensityMode = IntensityMode.RPE, rpe = 12, level = null)),
            "natation sans durée" to valid.copy(swim = valid.swim.copy(durationMinutes = null)),
            "durées nulles natation et course" to valid.copy(
                swim = valid.swim.copy(durationMinutes = 0.0),
                run = valid.run.copy(durationMinutes = 0.0)
            ),
            "T1 négative" to valid.copy(t1Minutes = -1.0),
            "poids absurde (tous les segments)" to valid.copy(conditions = valid.conditions.copy(bodyMassKg = 600.0)),
            "température absurde" to valid.copy(conditions = valid.conditions.copy(temperatureCelsius = 90.0)),
            "humidité absurde" to valid.copy(conditions = valid.conditions.copy(relativeHumidityPercent = 140.0)),
            "cumul" to valid.copy(
                bike = valid.bike.copy(intensityFactor = 3.0),
                t2Minutes = -3.0,
                conditions = valid.conditions.copy(temperatureCelsius = 90.0)
            )
        )
        cases.forEach { (label, request) -> assertEquivalent(label, request, p) }
    }

    @Test
    fun `a bike-only error is located on the bike, a shared one once`() {
        val p = EngineParameters.DEFAULT
        val bike = valid.copy(bike = valid.bike.copy(intensityFactor = 2.5))
        val located = TriathlonErrors.locate(bike, engineErrors(bike, p), p)
        assertEquals(listOf(MultisportLeg.BIKE), located.legs)
        assertTrue(located.shared.isEmpty())

        val hot = valid.copy(conditions = valid.conditions.copy(temperatureCelsius = 90.0))
        val shared = TriathlonErrors.locate(hot, engineErrors(hot, p), p)
        assertTrue(shared.legs.isEmpty())
        assertEquals(1, shared.shared.size)
        assertEquals(SessionField.TEMPERATURE, SessionForm.fieldOf(shared.shared.single()))
    }

    @Test
    fun `the calculator returns located errors only when the engine refuses`() {
        val calculator = MultisportCalculator()
        assertTrue(calculator.calculate(valid) is MultisportOutcome.Success)
        val invalid = calculator.calculate(valid.copy(bike = valid.bike.copy(intensityFactor = 2.5)))
        invalid as MultisportOutcome.Invalid
        assertEquals(invalid.errors.toSet(), invalid.located.all)
    }
}

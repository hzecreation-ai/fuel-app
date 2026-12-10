package app.fuel.feature.session

import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionOutcome
import app.fuel.domain.blocksAveragePowerWatts
import app.fuel.domain.toPrefill
import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.composition.Nutrient
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 096 : sans `joules`, le travail prévu d'une séance vélo Intervals.icu vient de la puissance moyenne déduite
 * des blocs, passée au moteur par `plannedWorkJoules` (moteur inchangé). Réponse Intervals.icu factice (`MockEngine`,
 * aucune vraie clé) : séance de référence du porteur « Endurance + Strides 60min », FTP 210 W, IF 0,76.
 */
class BlocksAveragePowerTest {
    // Mercredi 2 décembre 2026, 9 h à Paris.
    private val clock = Clock.fixed(Instant.parse("2026-12-02T08:00:00Z"), ZoneId.of("Europe/Paris"))
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0)

    /** Blocs : 69,33 % FTP en moyenne (≈ 145,6 W à 210 W), VI implicite 0,76 / 0,6933 = 1,10. */
    private val strides = """
        "workout_doc": {"duration": 3600, "steps": [
          {"duration": 600, "warmup": true, "ramp": true, "power": {"units": "%ftp", "start": 50, "end": 70}},
          {"duration": 1200, "power": {"units": "%ftp", "start": 70, "end": 80}},
          {"text": "Strides", "reps": 4, "steps": [
            {"duration": 30, "power": {"units": "%ftp", "value": 120}},
            {"duration": 60, "power": {"units": "%ftp", "value": 55}}
          ]},
          {"duration": 840, "power": {"units": "%ftp", "start": 70, "end": 80}},
          {"duration": 600, "cooldown": true, "ramp": true, "power": {"units": "%ftp", "start": 65, "end": 45}}
        ]}
    """.trimIndent()

    private val weekJson = """
        [
          {"id": 96000001, "name": "Endurance + Strides 60min", "category": "WORKOUT", "type": "VirtualRide",
           "start_date_local": "2026-12-03T18:00:00", "moving_time": 3600, "icu_intensity": 76.0, "icu_ftp": 210,
           $strides},
          {"id": 96000002, "name": "Endurance + Strides 60min (joules)", "category": "WORKOUT", "type": "VirtualRide",
           "start_date_local": "2026-12-04T18:00:00", "moving_time": 3600, "icu_intensity": 76.0, "icu_ftp": 210,
           "joules": 540000, $strides},
          {"id": 96000003, "name": "Endurance sans blocs", "category": "WORKOUT", "type": "VirtualRide",
           "start_date_local": "2026-12-05T18:00:00", "moving_time": 3600, "icu_intensity": 76.0, "icu_ftp": 210}
        ]
    """.trimIndent()

    private val workouts: List<PlannedWorkout> = runBlocking {
        val intervals = MockIntervals(clock) { json(weekJson) }
        intervals.connect()
        (intervals.source.week() as NetworkResult.Success).value
    }

    private fun workout(id: String) = workouts.single { it.id == id }

    private fun form(workout: PlannedWorkout): SessionForm = SessionForm.initial(profile, clock.instant(), clock.zone)
        .prefilled(workout.toPrefill(profile, clock.zone), profile, clock.instant(), clock.zone)

    private fun calculate(form: SessionForm): SessionCalculation {
        val outcome = SessionCalculator().calculate(requireNotNull(form.toRequest(profile)))
        return (outcome as SessionOutcome.Success).calculation
    }

    @Test
    fun `reference workout gives 26 g per hour from the blocks average power (CA1, CA2)`() {
        val form = form(workout("96000001"))
        val watts = requireNotNull(form.blocksAveragePowerWatts)
        assertEquals(145.6, watts, 0.1)
        // Travail prévu = FTP × moyenne pondérée des % × durée.
        assertEquals(210 * 249_600.0 / 3_600.0 / 100.0 * 3_600.0, form.plannedWorkJoules!!, 1.0)

        val calc = calculate(form)
        assertEquals(26.0, calc.carbs.values.targetGramsPerHour, 1.0)
        assertEquals(524.2, calc.carbs.step(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK)!!, 0.5)
        assertTrue(AssumptionCode.PLANNED_WORK_USED in calc.assumptions)
        assertFalse(AssumptionCode.DEFAULT_VARIABILITY_INDEX in calc.assumptions)
        // CA5 : l'IF reste celui d'Intervals.icu.
        assertEquals(0.76, calc.request.intensityFactor!!, 1e-9)
        assertEquals(watts, calc.request.blocksAveragePowerWatts!!, 0.0)
    }

    @Test
    fun `without blocks the current calculation applies (CA3)`() {
        val form = form(workout("96000003"))
        assertNull(form.blocksAveragePowerWatts)
        assertNull(form.plannedWorkJoules)
        val calc = calculate(form)
        assertTrue(AssumptionCode.DEFAULT_VARIABILITY_INDEX in calc.assumptions)
        assertNull(calc.request.blocksAveragePowerWatts)
        // NP 160 W, VI 1,0 : 575 kJ/h, cible plus haute que par les blocs.
        assertEquals(574.6, calc.carbs.step(StepId.WORK_PER_HOUR)!!, 0.5)
        assertTrue(
            calc.carbs.values.targetGramsPerHour > calculate(form(workout("96000001"))).carbs.values.targetGramsPerHour
        )
    }

    @Test
    fun `joules from Intervals take precedence over the blocks (CA4)`() {
        val form = form(workout("96000002"))
        assertEquals(540_000.0, form.plannedWorkJoules!!, 0.0)
        assertNull(form.blocksAveragePowerWatts)
        assertNull(calculate(form).request.blocksAveragePowerWatts)
    }

    @Test
    fun `profile without FTP gets neither planned work nor blocks power`() {
        val noFtp = profile.copy(ftpW = null)
        val prefill = workout("96000001").toPrefill(noFtp, clock.zone)
        assertNull(prefill.plannedWorkJoules)
        assertNull(prefill.blocksAveragePowerWatts)
    }

    @Test
    fun `changing the IF drops the deduced work like the Intervals joules (BUG-024)`() {
        val form = form(workout("96000001")).copy(intensityFactorText = "0,80")
        val request = requireNotNull(form.toRequest(profile))
        assertNull(request.plannedWorkJoules)
        assertNull(request.blocksAveragePowerWatts)
    }

    @Test
    fun `detail shows the blocks average power just before the work per hour`() {
        val steps = listOf(
            CalcStep(StepId.NORMALIZED_POWER, 159.6, StepUnit.WATTS),
            CalcStep(StepId.WORK_PER_HOUR_FROM_PLANNED_WORK, 524.2, StepUnit.KILOJOULES_PER_HOUR),
            CalcStep(StepId.CARB_SHARE, 0.66, StepUnit.RATIO)
        )
        val carbs = NutrientSteps(Nutrient.CARBS, steps)
        assertEquals(
            listOf(
                DetailRow.Engine(steps[0]),
                DetailRow.BlocksAveragePower(145.6),
                DetailRow.Engine(steps[1]),
                DetailRow.Engine(steps[2])
            ),
            ResultScreenModel.detailRows(carbs, 145.6)
        )
        assertEquals(steps.map(DetailRow::Engine), ResultScreenModel.detailRows(carbs, null))
        assertEquals(
            steps.map(DetailRow::Engine),
            ResultScreenModel.detailRows(NutrientSteps(Nutrient.WATER, steps), 145.6)
        )
    }
}

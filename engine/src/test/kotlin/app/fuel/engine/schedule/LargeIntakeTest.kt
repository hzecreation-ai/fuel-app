package app.fuel.engine.schedule

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import app.fuel.engine.session.WaterConditions
import app.fuel.engine.session.compositionTargets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Grosse prise d'un coup (ticket 119, CA1 et CA5) : `LARGE_INTAKE` levé par `IntakeScheduler.build`, donc à la
 * construction comme après `move`, `add`, `remove` ; repère de ligne `IntakeSchedule.largeIntake`. Seuils de la natation
 * = 60 g / 300 mL par arrêt + 10 % (66 g / 330 mL) ; vélo, course, trail : aucun seuil, jamais d'avertissement.
 */
class LargeIntakeTest {
    private val parameters = EngineParameters.DEFAULT
    private val swimming = parameters.scheduleFor(Sport.SWIMMING)
    private val gel = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)
    private val bar = FuelItem("bar", carbsGrams = 40.0, sodiumMg = 120.0)
    private val water = FuelItem("water", carbsGrams = 0.0, sodiumMg = 5.0, waterMl = 500.0)

    /** Favoris du corpus figé (`GoldenProducts`, recopiés : `:engine` ne voit pas les tests de `:app`). */
    private val favorites = listOf(
        gel,
        bar,
        FuelItem("carb-drink", carbsGrams = 30.0, sodiumMg = 300.0, waterMl = 500.0, fructoseRatio = 0.8),
        FuelItem("electrolytes", carbsGrams = 0.0, sodiumMg = 500.0, waterMl = 500.0),
        water,
        FuelItem("salt", carbsGrams = 0.0, sodiumMg = 250.0)
    )

    private fun build(
        lines: List<PlanLine>,
        minutes: Double,
        interval: Double? = null,
        params: ScheduleParameters = swimming
    ): Pair<IntakeScheduler, IntakeSchedule> {
        val scheduler = IntakeScheduler(params)
        val result = scheduler.schedule(lines, minutes, intervalMinutes = interval)
        check(result is EngineResult.Success) { "$result" }
        return scheduler to result.value
    }

    /** Plan proposé sur les favoris pour une eau libre avec ravitaillement, 70 kg, eau à 22 °C. */
    private fun proposed(minutes: Double, level: IntensityLevel, trainedGut: Boolean): List<PlanLine> {
        val input = SessionInput(
            Sport.SWIMMING,
            SessionIntensity.Perceived.Level(level),
            minutes,
            athlete = Athlete(bodyMassKg = 70.0, trainedGut = trainedGut),
            water = WaterConditions(WaterVenue.OPEN_WATER, 22.0),
            feedSupport = true
        )
        val session = (SessionEngine(parameters).calculate(input) as EngineResult.Success).value
        val proposal = PlanComposer(parameters.composition).proposePlan(favorites, session.compositionTargets())
        return (proposal as EngineResult.Success).value.lines
    }

    @Test
    fun `effective schedule thresholds - 66 g and 330 mL in swimming, none on land`() {
        assertEquals(66.0, swimming.largeIntakeCarbsGrams!!, 1e-9)
        assertEquals(330.0, swimming.largeIntakeWaterMl!!, 1e-9)
        for (sport in listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL)) {
            assertEquals(parameters.schedule, parameters.scheduleFor(sport))
            assertEquals(null, parameters.scheduleFor(sport).largeIntakeCarbsGrams)
        }
    }

    @Test
    fun `3 h race with a trained gut - warning at 35, 40 and 45 min, none at 20 and 30 min`() {
        val lines = proposed(180.0, IntensityLevel.RACE, trainedGut = true)
        for (interval in listOf(35.0, 40.0, 45.0)) {
            val (_, schedule) = build(lines, 180.0, interval)
            assertTrue(WarningCode.LARGE_INTAKE in schedule.warnings, "$interval min : ${schedule.intakes}")
            assertTrue(schedule.intakes.any { schedule.largeIntake(it) }, "$interval min")
        }
        for (interval in listOf(20.0, 30.0)) {
            val (_, schedule) = build(lines, 180.0, interval)
            assertFalse(WarningCode.LARGE_INTAKE in schedule.warnings, "$interval min : ${schedule.intakes}")
            assertTrue(schedule.intakes.none { schedule.largeIntake(it) }, "$interval min")
        }
    }

    @Test
    fun `3 h race without a trained gut at 45 min - no warning`() {
        val lines = proposed(180.0, IntensityLevel.RACE, trainedGut = false)
        val (_, schedule) = build(lines, 180.0, 45.0)
        assertFalse(WarningCode.LARGE_INTAKE in schedule.warnings, "${schedule.intakes}")
    }

    @Test
    fun `two 40 g intakes merged by move - warning, then gone after remove`() {
        val (scheduler, schedule) = build(listOf(PlanLine(bar, 2.0)), 180.0, 30.0)
        assertFalse(WarningCode.LARGE_INTAKE in schedule.warnings)
        assertEquals(2, schedule.intakes.size)
        val merged = (scheduler.move(schedule, 2, schedule.intakes[0].atMinutes) as EngineResult.Success).value
        assertEquals(1, merged.intakes.size)
        assertEquals(80.0, merged.intakes[0].carbsGrams, 1e-9)
        assertTrue(merged.largeIntake(merged.intakes[0]))
        // Variante du texte (appli) : glucides au-delà, eau non.
        assertTrue(merged.largeCarbsIntake(merged.intakes[0]))
        assertFalse(merged.largeWaterIntake(merged.intakes[0]))
        assertTrue(WarningCode.LARGE_INTAKE in merged.warnings)
        val removed = (scheduler.remove(merged, 1) as EngineResult.Success).value
        assertFalse(WarningCode.LARGE_INTAKE in removed.warnings)
    }

    @Test
    fun `water alone above 330 mL is a large intake, added by hand`() {
        val (scheduler, schedule) = build(listOf(PlanLine(gel, 2.0)), 180.0, 30.0)
        val first = schedule.intakes[0].atMinutes
        val added = (scheduler.add(schedule, first, listOf(PlanLine(water, 1.0))) as EngineResult.Success).value
        val intake = added.intakes.first { it.atMinutes == first }
        assertEquals(500.0, intake.waterMl, 1e-9)
        assertTrue(added.largeIntake(intake))
        assertTrue(added.largeWaterIntake(intake))
        assertFalse(added.largeCarbsIntake(intake))
        assertTrue(WarningCode.LARGE_INTAKE in added.warnings)
        // 330 mL pile, 66 g pile : pas au-delà du seuil.
        val limit = FuelItem("limit", carbsGrams = 66.0, waterMl = 330.0)
        val (_, exact) = build(listOf(PlanLine(limit, 1.0)), 180.0, 30.0)
        assertFalse(exact.largeIntake(exact.intakes[0]))
        assertFalse(WarningCode.LARGE_INTAKE in exact.warnings)
    }

    @Test
    fun `null thresholds - never, even for a huge intake`() {
        val land = parameters.scheduleFor(Sport.RUNNING)
        val (scheduler, schedule) = build(listOf(PlanLine(bar, 4.0)), 180.0, 30.0, land)
        val merged = (scheduler.move(schedule, 2, schedule.intakes[0].atMinutes) as EngineResult.Success).value
        assertTrue(merged.intakes.none { merged.largeIntake(it) })
        assertFalse(WarningCode.LARGE_INTAKE in merged.warnings)
    }
}

package app.fuel.engine.schedule

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Ticket 084-j (relecture PO du 084-g, Q2) : en natation, chaque prise est un arrêt ; une prise **sans glucides** (eau
 * plate, sel) déplacée hors de la fenêtre des arrêts (avant 45 min ou dans les 15 dernières minutes) est signalée
 * (`INTAKE_IN_NO_CARB_WINDOW`), comme une prise de glucides. Vélo, course, trail : inchangé (glucides seulement).
 */
class IntakeWindowTest {
    private val water = FuelItem("water", carbsGrams = 0.0, waterMl = 250.0)
    private val gel = FuelItem("gel", carbsGrams = 25.0)

    private fun scheduled(sport: Sport, lines: List<PlanLine>): Pair<IntakeScheduler, IntakeSchedule> {
        val scheduler = IntakeScheduler(EngineParameters.DEFAULT.scheduleFor(sport))
        val result = scheduler.schedule(lines, 180.0) as EngineResult.Success
        return scheduler to result.value
    }

    private fun moved(scheduler: IntakeScheduler, schedule: IntakeSchedule, minutes: Double): IntakeSchedule =
        (scheduler.move(schedule, 1, minutes) as EngineResult.Success).value

    @Test
    fun `swimming - plain water moved before 45 min or into the last 15 min is signalled`() {
        val (scheduler, schedule) = scheduled(Sport.SWIMMING, listOf(PlanLine(water, 4.0)))
        assertTrue(schedule.warnings.isEmpty())
        assertTrue(schedule.intakes.none { schedule.outsideIntakeWindow(it) })

        for (minutes in listOf(30.0, 170.0)) {
            val edited = moved(scheduler, schedule, minutes)
            val intake = edited.intakes.first { it.atMinutes == minutes }
            assertTrue(edited.outsideIntakeWindow(intake), "$minutes")
            assertEquals(listOf(WarningCode.INTAKE_IN_NO_CARB_WINDOW), edited.warnings, "$minutes")
        }
        // Bornes de la fenêtre comprises : 45 min et fin − 15 min.
        for (minutes in listOf(45.0, 165.0)) {
            val edited = moved(scheduler, schedule, minutes)
            assertTrue(edited.warnings.isEmpty(), "$minutes")
        }
    }

    @Test
    fun `cycling - plain water anywhere is never signalled, carbs in the first minutes still are`() {
        val (scheduler, schedule) = scheduled(Sport.CYCLING, listOf(PlanLine(water, 4.0)))
        val early = moved(scheduler, schedule, 5.0)
        assertFalse(early.outsideIntakeWindow(early.intakes.first()))
        assertTrue(early.warnings.isEmpty())

        val (gelScheduler, gels) = scheduled(Sport.CYCLING, listOf(PlanLine(gel, 3.0)))
        val earlyGel = moved(gelScheduler, gels, 5.0)
        assertTrue(earlyGel.outsideIntakeWindow(earlyGel.intakes.first()))
        assertEquals(listOf(WarningCode.INTAKE_IN_NO_CARB_WINDOW), earlyGel.warnings)
    }
}

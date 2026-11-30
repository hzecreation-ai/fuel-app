package app.fuel.feature.home

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 047, CA3 et CA4 : état « fait » / « en attente » des étapes « Ravito » et « Horaires ». */
class PlannedSessionStepsTest {
    private fun item(hasPlan: Boolean, hasSchedule: Boolean = false, outdated: Boolean = false) =
        plannedFixture(1).copy(hasPlan = hasPlan, hasSchedule = hasSchedule, scheduleOutdated = outdated)

    @Test
    fun `without a plan both steps are pending and Horaires is disabled`() {
        val none = item(hasPlan = false)
        assertEquals(StepState.PENDING, PlannedSessionSteps.plan(none))
        assertEquals(StepState.PENDING, PlannedSessionSteps.schedule(none))
        assertFalse(PlannedSessionSteps.scheduleEnabled(none))
    }

    @Test
    fun `a plan without intake times makes Ravito done and Horaires pending`() {
        val planOnly = item(hasPlan = true)
        assertEquals(StepState.DONE, PlannedSessionSteps.plan(planOnly))
        assertEquals(StepState.PENDING, PlannedSessionSteps.schedule(planOnly))
        assertTrue(PlannedSessionSteps.scheduleEnabled(planOnly))
    }

    @Test
    fun `a plan with saved intake times makes both steps done`() {
        val complete = item(hasPlan = true, hasSchedule = true)
        assertEquals(StepState.DONE, PlannedSessionSteps.plan(complete))
        assertEquals(StepState.DONE, PlannedSessionSteps.schedule(complete))
    }

    @Test
    fun `intake times to be recomputed are pending (ticket 023)`() {
        assertEquals(StepState.PENDING, PlannedSessionSteps.schedule(item(hasPlan = true, outdated = true)))
        // Cas défensif : même avec le drapeau « horaires », « à recalculer » l'emporte.
        assertEquals(
            StepState.PENDING,
            PlannedSessionSteps.schedule(item(hasPlan = true, hasSchedule = true, outdated = true))
        )
    }

    @Test
    fun `saved intake times without a plan are not done (emptied plan)`() {
        assertEquals(StepState.PENDING, PlannedSessionSteps.schedule(item(hasPlan = false, hasSchedule = true)))
    }

    @Test
    fun `Horaires is done exactly when the play icon of ticket 040 shows`() {
        val zone = ZoneId.of("Europe/Paris")
        val today = LocalDate.of(1970, 1, 1)
        for (hasPlan in listOf(false, true)) {
            for (hasSchedule in listOf(false, true)) {
                for (outdated in listOf(false, true)) {
                    val it = item(hasPlan, hasSchedule, outdated)
                    assertEquals(
                        "plan=$hasPlan horaires=$hasSchedule recalcul=$outdated",
                        PlannedSessionSteps.schedule(it) == StepState.DONE,
                        PlannedSessionStart.canStart(it, today, zone)
                    )
                }
            }
        }
    }
}

package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.domain.PlanItem
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.schedule.IntakeScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Logique pure du ticket 069 : compteur de l'intervalle (pas de 5 min) et condition « Horaires à recalculer ». */
class ScheduleIntervalStepsTest {
    // Ticket 112 : les bornes se lisent dans les réglages effectifs de l'échéancier (`scheduleFor(sport)`).
    private val bounds = IntervalSteps.bounds(EngineParameters.DEFAULT.scheduleFor(Sport.CYCLING))

    @Test
    fun `bounds follow the engine parameters`() {
        assertEquals(5..120, bounds)
        val custom = EngineParameters.DEFAULT.copy(
            schedule = EngineParameters.DEFAULT.schedule.copy(minIntervalMinutes = 7.5, maxIntervalMinutes = 60.5)
        )
        Sport.entries.filter { it.waterVenues.isEmpty() }.forEach {
            assertEquals(8..60, IntervalSteps.bounds(custom.scheduleFor(it)))
        }
        // Natation (ticket 084-c) : ses bornes 20–45 min, comprises dans les bornes communes.
        assertEquals(20..45, IntervalSteps.bounds(custom.scheduleFor(Sport.SWIMMING)))
    }

    @Test
    fun `a step moves by 5 minutes`() {
        assertEquals(15, IntervalSteps.previous(20, bounds))
        assertEquals(25, IntervalSteps.next(20, bounds))
    }

    @Test
    fun `a value off the grid goes to the neighbouring multiple of 5`() {
        assertEquals(15, IntervalSteps.previous(17, bounds))
        assertEquals(20, IntervalSteps.next(17, bounds))
        assertEquals(20, IntervalSteps.previous(21, bounds))
    }

    @Test
    fun `steps stay within the bounds`() {
        assertEquals(5, IntervalSteps.previous(5, bounds))
        assertEquals(5, IntervalSteps.previous(6, bounds))
        assertEquals(120, IntervalSteps.next(120, bounds))
        assertEquals(120, IntervalSteps.next(118, bounds))
        // Valeur hors bornes (saisie d'avant le compteur) : ramenée dans les bornes.
        assertEquals(120, IntervalSteps.previous(150, bounds))
        assertEquals(5, IntervalSteps.next(2, bounds))
    }

    private val session = SessionEntity(
        id = 1, sport = Sport.CYCLING, plannedStartAt = 0L, durationMin = 90, intensityMode = IntensityMode.RPE,
        status = SessionStatus.PLANNED, inputsJson = "{}", engineVersion = 1, paramsJson = "{}",
        targetCarbsGph = 60.0, targetCarbsTotalG = 90.0, targetWaterMlph = 0.0, targetSodiumMgph = 0.0,
        calcDetailsJson = "{}"
    )

    private fun state(intervalKnown: Boolean, hasSaved: Boolean, editable: Boolean = true): ScheduleUiState {
        val gel = PlanItem("p1", 1L, ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0), 3.0)
        val schedule = (
            IntakeScheduler().schedule(
                listOf(gel.line),
                90.0,
                emptyMap(),
                20.0
            ) as EngineResult.Success
            ).value
        return ScheduleUiState(
            loading = false,
            session = session.copy(intakeIntervalMin = if (intervalKnown) 20 else null),
            lines = listOf(gel),
            schedule = schedule,
            editable = editable,
            hasSaved = hasSaved,
            dirty = !hasSaved
        )
    }

    @Test
    fun `schedule is outdated only when earlier schedules were cleared by a plan change`() {
        assertTrue(state(intervalKnown = true, hasSaved = false).scheduleOutdated)
        // Premier calcul (aucun horaire encore enregistré) : rien à signaler.
        assertFalse(state(intervalKnown = false, hasSaved = false).scheduleOutdated)
        // Horaires enregistrés : à jour.
        assertFalse(state(intervalKnown = true, hasSaved = true).scheduleOutdated)
        // Séance démarrée : lecture seule, pas d'avertissement.
        assertFalse(state(intervalKnown = true, hasSaved = false, editable = false).scheduleOutdated)
    }
}

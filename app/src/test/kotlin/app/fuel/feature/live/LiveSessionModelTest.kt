package app.fuel.feature.live

import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures.intake
import app.fuel.testing.LiveFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Calculs de l'écran « Séance en cours » (ticket 015). Cibles de la séance : 60 g/h, 500 mL/h, 400 mg/h. */
class LiveSessionModelTest {
    private val min = 60_000L

    private fun bottles(): HydrationTrack = (
        HydrationRhythm().plan(
            listOf(PlanLine(FuelItem("b", 30.0, 200.0, 500.0), 2.0)),
            120.0,
            10.0
        ) as EngineResult.Success
        )
        .value

    @Test
    fun `countdown runs on session time and stops during a pause`() {
        val running = session(startedAt = 0)
        val gel = intake(1, 20)
        assertEquals(6 * min, LiveSessionModel.countdownMs(running, gel, 14 * min))
        assertFalse(LiveSessionModel.isDue(running, gel, 14 * min))
        assertTrue(LiveSessionModel.isDue(running, gel, 20 * min))
        // Notifiée : à faire maintenant, même si l'heure murale n'est pas atteinte (pause juste après).
        assertTrue(LiveSessionModel.isDue(running, gel.copy(status = IntakeStatus.FIRED), 0))
        val paused = session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 14 * min)
        assertEquals(6 * min, LiveSessionModel.countdownMs(paused, gel, 40 * min))
    }

    @Test
    fun `planned end accounts for pauses`() {
        val session = session(startedAt = 0, pausedTotalMs = 10 * min, durationMin = 120)
        assertEquals(130 * min, LiveSessionModel.plannedEndMs(session, 60 * min))
    }

    @Test
    fun `realized carbs come from taken intakes, compared with the target of the moment`() {
        val s = session(startedAt = 0)
        val intakes = listOf(
            intake(1, 20, IntakeStatus.TAKEN),
            intake(2, 40, IntakeStatus.TAKEN),
            intake(3, 60, IntakeStatus.SKIPPED),
            intake(4, 80, IntakeStatus.FIRED)
        )
        // À 1:00 : cible 60 g, réalisé 50 g ; tolérance d'une prise (20 min × 60 g/h = 20 g) ⇒ OK.
        val atHour = LiveSessionModel.progress(s, intakes, null, 60 * min).carbs
        assertEquals(50.0, atHour.realized, 1e-9)
        assertEquals(60.0, atHour.target, 1e-9)
        assertEquals(ProgressState.OK, atHour.state)
        // À 1:30 : cible 90 g, réalisé 50 g ⇒ en retard.
        assertEquals(ProgressState.BEHIND, LiveSessionModel.progress(s, intakes, null, 90 * min).carbs.state)
        // À 0:10 avec deux prises faites en avance : en avance.
        assertEquals(ProgressState.AHEAD, LiveSessionModel.progress(s, intakes, null, 10 * min).carbs.state)
    }

    @Test
    fun `drinks of the hydration track count pro rata of elapsed time`() {
        val s = session(startedAt = 0)
        val progress = LiveSessionModel.progress(s, emptyList(), bottles(), 60 * min)
        // 2 bidons de 500 mL sur 2 h : 500 mL bus à 1:00, 30 g de glucides et 200 mg de sodium.
        assertEquals(500.0, progress.water.realized, 1e-6)
        assertEquals(30.0, progress.carbs.realized, 1e-6)
        assertEquals(200.0, progress.sodium.realized, 1e-6)
        assertEquals(ProgressState.OK, progress.water.state)
    }

    @Test
    fun `target stops at the planned duration and a zero rate is always OK`() {
        val s = session(startedAt = 0, durationMin = 60)
        val late = LiveSessionModel.progress(s, emptyList(), null, 300 * min)
        assertEquals(60.0, late.carbs.target, 1e-9)
        val noSodium = s.copy(targetSodiumMgph = 0.0)
        assertEquals(
            ProgressState.OK,
            LiveSessionModel.progress(noSodium, emptyList(), bottles(), 30 * min).sodium.state
        )
    }

    @Test
    fun `without a drink plan water and drink-only sodium are by thirst, with no target nor state`() {
        val s = session(startedAt = 0)
        val gels = listOf(intake(1, 20, IntakeStatus.TAKEN))
        val progress = LiveSessionModel.progress(s, gels, null, 60 * min)
        assertEquals(ProgressState.BY_THIRST, progress.water.state)
        assertEquals(0.0, progress.water.target, 0.0)
        // Aucune prise n'apporte de sodium : il ne viendrait que de la boisson, à la soif.
        assertEquals(ProgressState.BY_THIRST, progress.sodium.state)
        // Une pastille de sel dans les prises : le sodium garde sa cible.
        val salted = gels + intake(2, 40).copy(sodiumMg = 300.0)
        assertEquals(ProgressState.BEHIND, LiveSessionModel.progress(s, salted, null, 60 * min).sodium.state)
        // Glucides : toujours comparés à leur cible.
        assertEquals(60.0, progress.carbs.target, 1e-9)
    }

    @Test
    fun `tolerance uses the interval given by the reminders source (M3)`() {
        val s = session(startedAt = 0, intervalMin = null)
        val taken = listOf(intake(1, 20, IntakeStatus.TAKEN))
        // À 1:00 : cible 60 g, réalisé 25 g. Intervalle 20 min (20 g de tolérance) ⇒ en retard ; 40 min ⇒ OK.
        assertEquals(
            ProgressState.BEHIND,
            LiveSessionModel.progress(s, taken, null, 60 * min, intervalMin = 20).carbs.state
        )
        assertEquals(
            ProgressState.OK,
            LiveSessionModel.progress(s, taken, null, 60 * min, intervalMin = 40).carbs.state
        )
    }

    @Test
    fun `missed intakes are counted for the do-not-catch-up line`() {
        val ui = LiveSessionUi(
            loading = false,
            session = session(),
            intakes = listOf(intake(1, 20, IntakeStatus.MISSED), intake(2, 40, IntakeStatus.MISSED), intake(3, 60))
        )
        assertEquals(2, ui.missed)
    }

    @Test
    fun `unanswered count excludes the intake currently shown`() {
        val ui = LiveSessionUi(
            loading = false,
            session = session(),
            intakes = listOf(intake(1, 20, IntakeStatus.FIRED), intake(2, 40, IntakeStatus.FIRED), intake(3, 60))
        )
        assertEquals(1L, ui.current?.id)
        assertEquals(1, ui.unanswered)
    }
}

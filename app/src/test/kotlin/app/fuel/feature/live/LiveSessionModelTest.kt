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
    fun `target stops at the planned duration and a zero rate is not planned (BUG-157)`() {
        val s = session(startedAt = 0, durationMin = 60)
        val late = LiveSessionModel.progress(s, emptyList(), null, 300 * min)
        assertEquals(60.0, late.carbs.target, 1e-9)
        val noSodium = s.copy(targetSodiumMgph = 0.0)
        assertEquals(
            ProgressState.NOT_PLANNED,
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

    /**
     * BUG-082 : sortie de 45 min avec 250 mL d'eau au plan (paramètres par défaut, version 6) : l'eau a sa cible et son
     * état, plus « À la soif ».
     */
    @Test
    fun `short session with a drink in the plan is not by thirst`() {
        val s = session(startedAt = 0, durationMin = 45)
        val water = FuelItem("w", 0.0, 0.0, 750.0)
        val result = HydrationRhythm().plan(listOf(PlanLine(water, 1.0 / 3.0)), 45.0, 10.0)
        val track = (result as EngineResult.Success).value
        assertTrue(track.planned)
        val progress = LiveSessionModel.progress(s, emptyList(), track, 30 * min)
        assertEquals(250.0 * 30.0 / 45.0, progress.water.realized, 1e-6)
        assertTrue(progress.water.target > 0.0)
        assertTrue(progress.water.state != ProgressState.BY_THIRST)
        assertTrue(progress.sodium.state != ProgressState.BY_THIRST)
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

    // BUG-156 : au démarrage, ni « OK » ni barre remplie tant que la cible cumulée ne se lit pas.

    @Test
    fun `BUG-156 CA1 CA2 - at 0 00 and 0 09 every cumul is not yet, with an empty bar`() {
        val s = session(startedAt = 0)
        for (now in listOf(0L, 9_000L, 30_000L)) {
            val progress = LiveSessionModel.progress(s, emptyList(), bottles(), now)
            for (value in listOf(progress.carbs, progress.water, progress.sodium)) {
                assertEquals("à $now ms", ProgressState.NOT_YET, value.state)
                assertEquals("à $now ms", 0f, value.barLevel, 0f)
            }
        }
    }

    @Test
    fun `BUG-156 CA2 - each cumul leaves the neutral state once its target reaches the display step`() {
        val s = session(startedAt = 0)
        // 60 g/h : 1 g à 1:00. 500 mL/h : 10 mL à 1:12. 400 mg/h : 10 mg à 1:30. À 1:10, seuls les glucides.
        val atMinute = LiveSessionModel.progress(s, emptyList(), bottles(), 70_000L)
        assertEquals(ProgressState.OK, atMinute.carbs.state)
        assertEquals(ProgressState.NOT_YET, atMinute.water.state)
        assertEquals(ProgressState.NOT_YET, atMinute.sodium.state)
        val later = LiveSessionModel.progress(s, emptyList(), bottles(), 100_000L)
        assertEquals(ProgressState.OK, later.water.state)
        assertEquals(ProgressState.OK, later.sodium.state)
        // Barre = réalisé / cible affichés : « 14 / 14 mL » à 1:40 (bidons bus au prorata) ⇒ pleine.
        assertEquals(1f, later.water.barLevel, 0f)
    }

    @Test
    fun `BUG-156 - a real intake taken in the first seconds is shown, never hidden as not yet`() {
        val s = session(startedAt = 0)
        val early = listOf(intake(1, 0, IntakeStatus.TAKEN))
        val carbs = LiveSessionModel.progress(s, early, null, 9_000L).carbs
        assertEquals(ProgressState.AHEAD, carbs.state)
        assertEquals(1f, carbs.barLevel, 0f)
    }

    @Test
    fun `BUG-156 CA3 - bar level is realized over target as displayed, within 0 and 1`() {
        assertEquals(0f, LiveSessionModel.barLevel(0.0, 0.0), 0f)
        assertEquals(0f, LiveSessionModel.barLevel(0.0, 50.0), 0f)
        assertEquals(0.5f, LiveSessionModel.barLevel(25.0, 50.0), 1e-6f)
        assertEquals(0.75f, LiveSessionModel.barLevel(45.0, 60.0), 1e-6f)
        assertEquals(1f, LiveSessionModel.barLevel(60.0, 60.0), 0f)
        assertEquals(1f, LiveSessionModel.barLevel(90.0, 60.0), 0f)
        // Valeurs affichées : « 0 / 1 g » ⇒ vide ; « 1 / 3 g » ⇒ un tiers.
        assertEquals(0f, LiveSessionModel.barLevel(0.4, 1.2), 0f)
        assertEquals(1f / 3f, LiveSessionModel.barLevel(1.4, 2.6), 1e-6f)
        // Bornes : rien de négatif ni d'invalide ; nutriment sans cible : pleine dès qu'il y a quelque chose.
        assertEquals(0f, LiveSessionModel.barLevel(-3.0, 10.0), 0f)
        assertEquals(0f, LiveSessionModel.barLevel(Double.NaN, 10.0), 0f)
        assertEquals(0f, LiveSessionModel.barLevel(10.0, Double.NaN), 0f)
        assertEquals(1f, LiveSessionModel.barLevel(5.0, 0.0), 0f)
        // État neutre ou « à la soif » : barre vide, quelle que soit la valeur.
        assertEquals(0f, NutrientProgress(5.0, 10.0, ProgressState.NOT_YET).barLevel, 0f)
        assertEquals(0f, NutrientProgress(5.0, 0.0, ProgressState.BY_THIRST).barLevel, 0f)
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

    // Ticket 037 : carte « À prendre » et compte à rebours négatif.

    @Test
    fun `overdue time is formatted with a minus sign, h-mm-ss beyond one hour`() {
        assertEquals("−0:00", LiveSessionModel.formatOverdue(0))
        assertEquals("−0:45", LiveSessionModel.formatOverdue(45_999))
        assertEquals("−2:10", LiveSessionModel.formatOverdue(130_000))
        assertEquals("−59:59", LiveSessionModel.formatOverdue(3_599_999))
        assertEquals("−1:02:03", LiveSessionModel.formatOverdue(3_723_000))
        // Jamais de « −−» : une durée négative compte pour zéro.
        assertEquals("−0:00", LiveSessionModel.formatOverdue(-5_000))
    }

    @Test
    fun `overdue time counts from the planned time and is frozen during a pause`() {
        val gel = intake(1, 20, IntakeStatus.FIRED)
        val running = session(startedAt = 0)
        assertEquals(0L, LiveSessionModel.overdueMs(running, gel, 19 * min))
        assertEquals(130_000L, LiveSessionModel.overdueMs(running, gel, 22 * min + 10_000))
        // Pause à 22:10 : l'écart reste figé à −2:10, quelle que soit l'heure murale.
        val paused = session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 22 * min + 10_000)
        assertEquals(130_000L, LiveSessionModel.overdueMs(paused, gel, 40 * min))
        // Reprise après 10 min de pause : l'écart repart de −2:10.
        val resumed = session(startedAt = 0, pausedTotalMs = 10 * min)
        assertEquals(131_000L, LiveSessionModel.overdueMs(resumed, gel, 32 * min + 11_000))
    }

    @Test
    fun `card switches to due when the intake is notified and back once answered or undone`() {
        val now = 21 * min
        fun ui(status: IntakeStatus, sessionStatus: SessionStatus = SessionStatus.RUNNING) = LiveSessionUi(
            loading = false,
            session = session(
                status = sessionStatus,
                startedAt = 0,
                pausedAt = if (sessionStatus ==
                    SessionStatus.PAUSED
                ) {
                    now
                } else {
                    null
                }
            ),
            intakes = listOf(intake(1, 20, status), intake(2, 40))
        )
        assertEquals(IntakeCardState.DUE, ui(IntakeStatus.FIRED).cardState(now))
        // Pris ou Sauté (écran, notification, montre) : retour à « Prochaine prise dans … ».
        assertEquals(IntakeCardState.UPCOMING, ui(IntakeStatus.TAKEN).cardState(now))
        assertEquals(IntakeCardState.UPCOMING, ui(IntakeStatus.SKIPPED).cardState(now))
        // « Annuler » remet la prise FIRED : la carte redevient « À prendre ».
        assertEquals(IntakeCardState.DUE, ui(IntakeStatus.FIRED).cardState(now))
        // En pause, une prise sans réponse reste à prendre (écart figé) ; sinon les rappels sont suspendus.
        assertEquals(IntakeCardState.DUE, ui(IntakeStatus.FIRED, SessionStatus.PAUSED).cardState(now))
        assertEquals(IntakeCardState.SUSPENDED, ui(IntakeStatus.TAKEN, SessionStatus.PAUSED).cardState(now))
        val noMore =
            LiveSessionUi(
                loading = false,
                session = session(startedAt = 0),
                intakes = listOf(intake(1, 20, IntakeStatus.TAKEN))
            )
        assertEquals(IntakeCardState.NONE, noMore.cardState(now))
    }

    @Test
    fun `several unanswered intakes show the oldest one and count the others, missed ones are not waiting`() {
        val ui = LiveSessionUi(
            loading = false,
            session = session(startedAt = 0),
            intakes = listOf(
                intake(1, 20, IntakeStatus.MISSED),
                intake(3, 60, IntakeStatus.FIRED),
                intake(2, 40, IntakeStatus.FIRED),
                intake(4, 80, IntakeStatus.FIRED),
                intake(5, 100)
            )
        )
        assertEquals(2L, ui.current?.id)
        assertEquals(2, ui.unanswered)
        assertEquals(IntakeCardState.DUE, ui.cardState(61 * min))
        assertEquals(
            "−21:00",
            LiveSessionModel.formatOverdue(
                LiveSessionModel.overdueMs(
                    ui.session!!,
                    ui.current!!,
                    61 * min
                )
            )
        )
    }

    // Ticket 037, revue et QA : cas limites.

    private fun overdue(ui: LiveSessionUi, nowMs: Long): String =
        LiveSessionModel.formatOverdue(LiveSessionModel.overdueMs(ui.session!!, ui.current!!, nowMs))

    private fun LiveSessionUi.withStatus(id: Long, status: IntakeStatus) =
        copy(intakes = intakes.map { if (it.id == id) it.copy(status = status) else it })

    @Test
    fun `intake notified right before a pause is due with a frozen gap of zero`() {
        // Alarme reçue à 20:00, pause à 20:00 : « À prendre », « −0:00 » figé quelle que soit l'heure murale.
        val ui = LiveSessionUi(
            loading = false,
            session = session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 20 * min),
            intakes = listOf(intake(1, 20, IntakeStatus.FIRED), intake(2, 40))
        )
        assertEquals(IntakeCardState.DUE, ui.cardState(45 * min))
        assertEquals("−0:00", overdue(ui, 45 * min))
        // Notifiée avant l'heure prévue (fenêtre d'alarme, horloge) puis pause : « −0:00 », jamais un écart négatif.
        val early = ui.copy(session = session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 19 * min))
        assertEquals(IntakeCardState.DUE, early.cardState(45 * min))
        assertEquals("−0:00", overdue(early, 45 * min))
    }

    @Test
    fun `pending intake whose time has passed without notification is due, even in pause`() {
        val running = LiveSessionUi(
            loading = false,
            session = session(startedAt = 0),
            intakes = listOf(intake(1, 20), intake(2, 40))
        )
        assertEquals(IntakeCardState.UPCOMING, running.cardState(20 * min - 1))
        assertEquals(IntakeCardState.DUE, running.cardState(20 * min))
        assertEquals(0, running.unanswered)
        assertEquals("−3:00", overdue(running, 23 * min))
        val paused = running.copy(session = session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 21 * min))
        assertEquals(IntakeCardState.DUE, paused.cardState(50 * min))
        assertEquals("−1:00", overdue(paused, 50 * min))
        // Pause avant l'heure : « Rappels suspendus », pas « À prendre ».
        val pausedBefore =
            running.copy(session = session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 19 * min))
        assertEquals(IntakeCardState.SUSPENDED, pausedBefore.cardState(50 * min))
    }

    @Test
    fun `two unanswered intakes, taking the oldest shows the next one still due`() {
        val now = 41 * min
        val before = LiveSessionUi(
            loading = false,
            session = session(startedAt = 0),
            intakes = listOf(intake(1, 20, IntakeStatus.FIRED), intake(2, 40, IntakeStatus.FIRED), intake(3, 60))
        )
        assertEquals(1L, before.current?.id)
        assertEquals(1, before.unanswered)
        assertEquals("−21:00", overdue(before, now))
        val after = before.withStatus(1, IntakeStatus.TAKEN)
        assertEquals(2L, after.current?.id)
        assertEquals(0, after.unanswered)
        assertEquals(IntakeCardState.DUE, after.cardState(now))
        assertEquals("−1:00", overdue(after, now))
        // Puis Sauté sur la seconde : retour à l'attente de la 3e.
        assertEquals(IntakeCardState.UPCOMING, after.withStatus(2, IntakeStatus.SKIPPED).cardState(now))
        // Annuler sur la plus ancienne : elle redevient la carte, la seconde repasse en « +1 en attente ».
        val undone = after.withStatus(1, IntakeStatus.FIRED)
        assertEquals(1L, undone.current?.id)
        assertEquals(1, undone.unanswered)
    }

    @Test
    fun `delay beyond one hour switches to h-mm-ss, pauses excluded`() {
        // Prévue à 0:20, 1:40 d'heure murale dont 15 min de pause terminée ⇒ 1:25 de séance ⇒ −1:05:00.
        val ui = LiveSessionUi(
            loading = false,
            session = session(startedAt = 0, pausedTotalMs = 15 * min),
            intakes = listOf(intake(1, 20, IntakeStatus.FIRED))
        )
        assertEquals("−1:05:00", overdue(ui, 100 * min))
        assertEquals("−10:00:00", LiveSessionModel.formatOverdue(10 * 3_600_000L))
    }

    @Test
    fun `wall clock before the start never yields a negative gap, no session means no card`() {
        val ui = LiveSessionUi(
            loading = false,
            session = session(startedAt = 60 * min),
            intakes = listOf(intake(1, 20, IntakeStatus.FIRED))
        )
        assertEquals("−0:00", overdue(ui, 0))
        assertEquals(IntakeCardState.NONE, LiveSessionUi(loading = false).cardState(0))
    }

    /**
     * BUG-157 : séance courte ou facile, glucides à 0 g/h (matrice du moteur). Toute la séance : « Pas prévu », ni
     * « OK » ni barre ; un gel pris quand même ne remplit pas la barre et ne juge rien (prescrire, pas contrôler).
     */
    @Test
    fun `BUG-157 - a nutrient without rate is not planned for the whole session, with or without an intake`() {
        val s = session(startedAt = 0, durationMin = 30).copy(targetCarbsGph = 0.0)
        for (minute in listOf(0, 9, 15, 30, 90)) {
            val carbs = LiveSessionModel.progress(s, emptyList(), bottles(), minute * min).carbs
            assertEquals("à $minute min", ProgressState.NOT_PLANNED, carbs.state)
            assertEquals(0f, carbs.barLevel, 0f)
        }
        val gel = listOf(intake(1, 10, IntakeStatus.TAKEN))
        val taken = LiveSessionModel.progress(s, gel, null, 20 * min).carbs
        assertEquals(ProgressState.NOT_PLANNED, taken.state)
        assertEquals(25.0, taken.realized, 1e-9)
        assertEquals(0f, taken.barLevel, 0f)
        // Les autres nutriments gardent leur cible : seul le débit nul est concerné.
        assertTrue(
            LiveSessionModel.progress(s, emptyList(), bottles(), 20 * min).water.state != ProgressState.NOT_PLANNED
        )
    }

    @Test
    fun `BUG-157 - a negative or invalid rate is not planned either`() {
        val base = session(startedAt = 0)
        for (rate in listOf(-10.0, Double.NaN)) {
            val s = base.copy(targetCarbsGph = rate)
            assertEquals(
                ProgressState.NOT_PLANNED,
                LiveSessionModel.progress(s, emptyList(), null, 60 * min).carbs.state
            )
        }
    }
}

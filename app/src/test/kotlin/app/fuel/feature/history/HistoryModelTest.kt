package app.fuel.feature.history

import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.testing.LiveFixtures
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 016 : prévu vs réalisé (HIS-1 CA2, HIS-3 CA2), périodes du filtre, formulaire de ressenti. */
class HistoryModelTest {
    private val min = 60_000L

    /** Séance de 2 h terminée après 1 h 30 de mouvement (10 min de pause). */
    private fun done(status: SessionStatus = SessionStatus.DONE): SessionEntity = LiveFixtures.session(
        status = status,
        startedAt = 0,
        durationMin = 120
    ).copy(endedAt = 100 * min, pausedTotalMs = 10 * min)

    private fun details(
        session: SessionEntity,
        intakes: List<ScheduledIntakeEntity>,
        feedback: FeedbackEntity? = null
    ) = SessionDetails(session, emptyList(), intakes, feedback)

    /** Piste hydratation prévue : 1 000 mL, 40 g de glucides et 600 mg de sodium sur la séance. */
    private fun track(planned: Boolean = true) = HydrationTrack(
        durationMinutes = 120.0,
        rhythmMinutes = 10.0,
        planned = planned,
        shortSession = !planned,
        drinks = emptyList(),
        totalMl = 1_000.0,
        mlPerHour = 500.0,
        sipMl = 83.0,
        carbsGrams = 40.0,
        sodiumMg = 600.0,
        sipTimes = emptyList(),
        containers = emptyList(),
        engineVersion = 3
    )

    private val intakes = listOf(
        LiveFixtures.intake(1, 20, IntakeStatus.TAKEN, carbs = 25.0).copy(sodiumMg = 100.0),
        // Prise mixte : ses totaux comptent en entier, quel que soit `sessionItemId` (note du ticket 014).
        LiveFixtures.intake(2, 40, IntakeStatus.TAKEN, carbs = 45.0).copy(sessionItemId = 9, waterMl = 150.0),
        LiveFixtures.intake(3, 60, IntakeStatus.SKIPPED, carbs = 25.0),
        LiveFixtures.intake(4, 80, IntakeStatus.MISSED, carbs = 25.0).copy(sodiumMg = 100.0)
    )

    @Test
    fun `actual duration excludes pauses, planned duration without start or end`() {
        assertEquals(90.0, HistoryModel.actualMinutes(done()), 1e-9)
        assertEquals(120.0, HistoryModel.actualMinutes(done().copy(endedAt = null)), 1e-9)
        assertEquals(0.0, HistoryModel.actualMinutes(done().copy(endedAt = 5 * min)), 1e-9)
    }

    @Test
    fun `realized is the sum of taken lines plus the drink estimated over the actual duration`() {
        val record = HistoryModel.recordOf(details(done(), intakes), track())

        // Prévu : toutes les prises + toute la boisson prévue.
        assertEquals(25.0 + 45 + 25 + 25 + 40, record.carbs.planned, 1e-9)
        assertEquals(150.0 + 1_000, record.water.planned, 1e-9)
        assertEquals(200.0 + 600, record.sodium.planned, 1e-9)
        // Réalisé déclaratif : prises « Pris » seulement.
        assertEquals(70.0, record.carbs.taken, 1e-9)
        assertEquals(150.0, record.water.taken, 1e-9)
        assertEquals(100.0, record.sodium.taken, 1e-9)
        // Boisson estimée au rythme prévu : 90 min sur 120 = 3/4.
        assertEquals(30.0, record.carbs.estimatedDrink, 1e-9)
        assertEquals(750.0, record.water.estimatedDrink, 1e-9)
        assertEquals(450.0, record.sodium.estimatedDrink, 1e-9)
        assertEquals(100.0, record.carbs.realized, 1e-9)
        assertEquals(2, record.takenCount)
        assertTrue(record.drinkPlanned)
        assertFalse(record.water.byThirst)
        // 100 g en 1 h 30.
        assertEquals(100.0 / 1.5, record.realizedCarbsPerHour!!, 1e-9)
    }

    @Test
    fun `the drink estimate never exceeds the planned drink when the session ran longer`() {
        val longer = done().copy(endedAt = 200 * min, pausedTotalMs = 0)
        val record = HistoryModel.recordOf(details(longer, emptyList()), track())
        assertEquals(1_000.0, record.water.estimatedDrink, 1e-9)
    }

    @Test
    fun `without a drink plan water and sodium are by thirst and nothing is estimated`() {
        val eatOnly = listOf(LiveFixtures.intake(1, 20, IntakeStatus.TAKEN, carbs = 25.0))
        val record = HistoryModel.recordOf(details(done(), eatOnly), track(planned = false))

        assertTrue(record.water.byThirst)
        assertTrue(record.sodium.byThirst)
        assertFalse(record.carbs.byThirst)
        assertFalse(record.drinkPlanned)
        assertEquals(0.0, record.water.estimatedDrink, 0.0)
        assertEquals(25.0, record.carbs.realized, 1e-9)
    }

    /** BUG-082 : sortie de 45 min avec 250 mL d'eau au plan (version 6) : eau prévue et estimée, plus « À la soif ». */
    @Test
    fun `short session with a drink in the plan is not by thirst`() {
        val short = LiveFixtures.session(status = SessionStatus.DONE, startedAt = 0, durationMin = 45)
            .copy(endedAt = 45 * min)
        val water = FuelItem("w", 0.0, 0.0, 750.0)
        val result = HydrationRhythm().plan(listOf(PlanLine(water, 1.0 / 3.0)), 45.0, 10.0)
        val record = HistoryModel.recordOf(details(short, emptyList()), (result as EngineResult.Success).value)
        assertFalse(record.water.byThirst)
        assertFalse(record.sodium.byThirst)
        assertTrue(record.drinkPlanned)
        assertEquals(250.0, record.water.planned, 1e-9)
        assertEquals(250.0, record.water.estimatedDrink, 1e-9)
    }

    @Test
    fun `sodium brought by a tablet is not by thirst even without a drink plan`() {
        val tablet = listOf(LiveFixtures.intake(1, 20, IntakeStatus.TAKEN, carbs = 0.0).copy(sodiumMg = 250.0))
        val record = HistoryModel.recordOf(details(done(), tablet), null)
        assertTrue(record.water.byThirst)
        assertFalse(record.sodium.byThirst)
        assertEquals(250.0, record.sodium.realized, 1e-9)
    }

    @Test
    fun `a planned session never started has no realized value and is not correctable`() {
        val planned = LiveFixtures.session(status = SessionStatus.PLANNED, startedAt = null)
        val record = HistoryModel.recordOf(details(planned, intakes), track())

        assertEquals(RecordKind.NOT_STARTED, record.kind)
        assertFalse(record.correctable)
        assertEquals(0.0, record.water.estimatedDrink, 0.0)
        // Les statuts des prises ne comptent pas tant que la séance n'est pas enregistrée comme faite.
        assertEquals(0.0, record.carbs.realized, 0.0)
        assertEquals(120.0, record.actualMinutes, 1e-9)
    }

    @Test
    fun `an interrupted session ended at restore time is capped to its planned duration, without a rate (BUG-038)`() {
        val restoredLater = done(SessionStatus.ABANDONED).copy(endedAt = 2 * 24 * 60 * min)
        val record = HistoryModel.recordOf(details(restoredLater, intakes), track())

        assertEquals(120.0, record.actualMinutes, 1e-9)
        assertEquals(1_000.0, record.water.estimatedDrink, 1e-9)
        assertNull(record.realizedCarbsPerHour)
        // Une séance terminée normalement garde sa vraie durée, même au-delà du prévu.
        assertEquals(200.0, HistoryModel.actualMinutes(done().copy(endedAt = 200 * min, pausedTotalMs = 0)), 1e-9)
    }

    @Test
    fun `a session in progress is neither not started, correctable nor deletable (BUG-039)`() {
        listOf(SessionStatus.RUNNING, SessionStatus.PAUSED).forEach { status ->
            val record = HistoryModel.recordOf(details(done(status).copy(endedAt = null), intakes), track())
            assertEquals(RecordKind.IN_PROGRESS, record.kind)
            assertFalse(record.correctable)
            assertFalse(record.deletable)
            assertNull(record.realizedCarbsPerHour)
            // Prises déjà « Pris » comptées, pas d'estimation de boisson avant la fin.
            assertEquals(70.0, record.carbs.realized, 1e-9)
        }
        assertTrue(HistoryModel.recordOf(details(done(), intakes), null).deletable)
    }

    @Test
    fun `an interrupted session is correctable and keeps its feedback`() {
        val feedback = FeedbackEntity(1, 4, 2, 1, null, setOf(Symptom.CRAMPS), createdAt = 0)
        val record = HistoryModel.recordOf(details(done(SessionStatus.ABANDONED), intakes, feedback), null)
        assertEquals(RecordKind.ABANDONED, record.kind)
        assertTrue(record.correctable)
        assertEquals(feedback, record.feedback)
    }

    @Test
    fun `a session without any plan says so`() {
        val record = HistoryModel.recordOf(details(done(), emptyList()), null)
        assertFalse(record.hasPlan)
        assertEquals(0.0, record.carbs.planned, 0.0)
    }

    @Test
    fun `periods start at midnight in the phone time zone, today included`() {
        val zone = ZoneId.of("Europe/Paris")
        // Dimanche 29/11/2026 15:00 à Paris.
        val clock = Clock.fixed(Instant.parse("2026-11-29T14:00:00Z"), zone)
        fun start(day: String) = Instant.parse(day).toEpochMilli()

        assertEquals(start("2026-11-22T23:00:00Z"), HistoryPeriod.WEEK.fromMs(clock))
        assertEquals(start("2026-10-30T23:00:00Z"), HistoryPeriod.MONTH.fromMs(clock))
        assertEquals(start("2026-08-29T22:00:00Z"), HistoryPeriod.QUARTER.fromMs(clock))
        assertEquals(start("2025-11-29T23:00:00Z"), HistoryPeriod.YEAR.fromMs(clock))
        assertEquals(0L, HistoryPeriod.ALL.fromMs(clock))
    }

    /** Ticket 099 CA1 : au moins une information (réponse, symptôme ou note) suffit ; rien ⇒ pas d'enregistrement. */
    @Test
    fun `feedback needs at least one piece of information`() {
        assertFalse(FeedbackForm().canSave)
        assertNull(FeedbackForm().toEntity(1, 0))
        // Une seule réponse suffit, quelle que soit la question.
        assertTrue(FeedbackForm(effort = 3).canSave)
        assertTrue(FeedbackForm(form = 1).canSave)
        assertTrue(FeedbackForm(digestion = 4).canSave)
        assertTrue(FeedbackForm(symptoms = setOf(Symptom.CRAMPS)).canSave)
        assertTrue(FeedbackForm(comment = "Gel trop sucré").canSave)
        assertTrue(FeedbackForm(effort = 1, form = 5, digestion = 4).canSave)
        // Une note blanche n'est pas une information.
        assertFalse(FeedbackForm(comment = "   ").canSave)
        // Bornes de chaque échelle (effort et forme 1–5, digestion 1–4) : hors échelle, ce n'est pas une réponse.
        assertFalse(FeedbackForm(effort = 6).canSave)
        assertFalse(FeedbackForm(form = 0).canSave)
        assertFalse(FeedbackForm(digestion = 5).canSave)
        val tooLong = FeedbackForm(effort = 3, form = 3, digestion = 1, comment = "x".repeat(501))
        assertFalse(tooLong.canSave)
        // Une ancienne note de digestion seule n'est pas une saisie.
        assertFalse(FeedbackForm(legacyDigestiveComfort = 4).canSave)
    }

    /** Ticket 099 CA2 : les questions sans réponse s'enregistrent vides, aucune valeur inventée. */
    @Test
    fun `a partial feedback is saved with empty answers`() {
        assertEquals(
            FeedbackEntity(7, effort = 4, createdAt = 5),
            FeedbackForm(effort = 4).toEntity(7, 5)
        )
        assertEquals(
            FeedbackEntity(7, symptoms = setOf(Symptom.NAUSEA), createdAt = 5),
            FeedbackForm(symptoms = setOf(Symptom.NAUSEA)).toEntity(7, 5)
        )
        assertEquals(
            FeedbackEntity(7, comment = "Chaud", createdAt = 5),
            FeedbackForm(comment = " Chaud ").toEntity(7, 5)
        )
        // Une valeur hors échelle (restauration abîmée) n'est jamais écrite.
        assertEquals(
            FeedbackEntity(7, form = 2, createdAt = 5),
            FeedbackForm(effort = 9, form = 2, digestion = 0).toEntity(7, 5)
        )
    }

    @Test
    fun `answers outside a scale are not kept`() {
        val form = FeedbackForm()
            .with(FeedbackScale.EFFORT, 4)
            .with(FeedbackScale.FORM, 2)
            .with(FeedbackScale.DIGESTION, 3)
        assertEquals(FeedbackForm(effort = 4, form = 2, digestion = 3), form)
        assertNull(form.with(FeedbackScale.DIGESTION, 5).digestion)
        assertNull(form.with(FeedbackScale.EFFORT, 0).effort)
        assertEquals(4, form.valueOf(FeedbackScale.EFFORT))
        assertEquals(2, form.valueOf(FeedbackScale.FORM))
        assertEquals(3, form.valueOf(FeedbackScale.DIGESTION))
    }

    @Test
    fun `feedback entity trims the comment and keeps the creation date`() {
        val form = FeedbackForm(effort = 4, form = 2, digestion = 1, comment = "  ")
            .toggle(Symptom.NAUSEA)
            .toggle(Symptom.BLOATING)
            .toggle(Symptom.NAUSEA)
        val entity = form.toEntity(sessionId = 7, createdAt = 123)!!
        assertEquals(
            FeedbackEntity(7, effort = 4, form = 2, digestion = 1, symptoms = setOf(Symptom.BLOATING), createdAt = 123),
            entity
        )
        assertEquals("Gel trop sucré", form.copy(comment = " Gel trop sucré ").toEntity(7, 0)!!.comment)
    }

    @Test
    fun `form is prefilled from a saved feedback, empty otherwise`() {
        val saved = FeedbackEntity(7, 3, 5, 4, null, setOf(Symptom.URGENCY), comment = "RAS", createdAt = 1)
        assertEquals(FeedbackForm(3, 5, 4, null, setOf(Symptom.URGENCY), "RAS"), FeedbackForm.of(saved))
        assertEquals(FeedbackForm(), FeedbackForm.of(null))
        // Valeur hors échelle (import abîmé) : à choisir de nouveau.
        assertNull(FeedbackForm.of(saved.copy(effort = 9)).effort)
        assertNull(FeedbackForm.of(saved.copy(digestion = 5)).digestion)
    }

    /** CA6 : un ressenti d'avant le ticket 034 (énergie → forme, ancien confort gardé) se modifie sans rien inventer. */
    @Test
    fun `an old feedback keeps its form, shows its old comfort and is replaced on save`() {
        val old =
            FeedbackEntity(7, form = 3, digestiveComfortLegacy = 4, symptoms = setOf(Symptom.CRAMPS), createdAt = 1)
        val form = FeedbackForm.of(old)
        assertEquals(FeedbackForm(form = 3, legacyDigestiveComfort = 4, symptoms = setOf(Symptom.CRAMPS)), form)
        // Ticket 099 : la forme suffit pour enregistrer ; effort et digestion restent vides.
        assertTrue(form.canSave)
        val saved = form.with(FeedbackScale.EFFORT, 2).with(FeedbackScale.DIGESTION, 1).toEntity(7, old.createdAt)!!
        assertEquals(
            FeedbackEntity(7, 2, 3, 1, null, setOf(Symptom.CRAMPS), null, createdAt = 1),
            saved
        )
    }

    /** Ticket 099 : sans réponse à la digestion, l'ancien confort est gardé tel quel plutôt que perdu. */
    @Test
    fun `an old comfort is kept when the digestion is left unanswered`() {
        val old = FeedbackEntity(7, form = 3, digestiveComfortLegacy = 4, createdAt = 1)
        assertEquals(
            FeedbackEntity(7, effort = 2, form = 3, digestiveComfortLegacy = 4, createdAt = 1),
            FeedbackForm.of(old).with(FeedbackScale.EFFORT, 2).toEntity(7, old.createdAt)
        )
    }

    /** Ticket 099 CA3/CA5 : une question absente du ressenti est « non notée », jamais comptée comme une valeur. */
    @Test
    fun `missing answers are shown as not rated`() {
        assertEquals(
            listOf(
                FeelingDisplay.Level(FeedbackScale.EFFORT, 4),
                FeelingDisplay.NotRated(FeedbackScale.FORM),
                FeelingDisplay.NotRated(FeedbackScale.DIGESTION)
            ),
            FeelingDisplay.of(FeedbackEntity(7, effort = 4, createdAt = 1))
        )
    }
}

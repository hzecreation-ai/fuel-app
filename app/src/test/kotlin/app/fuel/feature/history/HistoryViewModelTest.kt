package app.fuel.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.Sport
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.assertHoldsFor
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Collections
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Ticket 016 : ViewModels de l'historique, de la fiche et du ressenti, sur une base Room en mémoire. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HistoryViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    // 29/11/2026 15:00 à Paris.
    private val now = Instant.parse("2026-11-29T14:00:00Z")
    private val clock = Clock.fixed(now, ZoneId.of("Europe/Paris"))
    private val day = 24 * 3_600_000L
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var profile: ProfileRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { now.toEpochMilli() })
        profile = inMemoryProfileRepository()
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun create(
        status: SessionStatus,
        daysAgo: Int,
        sport: Sport = Sport.CYCLING,
        intakes: List<PlannedIntake> = emptyList()
    ): Long = runBlocking {
        val start = now.toEpochMilli() - daysAgo * day
        val done = status == SessionStatus.DONE
        sessions.create(
            LiveFixtures.session(id = 0, status = status, startedAt = start.takeIf { done }).copy(
                sport = sport,
                plannedStartAt = start,
                endedAt = (start + 2 * 3_600_000L).takeIf { done }
            ),
            intakes = intakes
        )
    }

    private fun intake(offsetMin: Int, status: IntakeStatus) =
        PlannedIntake(null, LiveFixtures.intake(0, offsetMin, status, sessionId = 0))

    @Test
    fun `history is filtered by sport and period, filters survive process death`() {
        val ride = create(SessionStatus.DONE, daysAgo = 2)
        val run = create(SessionStatus.DONE, daysAgo = 3, Sport.RUNNING)
        val oldRide = create(SessionStatus.DONE, daysAgo = 60)
        val savedState = SavedStateHandle()
        val vm = viewModels.track(HistoryViewModel(sessions, profile, savedState, clock))
        viewModels.launchInBackground { vm.state.collect {} }

        awaitCondition("liste complète") { vm.state.value.records.map { it.session.id } == listOf(ride, run, oldRide) }

        vm.selectSport(Sport.CYCLING)
        awaitCondition("vélo seul") { vm.state.value.records.map { it.session.id } == listOf(ride, oldRide) }
        vm.selectPeriod(HistoryPeriod.WEEK)
        awaitCondition("vélo, 7 jours") { vm.state.value.records.map { it.session.id } == listOf(ride) }

        val restored = viewModels.track(HistoryViewModel(sessions, profile, savedState, clock))
        assertEquals(HistoryFilters(Sport.CYCLING, HistoryPeriod.WEEK), restored.state.value.filters)
    }

    /**
     * BUG-126 : une période choisie dès l'ouverture, pendant que la première requête est en cours, n'est pas perdue
     * quand cette requête répond : la liste suit le choix et aucun état ultérieur ne revient à « Tout ».
     */
    @Test
    fun `a period chosen before the history has loaded is kept`() {
        val ride = create(SessionStatus.DONE, daysAgo = 2)
        create(SessionStatus.DONE, daysAgo = 60)
        val vm = viewModels.track(HistoryViewModel(sessions, profile, SavedStateHandle(), clock))
        val seen = Collections.synchronizedList(mutableListOf<HistoryUi>())
        viewModels.launchInBackground { vm.state.collect { seen += it } }

        vm.selectPeriod(HistoryPeriod.WEEK)

        awaitCondition("liste filtrée") { vm.state.value.records.map { it.session.id } == listOf(ride) }
        assertEquals(HistoryFilters(period = HistoryPeriod.WEEK), vm.state.value.filters)
        assertHoldsFor("filtre gardé") { vm.state.value.filters.period == HistoryPeriod.WEEK }
        val afterChoice = synchronized(seen) { seen.dropWhile { it.filters.period != HistoryPeriod.WEEK } }
        assertTrue(
            "aucun retour à « Tout » après le choix",
            afterChoice.all {
                it.filters.period == HistoryPeriod.WEEK
            }
        )
        // Une liste chargée n'est jamais affichée avec un autre filtre que celui qu'elle a servi.
        assertTrue(afterChoice.filter { !it.loading }.all { ui -> ui.records.all { it.session.id == ride } })
    }

    @Test
    fun `record corrects a missed intake to taken and updates the realized totals`() {
        val id = create(
            SessionStatus.DONE,
            daysAgo = 1,
            intakes = listOf(intake(20, IntakeStatus.TAKEN), intake(40, IntakeStatus.MISSED))
        )
        val vm = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition("fiche") { vm.state.value.record != null }
        assertEquals(25.0, vm.state.value.record!!.carbs.realized, 1e-9)

        val missed = vm.state.value.record!!.intakes.last()
        vm.setTaken(missed.id, true)
        awaitCondition("prise corrigée") { vm.state.value.record!!.carbs.realized == 50.0 }
        assertEquals(2, vm.state.value.record!!.takenCount)

        vm.setTaken(missed.id, false)
        awaitCondition("prise retirée") { vm.state.value.record!!.intakes.last().status == IntakeStatus.SKIPPED }
        vm.markAllTaken()
        awaitCondition("tout pris") { vm.state.value.record!!.takenCount == 2 }
    }

    @Test
    fun `a past planned session is recorded as done afterwards, then its intakes confirmed`() {
        val id = create(
            SessionStatus.PLANNED,
            daysAgo = 1,
            intakes = listOf(intake(20, IntakeStatus.PENDING), intake(40, IntakeStatus.PENDING))
        )
        val vm = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition("fiche") { vm.state.value.record?.kind == RecordKind.NOT_STARTED }

        vm.recordAsDone()
        awaitCondition("faite") { vm.state.value.record?.kind == RecordKind.DONE }
        assertTrue(vm.state.value.record!!.intakes.all { it.status == IntakeStatus.MISSED })
        vm.markAllTaken()
        awaitCondition("prises confirmées") { vm.state.value.record!!.carbs.realized == 50.0 }
    }

    @Test
    fun `deleting a session removes it and calls back`() {
        val id = create(SessionStatus.DONE, daysAgo = 1)
        val vm = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        var deleted = false
        vm.delete { deleted = it }
        awaitCondition("supprimée") { deleted }
        assertNull(runBlocking { sessions.get(id) })
    }

    @Test
    fun `feedback is saved with the three answers, symptoms and comment optional`() {
        val id = create(SessionStatus.DONE, daysAgo = 0)
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clock))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition("chargé") { vm.state.value.record != null }

        var saved = false
        vm.save { saved = true }
        ShadowLooper.idleMainLooper()
        assertFalse("incomplet : rien n'est enregistré", saved)

        vm.select(FeedbackScale.EFFORT, 4)
        vm.select(FeedbackScale.FORM, 2)
        vm.select(FeedbackScale.DIGESTION, 1)
        vm.toggle(Symptom.BLOATING)
        awaitCondition("modification en attente") { vm.state.value.hasUnsavedChanges }
        vm.save { saved = true }
        awaitCondition("enregistré") { saved }

        val feedback = runBlocking { sessions.getDetails(id)!!.feedback!! }
        assertEquals(
            FeedbackEntity(id, 4, 2, 1, null, setOf(Symptom.BLOATING), null, now.toEpochMilli()),
            feedback
        )
        awaitCondition("plus de modification en attente") { !vm.state.value.hasUnsavedChanges }
    }

    /** Ticket 099 CA1/CA2 : une seule réponse suffit ; les autres questions s'enregistrent vides. */
    @Test
    fun `a partial feedback is saved with the unanswered questions left empty`() {
        val id = create(SessionStatus.DONE, daysAgo = 0)
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clock))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition("chargé") { vm.state.value.record != null }
        assertFalse("rien de saisi", vm.state.value.form.canSave)

        vm.select(FeedbackScale.FORM, 2)
        awaitCondition("une réponse") { vm.state.value.form.canSave }
        var saved = false
        vm.save { saved = true }
        awaitCondition("enregistré") { saved }

        assertEquals(
            FeedbackEntity(id, form = 2, createdAt = now.toEpochMilli()),
            runBlocking { sessions.getDetails(id)!!.feedback }
        )
    }

    @Test
    fun `editing prefills the saved feedback and keeps its creation date`() {
        val id = create(SessionStatus.DONE, daysAgo = 2)
        runBlocking {
            sessions.saveFeedback(FeedbackEntity(id, 2, 3, 4, null, setOf(Symptom.CRAMPS), "Dur", createdAt = 42))
        }
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clock))
        viewModels.launchInBackground { vm.state.collect {} }

        awaitCondition("pré-rempli") {
            vm.state.value.form == FeedbackForm(2, 3, 4, null, setOf(Symptom.CRAMPS), "Dur")
        }
        awaitCondition("ressenti existant chargé") { vm.state.value.editing }
        vm.select(FeedbackScale.EFFORT, 5)
        var saved = false
        vm.save { saved = true }
        awaitCondition("enregistré") { saved }

        val feedback = runBlocking { sessions.getDetails(id)!!.feedback!! }
        assertEquals(5, feedback.effort)
        assertEquals(3, feedback.form)
        assertEquals(42L, feedback.createdAt)
    }

    /** Ticket 104 CA1/CA2/CA4 : choisir, changer, retirer ; le formulaire redevenu vide ne s'enregistre pas. */
    @Test
    fun `touching the chosen answer clears it and an empty form is not saved`() {
        val id = create(SessionStatus.DONE, daysAgo = 0)
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clock))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition("chargé") { vm.state.value.record != null }

        vm.select(FeedbackScale.DIGESTION, 2)
        awaitCondition("choisi") { vm.state.value.form.digestion == 2 && vm.state.value.form.canSave }
        vm.select(FeedbackScale.DIGESTION, 3)
        awaitCondition("changé") { vm.state.value.form.digestion == 3 }
        vm.select(FeedbackScale.DIGESTION, 3)
        awaitCondition("retiré") { vm.state.value.form == FeedbackForm() }
        assertFalse("plus rien à enregistrer", vm.state.value.form.canSave)

        var saved = false
        vm.save { saved = true }
        ShadowLooper.idleMainLooper()
        assertFalse("formulaire vide : rien n'est enregistré", saved)
        assertNull(runBlocking { sessions.getDetails(id)!!.feedback })
    }

    /** Ticket 104 CA1 : en modification, retirer une réponse enregistrée l'enregistre vide (`null`). */
    @Test
    fun `clearing a saved answer while editing saves the question empty`() {
        val id = create(SessionStatus.DONE, daysAgo = 2)
        runBlocking { sessions.saveFeedback(FeedbackEntity(id, 2, 3, 4, createdAt = 42)) }
        val savedState = SavedStateHandle()
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, savedState, clock))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition("pré-rempli") { vm.state.value.form.digestion == 4 }

        vm.select(FeedbackScale.DIGESTION, 4)
        awaitCondition("retiré") { vm.state.value.form.digestion == null && vm.state.value.hasUnsavedChanges }
        // Le retrait survit à la mort du processus (rien n'est ré-écrasé par le pré-remplissage).
        val restored = viewModels.track(FeedbackViewModel(id, sessions, profile, savedState, clock))
        ShadowLooper.idleMainLooper()
        assertEquals(FeedbackForm(2, 3, null), restored.state.value.form)

        var saved = false
        vm.save { saved = true }
        awaitCondition("enregistré") { saved }
        assertEquals(
            FeedbackEntity(id, effort = 2, form = 3, digestion = null, createdAt = 42),
            runBlocking { sessions.getDetails(id)!!.feedback }
        )
    }

    /** Ticket 106 CA3 : tout le ressenti est supprimé, la séance reste, la saisie est vidée, puis l'écran se ferme. */
    @Test
    fun `deleting the saved feedback removes it, keeps the session and leaves the screen`() {
        val id = create(SessionStatus.DONE, daysAgo = 2)
        runBlocking {
            sessions.saveFeedback(
                FeedbackEntity(id, 2, 3, null, 4, setOf(Symptom.CRAMPS, Symptom.NAUSEA), "Dur", createdAt = 42)
            )
        }
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clock))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition("ressenti existant chargé") { vm.state.value.editing && vm.state.value.form.canSave }

        var left = false
        vm.deleteFeedback { left = true }
        awaitCondition("écran quitté") { left }

        val details = runBlocking { sessions.getDetails(id) }
        assertEquals("la séance reste", id, details!!.session.id)
        assertNull("plus de ressenti", details.feedback)
        awaitCondition("état « sans ressenti »") { !vm.state.value.editing && !vm.state.value.busy }
        assertEquals(FeedbackForm(), vm.state.value.form)
        assertFalse("rien à confirmer en sortant", vm.state.value.hasUnsavedChanges)
    }

    /** Ticket 106 : une saisie en cours n'est pas enregistrée par la suppression ; sans ressenti, rien ne casse. */
    @Test
    fun `deleting while editing drops the pending changes, and deleting twice is harmless`() {
        val id = create(SessionStatus.DONE, daysAgo = 2)
        runBlocking { sessions.saveFeedback(FeedbackEntity(id, effort = 2, createdAt = 42)) }
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clock))
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition("pré-rempli") { vm.state.value.form.effort == 2 }
        vm.select(FeedbackScale.FORM, 5)

        var exits = 0
        vm.deleteFeedback { exits++ }
        awaitCondition("supprimé") { exits == 1 }
        vm.deleteFeedback { exits++ }
        awaitCondition("deuxième appel sans effet en base") { exits == 2 }
        assertNull(runBlocking { sessions.getDetails(id)!!.feedback })
        assertNotNull("la séance reste", runBlocking { sessions.get(id) })
    }

    @Test
    fun `saving the feedback of a session deleted meanwhile leaves the screen instead of failing silently`() {
        val id = create(SessionStatus.DONE, daysAgo = 1)
        val vm = viewModels.track(FeedbackViewModel(id, sessions, profile, SavedStateHandle(), clock))
        vm.select(FeedbackScale.EFFORT, 3)
        vm.select(FeedbackScale.FORM, 3)
        vm.select(FeedbackScale.DIGESTION, 3)
        runBlocking { sessions.delete(id) }

        var left = false
        vm.save { left = true }
        awaitCondition("écran quitté") { left }
        assertNull(runBlocking { sessions.getDetails(id) })
    }

    @Test
    fun `recording afterwards freezes the reminder settings of the current profile`() {
        runBlocking { profile.update { it.copy(reminderIntervalMin = 25, hydrationRhythmMin = 15) } }
        val id = create(SessionStatus.PLANNED, daysAgo = 1).also {
            runBlocking { sessions.update(sessions.get(it)!!.copy(intakeIntervalMin = null)) }
        }
        val vm = viewModels.track(SessionRecordViewModel(id, sessions, profile))
        vm.recordAsDone()
        awaitCondition("faite") { runBlocking { sessions.get(id)!!.status } == SessionStatus.DONE }
        val session = runBlocking { sessions.get(id)!! }
        assertEquals(25, session.intakeIntervalMin)
        assertEquals(15, session.hydrationRhythmMin)
        assertEquals(false, session.sipRemindersEnabled)
    }

    @Test
    fun `an unsaved feedback survives process death and is not overwritten by the saved one`() {
        val id = create(SessionStatus.DONE, daysAgo = 2)
        runBlocking { sessions.saveFeedback(FeedbackEntity(id, 2, 3, 4, createdAt = 42)) }
        val savedState = SavedStateHandle()
        val first = viewModels.track(FeedbackViewModel(id, sessions, profile, savedState, clock))
        viewModels.launchInBackground { first.state.collect {} }
        awaitCondition("pré-rempli") { first.state.value.form.effort == 2 }
        first.select(FeedbackScale.EFFORT, 5)
        first.setComment("Chaleur")

        val restored = viewModels.track(FeedbackViewModel(id, sessions, profile, savedState, clock))
        ShadowLooper.idleMainLooper()
        assertEquals(FeedbackForm(5, 3, 4, comment = "Chaleur"), restored.state.value.form)
    }
}

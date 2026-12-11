package app.fuel.feature.live

import androidx.test.core.app.ApplicationProvider
import app.fuel.BackgroundErrors
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.reminders.LiveSessionActions
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.StrictBackgroundReporter
import app.fuel.testing.TriathlonLiveFixtures
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.assertHoldsFor
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 037, CA3 : la carte « À prendre » suit l'état des prises lu dans Room. Pris / Sauté (écran, notification ou
 * montre : tous écrivent le statut en base) la ramènent à « Prochaine prise dans … », « Annuler » la rétablit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveSessionViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    // BUG-036 : ViewModels arrêtés avant la fermeture de la base.
    private val viewModels = ViewModelTracker()

    private val now = 21 * 60_000L

    // Ticket 044 (CA10) : signalement strict ; une erreur d'action inattendue fait échouer le test.
    private val reporter = StrictBackgroundReporter()
    private val strictErrors = BackgroundErrors.handler(reporter)

    /** Ticket 044 : les 5 actions échouent tant que [failing] est vrai (`Error` pour « Pris », sinon exception). */
    private inner class FailingActions : LiveSessionActions {
        @Volatile
        var failing = true
        private val delegate = StatusActions()

        private fun failIfNeeded() = check(!failing) { "panne simulée" }

        override suspend fun pause() = failIfNeeded()

        override suspend fun resume() = failIfNeeded()

        override suspend fun stop(): Long? = failIfNeeded().let { null }

        override suspend fun cancel(): Long? = failIfNeeded().let { null }

        override suspend fun decide(sessionId: Long, intakeId: Long, status: IntakeStatus): IntakeStatus? {
            if (failing) throw AssertionError("panne simulée")
            return delegate.decide(sessionId, intakeId, status)
        }

        override suspend fun undo(sessionId: Long, intakeId: Long, previous: IntakeStatus) = failIfNeeded()
    }

    /** Contrôleur réduit à l'écriture du statut, comme le vrai (`LiveSessionController.decide` / `undo`). */
    private inner class StatusActions : LiveSessionActions {
        override suspend fun pause() = Unit

        override suspend fun resume() = Unit

        override suspend fun stop(): Long? = null

        // Comme le vrai contrôleur : la séance active redevient prévue (BUG-155).
        override suspend fun cancel(): Long? = sessions.activeSession()?.id?.takeIf { sessions.cancelStart(it) }

        override suspend fun decide(sessionId: Long, intakeId: Long, status: IntakeStatus): IntakeStatus? {
            val previous = sessions.getDetails(sessionId)!!.intakes.first { it.id == intakeId }.status
            sessions.setIntakeStatus(intakeId, status)
            return previous
        }

        override suspend fun undo(sessionId: Long, intakeId: Long, previous: IntakeStatus) {
            sessions.setIntakeStatus(intakeId, previous, actedAt = null)
        }
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
        reporter.assertNone()
    }

    /** Séance en cours avec 3 prises, la première « À prendre » ; retourne son id et celui de la première prise. */
    private fun runningWithDueIntake(): Pair<Long, Long> = runBlocking {
        val id = sessions.create(LiveFixtures.plannedEntity(), intakes = LiveFixtures.plannedIntakes(3))
        sessions.update(sessions.get(id)!!.copy(status = SessionStatus.RUNNING, startedAt = 0))
        val intake = sessions.getDetails(id)!!.intakes.minBy { it.plannedOffsetSec }
        sessions.setIntakeStatus(intake.id, IntakeStatus.FIRED, actedAt = null)
        id to intake.id
    }

    @Test
    fun `ticket 044 - a failing action is reported under its name, no crash, the next action works`() {
        val (id, firstIntake) = runningWithDueIntake()
        val actions = FailingActions()
        val vm = viewModels.track(
            LiveSessionViewModel(id, sessions, inMemoryProfileRepository(), actions, strictErrors, clock = { now })
        )
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition { vm.state.value.current?.status == IntakeStatus.FIRED }

        vm.taken()
        vm.undo(LiveDecision(firstIntake, IntakeStatus.TAKEN, IntakeStatus.FIRED, "gel"))
        vm.pause()
        vm.resume()
        var finished: Long? = null
        vm.finish { finished = it }
        awaitCondition { reporter.size() == 5 }

        val reported = reporter.drain()
        assertEquals(
            setOf("live-decide", "live-undo", "live-pause", "live-resume", "live-stop"),
            reported.map { it.first }.toSet()
        )
        assertTrue(reported.first { it.first == "live-decide" }.second is AssertionError)
        assertNull(finished)
        assertNull(vm.decision.value)

        // L'écran reste utilisable : « Pris » suivant pris en compte.
        actions.failing = false
        vm.taken()
        awaitCondition { vm.decision.value != null }
        assertEquals(firstIntake, vm.decision.value!!.intakeId)
    }

    @Test
    fun `answering returns the card to the next intake, Annuler brings À prendre back`() {
        val id = runBlocking {
            sessions.create(LiveFixtures.plannedEntity(), intakes = LiveFixtures.plannedIntakes(3))
        }
        val first = runBlocking {
            val session = sessions.get(id)!!
            sessions.update(session.copy(status = SessionStatus.RUNNING, startedAt = 0))
            val intake = sessions.getDetails(id)!!.intakes.minBy { it.plannedOffsetSec }
            sessions.setIntakeStatus(intake.id, IntakeStatus.FIRED, actedAt = null)
            intake
        }
        val vm = viewModels.track(
            LiveSessionViewModel(id, sessions, inMemoryProfileRepository(), StatusActions(), strictErrors, clock = {
                now
            })
        )
        viewModels.launchInBackground { vm.state.collect {} }

        awaitCondition { vm.state.value.current?.status == IntakeStatus.FIRED }
        assertEquals(IntakeCardState.DUE, vm.state.value.cardState(now))
        assertEquals(first.id, vm.state.value.current?.id)

        vm.taken()
        awaitCondition { vm.decision.value != null }
        awaitCondition { vm.state.value.current?.id != first.id }
        assertEquals(IntakeCardState.UPCOMING, vm.state.value.cardState(now))

        vm.undo(vm.decision.value!!)
        awaitCondition { vm.state.value.current?.id == first.id }
        assertEquals(IntakeCardState.DUE, vm.state.value.cardState(now))

        vm.skipped()
        awaitCondition { vm.state.value.current?.id != first.id }
        assertEquals(IntakeCardState.UPCOMING, vm.state.value.cardState(now))
    }

    @Test
    fun `BUG-155 - cancel makes the session planned again then goes back home`() {
        val (id, firstIntake) = runningWithDueIntake()
        runBlocking { sessions.setIntakeStatus(firstIntake, IntakeStatus.TAKEN) }
        val vm = viewModels.track(
            LiveSessionViewModel(id, sessions, inMemoryProfileRepository(), StatusActions(), strictErrors, clock = {
                now
            })
        )
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition { vm.state.value.active }

        var cancelled = 0
        vm.cancel { cancelled++ }
        awaitCondition { cancelled == 1 }

        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        awaitCondition { vm.state.value.ready }
        assertTrue(vm.state.value.intakes.all { it.status == IntakeStatus.PENDING })
        // Plus de séance active : un second appui ne fait rien et ne ramène pas à l'accueil une seconde fois.
        vm.cancel { cancelled++ }
        assertHoldsFor("un seul retour à l'accueil") { cancelled == 1 }
        assertEquals(1, cancelled)
    }

    @Test
    fun `BUG-155 - a failing cancel is reported under its name and stays on the screen`() {
        val (id, _) = runningWithDueIntake()
        val vm = viewModels.track(
            LiveSessionViewModel(id, sessions, inMemoryProfileRepository(), FailingActions(), strictErrors, clock = {
                now
            })
        )
        var cancelled = false
        vm.cancel { cancelled = true }
        awaitCondition { reporter.size() == 1 }
        assertEquals(listOf("live-cancel"), reporter.drain().map { it.first })
        assertTrue(!cancelled)
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id)!!.status })
    }

    /**
     * BUG-221 : « Pris » de l'écran pendant la course, alors qu'une prise du vélo est restée sans réponse : il vise la
     * prise de la course (prise courante à l'heure de l'appui), jamais celle du vélo.
     */
    @Test
    fun `BUG-221 - Pris during the run targets the run intake, not the bike one left unanswered`() {
        val min = 60_000L
        val id = runBlocking {
            val id = TriathlonLiveFixtures.create(sessions, ProductRepository(db.productDao()))
            sessions.update(sessions.get(id)!!.copy(status = SessionStatus.RUNNING, startedAt = 0))
            // Natation au départ, « Je pars à vélo » à 36 min, « Je pars courir » à 60 min.
            sessions.setSegmentStartedAt(id, 0, 0)
            sessions.setSegmentStartedAt(id, 2, 36 * min)
            sessions.setSegmentStartedAt(id, 4, 60 * min)
            val bike = sessions.getDetails(id)!!.orderedIntakes().first { it.segmentPosition == 2 }
            sessions.setIntakeStatus(bike.id, IntakeStatus.FIRED, actedAt = null)
            id
        }
        val firstRun = runBlocking { sessions.getDetails(id)!! }.orderedIntakes().first { it.segmentPosition == 4 }
        val decided = mutableListOf<Long>()
        val actions = object : LiveSessionActions by StatusActions() {
            override suspend fun decide(sessionId: Long, intakeId: Long, status: IntakeStatus): IntakeStatus? {
                decided += intakeId
                return null
            }
        }
        val vm = viewModels.track(
            LiveSessionViewModel(id, sessions, inMemoryProfileRepository(), actions, strictErrors, clock = { 61 * min })
        )
        viewModels.launchInBackground { vm.state.collect {} }
        awaitCondition { vm.state.value.triathlon }
        assertEquals(firstRun.id, vm.state.value.currentAt(61 * min)?.id)
        vm.taken()
        awaitCondition { decided.isNotEmpty() }
        assertEquals(listOf(firstRun.id), decided)
    }
}

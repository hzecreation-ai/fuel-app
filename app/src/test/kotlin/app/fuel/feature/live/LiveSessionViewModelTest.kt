package app.fuel.feature.live

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.SessionRepository
import app.fuel.reminders.LiveSessionActions
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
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

    /** Contrôleur réduit à l'écriture du statut, comme le vrai (`LiveSessionController.decide` / `undo`). */
    private inner class StatusActions : LiveSessionActions {
        override suspend fun pause() = Unit

        override suspend fun resume() = Unit

        override suspend fun stop(): Long? = null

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
    }

    private fun await(condition: () -> Boolean) = runBlocking {
        withTimeout(5_000) {
            while (!condition()) delay(10)
        }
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
        val vm = viewModels.track(LiveSessionViewModel(id, sessions, inMemoryProfileRepository(), StatusActions()))
        viewModels.launchInBackground { vm.state.collect {} }

        await { vm.state.value.current?.status == IntakeStatus.FIRED }
        assertEquals(IntakeCardState.DUE, vm.state.value.cardState(now))
        assertEquals(first.id, vm.state.value.current?.id)

        vm.taken()
        await { vm.decision.value != null }
        await { vm.state.value.current?.id != first.id }
        assertEquals(IntakeCardState.UPCOMING, vm.state.value.cardState(now))

        vm.undo(vm.decision.value!!)
        await { vm.state.value.current?.id == first.id }
        assertEquals(IntakeCardState.DUE, vm.state.value.cardState(now))

        vm.skipped()
        await { vm.state.value.current?.id != first.id }
        assertEquals(IntakeCardState.UPCOMING, vm.state.value.cardState(now))
    }
}

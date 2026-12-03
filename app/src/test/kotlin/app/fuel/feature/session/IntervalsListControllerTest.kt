package app.fuel.feature.session

import app.fuel.data.model.UserProfile
import app.fuel.domain.SavedIntervalsSession
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.PlannedWorkoutSource
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.TestClocks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 091 : liste « Choisir une séance Intervals.icu » de « Nouvelle séance », sans ViewModel (018, 036). */
@OptIn(ExperimentalCoroutinesApi::class)
class IntervalsListControllerTest {
    private val clock = TestClocks.fixed()

    private val workout = PlannedWorkout(
        id = "evt-1",
        name = "Sortie Z2",
        category = "WORKOUT",
        typeLabel = null,
        sport = null,
        start = null,
        durationMinutes = 90,
        intensityFactor = null,
        level = null,
        ftpWatts = null,
        plannedWorkJoules = null,
        distanceKm = null,
        trainingLoad = null,
        carbsPerHour = null,
        missing = emptySet()
    )

    private class FakeSource(val week: List<PlannedWorkout>) : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)
        var requests = 0

        override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
            requests++
            return NetworkResult.Success(week)
        }
    }

    private val source = FakeSource(listOf(workout))
    private val state = MutableStateFlow(NewSessionUiState())
    private val saved = MutableStateFlow<Map<String, SavedIntervalsSession>>(emptyMap())

    private fun TestScope.controller() = IntervalsListController(
        UpcomingWorkoutsRepository(source, clock::millis),
        backgroundScope,
        state,
        saved,
        flowOf(UserProfile())
    )

    @Test
    fun `the choice is offered only while an account is connected`() = runTest {
        val controller = controller()
        controller.start()
        runCurrent()
        assertTrue(state.value.intervals.available)

        source.connected.value = false
        runCurrent()

        assertFalse(state.value.intervals.available)
    }

    @Test
    fun `opening shows the list and loads it at most once a minute, retry forces it (022 CA6, 036 CA3)`() = runTest {
        val controller = controller()

        controller.open()
        runCurrent()
        assertTrue(state.value.intervals.listOpen)
        assertEquals(1, source.requests)

        controller.close()
        controller.open()
        runCurrent()
        assertEquals(1, source.requests)

        controller.refresh()
        runCurrent()
        assertEquals(2, source.requests)
    }

    @Test
    fun `closing keeps the rest of the state`() = runTest {
        val controller = controller()
        state.update { it.copy(intervals = it.intervals.copy(available = true, applied = workout)) }
        controller.open()
        runCurrent()

        controller.close()

        assertEquals(IntervalsUi(available = true, listOpen = false, applied = workout), state.value.intervals)
    }

    @Test
    fun `the list does not open while calculating (BUG-054)`() = runTest {
        val controller = controller()
        state.update { it.copy(calculating = true) }

        controller.open()
        runCurrent()

        assertFalse(state.value.intervals.listOpen)
        assertEquals(0, source.requests)
    }

    @Test
    fun `the list shows the workouts and those already saved, like the home screen (036)`() = runTest {
        val controller = controller()
        backgroundScope.launch { controller.upcoming.collect {} }
        controller.open()
        runCurrent()
        assertEquals(listOf(workout), controller.upcoming.value.items.map { it.workout })
        assertEquals(null, controller.upcoming.value.items.single().savedSessionId)

        saved.value = mapOf("evt-1" to SavedIntervalsSession(7))
        runCurrent()

        assertEquals(7L, controller.upcoming.value.items.single().savedSessionId)
    }
}

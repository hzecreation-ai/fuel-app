package app.fuel.feature.session

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.Sport
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** « Choisir une séance Intervals.icu » (ticket 018, INT-1 CA2/CA3) avec une source factice (aucune vraie clé). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IntervalsPickTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))
    private val zone = clock.zone

    private class FakeSource(var result: NetworkResult<List<PlannedWorkout>>) : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)
        var calls = 0

        override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
            calls++
            return result
        }
    }

    private val ride = PlannedWorkout(
        id = "81000001", name = "Sweet spot 3x15", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.parse("2026-11-28T09:30:00"), durationMinutes = 90, intensityFactor = 0.724,
        level = IntensityLevel.EASY, ftpWatts = 250, plannedWorkJoules = 918_000.0, distanceKm = null,
        trainingLoad = 79, carbsPerHour = 70, missing = emptySet()
    )
    private val trail = PlannedWorkout(
        id = "81000003", name = "Trail des Crêtes", category = "RACE_A", typeLabel = "TrailRun", sport = Sport.TRAIL,
        start = LocalDateTime.parse("2026-11-26T08:00:00"), durationMinutes = null, intensityFactor = null,
        level = null, ftpWatts = null, plannedWorkJoules = null, distanceKm = 25.0, trainingLoad = null,
        carbsPerHour = null, missing = setOf(MissingField.DURATION, MissingField.INTENSITY)
    )
    private val source = FakeSource(NetworkResult.Success(listOf(trail, ride)))

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runTest { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun viewModel() = viewModels.track(
        NewSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = SavedStateHandle(),
            plannedWorkouts = source
        )
    )

    private fun NewSessionViewModel.form() = requireNotNull(state.value.form)

    @Test
    fun `picking a ride prefills sport, date beyond tomorrow, duration, IF, planned work and origin`() {
        val vm = viewModel()
        vm.openIntervals()
        assertEquals(listOf(trail, ride), vm.state.value.intervals.workouts)

        vm.pickWorkout(ride)

        val form = vm.form()
        assertFalse(vm.state.value.intervals.listOpen)
        assertEquals(Sport.CYCLING, form.sport)
        assertEquals("2026-11-28", form.startDateIso)
        assertEquals("09:30", form.startTimeText)
        assertEquals(Instant.parse("2026-11-28T08:30:00Z").toEpochMilli(), form.startAtMillis(clock.instant(), zone))
        assertEquals("1", form.durationHoursText)
        assertEquals("30", form.durationMinutesText)
        assertEquals(IntensityMode.IF, form.intensityMode)
        assertEquals("0,72", form.intensityFactorText.take(4))
        assertEquals(918_000.0, form.plannedWorkJoules!!, 0.0)
        assertEquals(SessionOrigin.INTERVALS, form.origin.origin)
        assertEquals("81000001", form.origin.externalId)
        assertEquals("Sweet spot 3x15", form.origin.name)
    }

    @Test
    fun `saved session keeps the Intervals origin`() {
        val vm = viewModel()
        vm.openIntervals()
        vm.pickWorkout(ride)
        vm.calculate()
        vm.save()
        repeat(200) {
            if (!vm.state.value.saving && vm.state.value.savedRecord != null) return@repeat
            Thread.sleep(10)
        }

        val saved = runBlocking { sessions.sessions().first() }.single()
        assertEquals(SessionOrigin.INTERVALS, saved.origin)
        assertEquals("81000001", saved.originExternalId)
        assertEquals("Sweet spot 3x15", saved.originName)
    }

    @Test
    fun `missing duration and intensity stay empty and are flagged`() {
        val vm = viewModel()
        vm.openIntervals()

        vm.pickWorkout(trail)

        val form = vm.form()
        assertEquals(Sport.TRAIL, form.sport)
        assertEquals("", form.durationHoursText)
        assertEquals("25", form.distanceText)
        assertNull(form.startDateIso)
        assertEquals(trail, vm.state.value.intervals.applied)
    }

    @Test
    fun `profile without FTP gets a level, then can adopt the Intervals FTP`() {
        runTest { profiles.update { it.copy(ftpW = null) } }
        val vm = viewModel()
        vm.openIntervals()
        vm.pickWorkout(ride)
        assertEquals(IntensityMode.LEVEL, vm.form().intensityMode)
        assertEquals(IntensityLevel.EASY, vm.form().level)

        vm.useIntervalsFtp()
        repeat(200) {
            if (vm.state.value.profile.ftpW == 250 && vm.form().intensityMode == IntensityMode.IF) return@repeat
            Thread.sleep(10)
        }

        assertEquals(250, runBlocking { profiles.profile.first() }.ftpW)
        assertEquals(IntensityMode.IF, vm.form().intensityMode)
    }

    @Test
    fun `errors are clear and keep manual entry possible`() {
        val vm = viewModel()
        source.result = NetworkResult.Failure(NetworkError.Unauthorized)
        vm.openIntervals()
        assertEquals(R.string.intervals_error_unauthorized, vm.state.value.intervals.error?.messageRes)

        source.result = NetworkResult.Failure(NetworkError.RateLimited(90))
        vm.loadIntervals()
        assertEquals(90L, vm.state.value.intervals.error?.retryAfterSeconds)

        source.result = NetworkResult.Failure(NetworkError.NoNetwork)
        vm.loadIntervals()
        assertEquals(R.string.intervals_error_network, vm.state.value.intervals.error?.messageRes)

        assertTrue(vm.back())
        assertFalse(vm.state.value.intervals.listOpen)
        assertEquals(SessionStep.FORM, vm.state.value.step)
    }

    @Test
    fun `button follows the connection, list and prefill are shown`() {
        val vm = viewModel()
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }

        composeRule.onNodeWithText(text(R.string.intervals_pick)).assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Sweet spot 3x15").assertIsDisplayed().performClick()

        composeRule.onNodeWithText(text(R.string.intervals_applied, "Sweet spot 3x15")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.intervals_ftp_both, 210, 250)).performScrollTo().assertIsDisplayed()

        source.connected.value = false
        composeRule.onNodeWithText(text(R.string.intervals_pick)).assertDoesNotExist()
    }

    @Test
    fun `rate limit message shows the wait`() {
        source.result = NetworkResult.Failure(NetworkError.RateLimited(120))
        val vm = viewModel()
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }

        composeRule.onNodeWithText(text(R.string.intervals_pick)).performClick()

        val message = RuntimeEnvironment.getApplication().resources
            .getQuantityString(R.plurals.intervals_error_rate_limited_retry, 2, 2)
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.intervals_manual)).assertIsDisplayed()
    }
}

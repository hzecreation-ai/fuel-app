package app.fuel.feature.session

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionOrigin
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.PlannedWorkoutSource
import app.fuel.repository.UpcomingError
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.openIntervalsList
import app.fuel.testing.waitFor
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 036 (liste Intervals.icu de Nouvelle séance présentée comme l'accueil) : cas limites non couverts par
 * `IntervalsPickTest` — séance enregistrée puis supprimée, heure par défaut 09:00 (BUG-033), rotation, hors ligne avec
 * cache puis retour en ligne. Source factice, aucune vraie clé.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IntervalsPickQaTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()

    // Mercredi 25 novembre 2026, 9 h 07 à Paris.
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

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

    // Événement sans heure côté Intervals.icu : 09:00 par défaut (BUG-033, R3).
    private val noTime = PlannedWorkout(
        id = "81000009", name = "Endurance sans heure", category = "WORKOUT", typeLabel = "Ride",
        sport = Sport.CYCLING, start = LocalDateTime.parse("2026-11-27T09:00:00"), durationMinutes = 60,
        intensityFactor = 0.65, level = IntensityLevel.EASY, ftpWatts = 250, plannedWorkJoules = null,
        distanceKm = null, trainingLoad = 40, carbsPerHour = null, missing = emptySet(), startTimeDefaulted = true
    )

    private val source = FakeSource(NetworkResult.Success(listOf(noTime, ride)))
    private val upcoming = UpcomingWorkoutsRepository(source, nowMillis = { clock.millis() }, minIntervalMillis = 0)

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
        newSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle(), upcomingWorkouts = upcoming)
    )

    private fun SemanticsNodeInteraction.description(): String =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

    private fun saveFromList(workout: PlannedWorkout): Long {
        val vm = viewModel()
        vm.openIntervals()
        vm.pickWorkout(workout)
        vm.calculate()
        vm.save()
        awaitCondition("séance enregistrée") { !vm.state.value.saving && vm.state.value.savedRecord != null }
        return requireNotNull(vm.state.value.savedRecord).id
    }

    @Test
    fun `a saved then deleted workout loses its badge and is prefilled again, one session only`() {
        val savedId = saveFromList(ride)
        runBlocking { sessions.delete(savedId) }
        val vm = viewModel()
        var opened: Long? = null
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}, onOpenSaved = { opened = it }) } }

        composeRule.openIntervalsList(vm)
        val tile = composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true)
        tile.performScrollTo().assertIsDisplayed()
        assertTrue(tile.description(), !tile.description().contains(text(R.string.upcoming_card_saved)))
        assertNull(vm.upcoming.value.items.single { it.workout.id == ride.id }.savedSessionId)

        tile.performClick()

        assertNull(opened)
        assertEquals(ride, vm.state.value.intervals.applied)
        assertEquals(SessionOrigin.INTERVALS, vm.state.value.form!!.origin.origin)
        assertEquals(0, runBlocking { sessions.sessions().first() }.size)
    }

    @Test
    fun `badge appears as soon as the session is saved while the list is shown`() {
        val vm = viewModel()
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        composeRule.openIntervalsList(vm)
        val tile = composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true)
        tile.performScrollTo().assertIsDisplayed()
        assertTrue(!tile.description().endsWith(text(R.string.upcoming_card_saved)))

        // Enregistrée ailleurs (accueil, autre parcours) : la base est observée, la pastille suit.
        val savedId = saveFromList(ride)

        composeRule.waitFor { tile.description().endsWith(text(R.string.upcoming_card_saved)) }
        assertEquals(savedId, vm.upcoming.value.items.single { it.workout.id == ride.id }.savedSessionId)
    }

    @Test
    fun `default 09-00 start is flagged on the tile and the form asks for the time (BUG-154)`() {
        val vm = viewModel()
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        composeRule.openIntervalsList(vm)

        val tile = composeRule.onNodeWithContentDescription("Endurance sans heure", substring = true)
        tile.performScrollTo().assertIsDisplayed()
        assertTrue(tile.description(), tile.description().contains(text(R.string.intervals_default_time)))
        // Une heure réelle n'est pas marquée « par défaut ».
        val ride = composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true).description()
        assertTrue(ride, !ride.contains(text(R.string.intervals_default_time)))

        tile.performClick()

        assertEquals("2026-11-27", vm.state.value.form!!.startDateIso)
        // BUG-154 : date seule ⇒ heure vide, à saisir (l'aide le dit).
        assertEquals("", vm.state.value.form!!.startTimeText)
        assertTrue(vm.state.value.form!!.startTimeDefaulted)
    }

    @Test
    fun `rotation keeps the list open with its tiles`() {
        val vm = viewModel()
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        composeRule.openIntervalsList(vm)
        composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true).performScrollTo()
            .assertIsDisplayed()
        val calls = source.calls

        restoration.emulateSavedInstanceStateRestore()

        assertTrue(vm.state.value.intervals.listOpen)
        composeRule.onNodeWithText(text(R.string.intervals_list_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true).performScrollTo()
            .assertIsDisplayed()
        // Recréer l'écran ne relance pas de requête (cache partagé).
        assertEquals(calls, source.calls)
    }

    @Test
    fun `offline with cache keeps the tiles with the last update, back online retry clears the banner`() {
        val vm = viewModel()
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        composeRule.openIntervalsList(vm)
        composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true).performScrollTo()
            .assertIsDisplayed()

        source.result = NetworkResult.Failure(NetworkError.NoNetwork)
        vm.refreshIntervals()
        composeRule.waitForIdle()
        assertEquals(UpcomingError.OFFLINE, upcoming.state.value.error)
        composeRule.onNodeWithText("Hors ligne", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_offline_empty)).assertDoesNotExist()
        // Les vignettes reçues restent affichées.
        composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true).performScrollTo()
            .assertIsDisplayed()

        source.result = NetworkResult.Success(listOf(ride))
        composeRule.onNodeWithText(text(R.string.upcoming_retry)).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertNull(upcoming.state.value.error)
        composeRule.onNodeWithText("Hors ligne", substring = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Endurance sans heure", substring = true).assertDoesNotExist()
    }
}

package app.fuel.feature.session

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.MissingField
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
import kotlinx.coroutines.CompletableDeferred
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

/**
 * « Choisir une séance Intervals.icu » (ticket 018, INT-1 CA2/CA3), présentée comme sur l'accueil (ticket 036), avec
 * une source factice (aucune vraie clé).
 */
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

    // Mercredi 25 novembre 2026, 9 h 07 à Paris.
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))
    private val zone = clock.zone

    private class FakeSource(var result: NetworkResult<List<PlannedWorkout>>) : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)
        var calls = 0

        /** Réponse retenue tant qu'il n'est pas complété (état « chargement »). */
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
            calls++
            gate?.await()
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

    // Même cache que l'accueil (une seule instance dans l'appli) ; sans délai minimal entre deux requêtes ici.
    private val upcoming = UpcomingWorkoutsRepository(source, minIntervalMillis = 0)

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

    private fun viewModel(repository: UpcomingWorkoutsRepository = upcoming) = viewModels.track(
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = SavedStateHandle(),
            upcomingWorkouts = repository
        )
    )

    private fun NewSessionViewModel.form() = requireNotNull(state.value.form)

    private fun SemanticsNodeInteraction.description(): String =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

    /** Enregistre [workout] comme le ferait l'utilisateur ; renvoie l'id de la séance. */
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
    fun `picking a ride prefills sport, date beyond tomorrow, duration, IF, planned work and origin`() {
        val vm = viewModel()
        vm.openIntervals()
        assertTrue(vm.state.value.intervals.listOpen)
        assertEquals(listOf(trail, ride), upcoming.state.value.workouts)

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
        saveFromList(ride)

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
        awaitCondition("FTP d'Intervals.icu adoptée") {
            vm.state.value.profile.ftpW == 250 && vm.form().intensityMode == IntensityMode.IF
        }

        assertEquals(250, runBlocking { profiles.profile.first() }.ftpW)
        assertEquals(IntensityMode.IF, vm.form().intensityMode)
    }

    @Test
    fun `errors follow the home rules and keep manual entry possible`() {
        val vm = viewModel()
        source.result = NetworkResult.Failure(NetworkError.Unauthorized)
        vm.openIntervals()
        assertEquals(UpcomingError.UNAUTHORIZED, upcoming.state.value.error)

        source.result = NetworkResult.Failure(NetworkError.RateLimited(90))
        vm.refreshIntervals()
        assertEquals(UpcomingError.OTHER, upcoming.state.value.error)

        source.result = NetworkResult.Failure(NetworkError.NoNetwork)
        vm.refreshIntervals()
        assertEquals(UpcomingError.OFFLINE, upcoming.state.value.error)

        assertTrue(vm.back())
        assertFalse(vm.state.value.intervals.listOpen)
        assertEquals(SessionStep.FORM, vm.state.value.step)
    }

    @Test
    fun `list shares the home cache, opening again within a minute sends no request, retry forces one`() {
        val shared = UpcomingWorkoutsRepository(source, nowMillis = { clock.millis() })
        // L'accueil a déjà chargé la semaine.
        runBlocking { shared.refresh() }
        assertEquals(1, source.calls)
        val vm = viewModel(shared)

        vm.openIntervals()
        vm.closeIntervals()
        vm.openIntervals()
        assertEquals(1, source.calls)
        assertEquals(listOf(trail, ride), shared.state.value.workouts)

        vm.refreshIntervals()
        assertEquals(2, source.calls)
    }

    @Test
    fun `button follows the connection, tiles are listed by day and picking prefills`() {
        val vm = viewModel()
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }

        composeRule.onNodeWithText(text(R.string.intervals_pick)).assertIsDisplayed()
        composeRule.openIntervalsList(vm)

        // CA1 : regroupement par jour comme la semaine de l'accueil (aujourd'hui → J+6, jour vide indiqué).
        composeRule.onNodeWithText(text(R.string.upcoming_today)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_tomorrow)).assertIsDisplayed()
        composeRule.onNodeWithText("Samedi 28 nov.").performScrollTo().assertIsDisplayed()
        // Vignettes de l'accueil : sport, durée, profil, pastilles ; cible ≥ 48 dp.
        val tile = composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true)
        tile.performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        assertTrue(tile.description(), tile.description().startsWith("Vélo, 1\u00A0h\u00A030, Sweet spot 3x15"))
        val race = composeRule.onNodeWithContentDescription("Trail des Crêtes", substring = true).description()
        assertTrue(race, race.contains(text(R.string.upcoming_card_race, "A")))
        assertTrue(race, race.endsWith(text(R.string.upcoming_card_needs_input)))

        tile.performClick()

        composeRule.onNodeWithText(text(R.string.intervals_applied, "Sweet spot 3x15")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.intervals_ftp_both, 210, 250)).performScrollTo().assertIsDisplayed()

        source.connected.value = false
        composeRule.onNodeWithText(text(R.string.intervals_pick)).assertDoesNotExist()
    }

    @Test
    fun `a saved workout carries the saved state and opens the existing session without a duplicate`() {
        val savedId = saveFromList(ride)
        val vm = viewModel()
        var opened: Long? = null
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}, onOpenSaved = { opened = it }) } }

        composeRule.openIntervalsList(vm)
        val tile = composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true)
        composeRule.waitFor { tile.description().endsWith(text(R.string.upcoming_card_saved)) }
        assertEquals(savedId, vm.upcoming.value.items.single { it.workout.id == ride.id }.savedSessionId)

        tile.performScrollTo().performClick()

        assertEquals(savedId, opened)
        // Ni pré-remplissage ni nouvelle séance : la liste reste ouverte pour le retour.
        assertNull(vm.state.value.intervals.applied)
        assertTrue(vm.state.value.intervals.listOpen)
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
    }

    @Test
    fun `a finished workout reads Terminee and opens its record, not the saved session (045)`() {
        val savedId = saveFromList(ride)
        runBlocking { sessions.updateStatus(savedId, SessionStatus.DONE) }
        val vm = viewModel()
        var record: Long? = null
        var saved: Long? = null
        composeRule.setContent {
            FuelTheme { NewSessionRoute(vm, onExit = {}, onOpenSaved = { saved = it }, onOpenRecord = { record = it }) }
        }

        composeRule.openIntervalsList(vm)
        val tile = composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true)
        composeRule.waitFor { tile.description().endsWith(text(R.string.upcoming_card_done)) }
        assertTrue(vm.upcoming.value.items.single { it.workout.id == ride.id }.done)

        tile.performScrollTo().performClick()

        assertEquals(savedId, record)
        assertNull(saved)
        assertNull(vm.state.value.intervals.applied)
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
    }

    @Test
    fun `loading shows the home placeholders, then the tiles`() {
        val gate = CompletableDeferred<Unit>()
        source.gate = gate
        val vm = viewModel()
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }

        composeRule.openIntervalsList(vm)
        composeRule.onNodeWithContentDescription(text(R.string.upcoming_loading)).assertIsDisplayed()

        gate.complete(Unit)
        composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true).performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.upcoming_loading)).assertDoesNotExist()
    }

    @Test
    fun `offline without cache shows the home message and retry reloads`() {
        source.result = NetworkResult.Failure(NetworkError.NoNetwork)
        val vm = viewModel()
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }

        composeRule.openIntervalsList(vm)
        composeRule.onNodeWithText(text(R.string.upcoming_offline_empty)).assertIsDisplayed()

        source.result = NetworkResult.Success(listOf(ride))
        composeRule.onNodeWithText(text(R.string.upcoming_retry)).performClick()

        composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true).performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_offline_empty)).assertDoesNotExist()
    }

    @Test
    fun `refused key and disconnection lead to the Intervals settings, empty week says so`() {
        source.result = NetworkResult.Failure(NetworkError.Unauthorized)
        val vm = viewModel()
        var connects = 0
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}, onConnect = { connects++ }) } }

        composeRule.openIntervalsList(vm)
        composeRule.onNodeWithText(text(R.string.upcoming_unauthorized)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_check_key)).performClick()
        assertEquals(1, connects)

        source.result = NetworkResult.Success(emptyList())
        vm.refreshIntervals()
        composeRule.onNodeWithText(text(R.string.upcoming_empty)).assertIsDisplayed()

        // Déconnecté pendant que la liste est ouverte : « Connecter Intervals.icu », comme sur l'accueil.
        source.connected.value = false
        val connect = composeRule.onNodeWithContentDescription(text(R.string.upcoming_connect), substring = true)
        connect.assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(2, connects)
    }
}

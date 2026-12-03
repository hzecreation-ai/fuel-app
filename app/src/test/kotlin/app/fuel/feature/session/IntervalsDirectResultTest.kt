package app.fuel.feature.session

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionField
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.NoLocationPermission
import app.fuel.testing.UnusedWeatherProvider
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 022 : appui sur une séance de l'accueil ⇒ résultat calculé directement (CA3, CA3b, CA3c). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IntervalsDirectResultTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    private val ride = PlannedWorkout(
        id = "92000001", name = "Sortie longue Z2", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.parse("2026-11-26T09:30:00"), durationMinutes = 150, intensityFactor = 0.72,
        level = IntensityLevel.EASY, ftpWatts = 250, plannedWorkJoules = 1_620_000.0, distanceKm = null,
        trainingLoad = null, carbsPerHour = null, missing = emptySet()
    )
    private val runWithoutDuration = PlannedWorkout(
        id = "92000006", name = "Footing récup", category = "WORKOUT", typeLabel = "Run", sport = Sport.RUNNING,
        start = LocalDateTime.parse("2026-11-26T17:30:00"), durationMinutes = null, intensityFactor = null,
        level = IntensityLevel.VERY_EASY, ftpWatts = null, plannedWorkJoules = null, distanceKm = null,
        trainingLoad = null, carbsPerHour = null, missing = setOf(MissingField.DURATION)
    )

    private class FakeWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        var calls = 0

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
            NetworkResult.Success(WeatherForecast(14.0, 70.0, startAt)).also { calls++ }
    }

    private class FakeLocation(private val granted: Boolean) : CoarseLocationProvider {
        override fun hasPermission() = granted

        override suspend fun current() = Coordinates(45.76, 4.84)
    }

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 230) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun viewModel(
        workout: PlannedWorkout,
        savedState: SavedStateHandle = SavedStateHandle(),
        weather: WeatherProvider = UnusedWeatherProvider,
        location: CoarseLocationProvider = NoLocationPermission
    ) = viewModels.track(
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = savedState,
            weatherProvider = weather,
            locationProvider = location,
            intervalsWorkout = workout
        )
    )

    @Test
    fun `complete workout opens straight on the result, without database write`() {
        val vm = viewModel(ride)
        awaitCondition { !vm.state.value.autoCalculating }

        val state = vm.state.value
        assertEquals(SessionStep.RESULT, state.step)
        assertNotNull(state.calculation)
        assertTrue(state.openedOnResult)
        assertEquals(SessionOrigin.INTERVALS, state.form!!.origin.origin)
        assertEquals("92000001", state.form!!.origin.externalId)
        // Travail prévu utilisé (pas de modification), météo par défaut signalée.
        assertEquals(1_620_000.0, state.calculation!!.request.plannedWorkJoules!!, 0.0)
        assertEquals(WeatherSource.NONE, state.form!!.weatherSource)
        // CA7 : rien en base avant « Enregistrer ».
        assertTrue(runBlocking { sessions.sessions().first() }.isEmpty())
        // Retour depuis ce résultat : on quitte le parcours (accueil), pas le formulaire.
        assertFalse(vm.back())
    }

    @Test
    fun `weather is fetched first when the position is already allowed, not otherwise`() {
        val weather = FakeWeather()
        val vm = viewModel(ride, weather = weather, location = FakeLocation(granted = true))
        awaitCondition { !vm.state.value.autoCalculating }
        assertEquals(1, weather.calls)
        assertEquals(WeatherSource.AUTO, vm.state.value.form!!.weatherSource)
        assertEquals(14.0, vm.state.value.calculation!!.hydration.conditions.temperatureCelsius, 0.0)

        val noPermission = FakeWeather()
        val other = viewModel(ride, weather = noPermission, location = FakeLocation(granted = false))
        awaitCondition { !other.state.value.autoCalculating }
        assertEquals(0, noPermission.calls)
        assertEquals(SessionStep.RESULT, other.state.value.step)
    }

    @Test
    fun `incomplete workout opens the prefilled form with the missing field flagged`() {
        val vm = viewModel(runWithoutDuration)
        awaitCondition { vm.state.value.form != null && !vm.state.value.autoCalculating }

        val state = vm.state.value
        assertEquals(SessionStep.FORM, state.step)
        assertNull(state.calculation)
        assertTrue(state.showErrors)
        assertTrue(state.intervals.incomplete)
        assertEquals(SessionField.DURATION, state.firstErrorField)
        assertEquals(1, state.errorFocusRequest)
        assertEquals(Sport.RUNNING, state.form!!.sport)
    }

    @Test
    fun `calculation refused by the engine opens the form with the banner`() {
        val vm = viewModel(ride.copy(durationMinutes = 10_000))
        awaitCondition { vm.state.value.form != null && !vm.state.value.autoCalculating }

        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertTrue(vm.state.value.intervals.incomplete)
        assertFalse(vm.state.value.openedOnResult)
        assertEquals(SessionField.DURATION, vm.state.value.firstErrorField)
    }

    @Test
    fun `ride with IF but no profile FTP opens the form`() {
        runBlocking { profiles.update { it.copy(ftpW = null) } }
        val vm = viewModel(ride)
        awaitCondition { vm.state.value.form != null && !vm.state.value.autoCalculating }

        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertTrue(vm.state.value.intervals.incomplete)
    }

    @Test
    fun `edit parameters opens the form, a new duration drops the planned work (BUG-024)`() {
        val vm = viewModel(ride)
        awaitCondition { !vm.state.value.autoCalculating }

        vm.editParameters()
        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertFalse(vm.state.value.openedOnResult)
        vm.edit { it.copy(durationHoursText = "3", durationMinutesText = "0") }
        vm.calculate()

        assertEquals(SessionStep.RESULT, vm.state.value.step)
        assertNull(vm.state.value.calculation!!.request.plannedWorkJoules)
        // Le résultat ramène désormais au formulaire.
        assertTrue(vm.back())
        assertEquals(SessionStep.FORM, vm.state.value.step)
    }

    @Test
    fun `save creates one Intervals session with the external id`() {
        val vm = viewModel(ride)
        awaitCondition { !vm.state.value.autoCalculating }

        vm.save()
        awaitCondition { vm.state.value.saveStatus == SaveStatus.SAVED }
        vm.save()

        val saved = runBlocking { sessions.sessions().first() }.single()
        assertEquals(SessionOrigin.INTERVALS, saved.origin)
        assertEquals("92000001", saved.originExternalId)
        assertEquals("Sortie longue Z2", saved.originName)
    }

    @Test
    fun `restored after process death keeps the result without recalculating from the home list`() {
        val savedState = SavedStateHandle()
        val first = viewModel(ride, savedState)
        awaitCondition { !first.state.value.autoCalculating }

        val restored = viewModel(runWithoutDuration, savedState)
        awaitCondition { restored.state.value.form != null && !restored.state.value.autoCalculating }

        assertEquals(SessionStep.RESULT, restored.state.value.step)
        assertEquals("92000001", restored.state.value.form!!.origin.externalId)
        assertTrue(restored.state.value.openedOnResult)
    }

    @Test
    fun `result screen shows the Intervals source, the default weather and the actions`() {
        val vm = viewModel(ride)
        awaitCondition { !vm.state.value.autoCalculating }
        var composed = 0L
        composeRule.setContent {
            FuelTheme { NewSessionRoute(vm, onExit = {}, onCompose = { composed = it }) }
        }

        // Jour et heure affichés dans le fuseau du téléphone : seul le début du bandeau est vérifié.
        // BUG-118 : le nom est en titre, le bandeau donne la source et le départ.
        composeRule.onNodeWithText("Sortie longue Z2").assertIsDisplayed()
        composeRule.onNodeWithText("Depuis Intervals.icu · ", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.result_weather_unknown, "20", "50")).assertExists()
        composeRule.onNodeWithText(text(R.string.result_j_edit)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.result_save)).performClick()
        composeRule.waitFor { vm.state.value.saveStatus == SaveStatus.SAVED }
        composeRule.onNodeWithText(text(R.string.home_compose)).performClick()
        assertEquals(vm.state.value.savedRecord!!.id, composed)
    }

    @Test
    fun `incomplete form shows the banner`() {
        val vm = viewModel(runWithoutDuration)
        awaitCondition { vm.state.value.form != null && !vm.state.value.autoCalculating }
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }

        // Le formulaire défile jusqu'au premier champ à compléter : le bandeau existe en tête.
        composeRule.onNodeWithText("✎ " + text(R.string.intervals_incomplete)).assertExists()
    }
}

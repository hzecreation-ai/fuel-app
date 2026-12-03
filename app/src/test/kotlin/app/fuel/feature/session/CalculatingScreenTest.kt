package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import app.fuel.data.model.IntensityMode
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-054 (CA1, CA2, CA3) à l'écran : pendant un calcul retardé par la météo, « Calculer » devient l'indicateur
 * « Calcul en cours » (désactivé), les champs et « Récupérer la météo » sont désactivés, le retour quitte l'écran.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalculatingScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    /** Première prévision immédiate ; les suivantes attendent [gate]. */
    private class GatedWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            gate?.await()
            return NetworkResult.Success(WeatherForecast(22.0, 60.0, startAt))
        }
    }

    private object Here : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(48.86, 2.35)
    }

    private val weather = GatedWeather()

    private fun text(@StringRes id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        weather.gate?.complete(Unit)
        viewModels.stopAll()
        db.close()
    }

    /** Écran affiché, calcul lancé et retenu par la nouvelle prévision (départ déplacé, BUG-044). */
    private fun calculating(onExit: () -> Unit = {}): Pair<NewSessionViewModel, CompletableDeferred<Unit>> {
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                SessionRepository(db.sessionDao()),
                clock,
                savedState = SavedStateHandle(),
                weatherProvider = weather,
                locationProvider = Here
            )
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = onExit) } }
        composeRule.waitForIdle()
        vm.edit {
            it.copy(
                startTimeText = "10:00",
                durationHoursText = "2",
                durationMinutesText = "30",
                intensityMode = IntensityMode.LEVEL,
                level = IntensityLevel.TEMPO
            )
        }
        vm.fetchWeather()
        vm.edit { it.copy(startTimeText = "14:00") }
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitForIdle()
        assertTrue(vm.state.value.calculating)
        return vm to gate
    }

    @Test
    fun `the button becomes a disabled loading indicator and the fields are disabled`() {
        val (vm, gate) = calculating()

        // CA1 : indicateur à la place du bouton, libellé « Calcul en cours », second appui impossible.
        val busy = composeRule.onNodeWithContentDescription(text(R.string.session_calculating))
        busy.assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.session_calculate)).assertDoesNotExist()

        // CA2 : saisie, choix, météo désactivés.
        composeRule.onNodeWithText(text(R.string.session_start_time)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.session_temperature)).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.weather_fetching)).performScrollTo().assertIsNotEnabled()

        // CA3 : fin du calcul ⇒ résultat affiché.
        gate.complete(Unit)
        composeRule.waitFor { vm.state.value.step == SessionStep.RESULT }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.nutrient_name_carbs)).assertIsDisplayed()
        assertFalse(vm.state.value.calculating)
    }

    @Test
    fun `after the calculation the form is unlocked again`() {
        val (vm, gate) = calculating()
        assertEquals(SessionStep.FORM, vm.state.value.step)
        gate.complete(Unit)
        composeRule.waitFor { !vm.state.value.calculating }
        vm.editParameters()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.session_calculate)).assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo().assertIsEnabled()
    }

    @Test
    fun `back during the calculation leaves the screen without a result`() {
        var exited = false
        val (vm, gate) = calculating(onExit = { exited = true })

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.waitForIdle()
        // BUG-112 (ticket 075) : calcul annulé, puis la saisie non enregistrée demande confirmation avant de sortir.
        assertFalse(exited)
        composeRule.onNodeWithText(text(R.string.session_leave_new_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_leave_quit)).performClick()
        composeRule.waitForIdle()

        assertTrue("retour possible pendant le calcul (CA2)", exited)
        assertFalse(vm.state.value.calculating)
        gate.complete(Unit)
        composeRule.waitForIdle()
        assertEquals(SessionStep.FORM, vm.state.value.step)
    }
}

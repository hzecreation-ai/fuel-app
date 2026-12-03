package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionField
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.assertHoldsFor
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.Config

/**
 * BUG-054 : « Calculer » qui attend la météo bloque l'écran ([NewSessionUiState.calculating]) jusqu'au résultat ou
 * aux erreurs ; second appui, saisie, météo et Intervals.icu sans effet ; le retour annule sans rien enregistrer ;
 * jamais bloqué après la mort du processus. Prévision retenue par une barrière ([ScriptedWeather.gate]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalculatingLockTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    private fun forecast(mean: Double) = WeatherForecast(
        temperatureCelsius = mean,
        relativeHumidityPercent = 60.0,
        forecastTime = Instant.parse("2026-11-25T09:00:00Z"),
        minTemperatureCelsius = mean - 2,
        peakTemperatureCelsius = mean + 4,
        peakRelativeHumidityPercent = 50.0
    )

    /** Réponse retenue tant que [gate] n'est pas ouverte ; [failure] : erreur réseau. */
    private inner class ScriptedWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val calls = mutableListOf<Instant>()
        var gate: CompletableDeferred<Unit>? = null
        var next: WeatherForecast = forecast(21.0)
        var failure: NetworkError? = null

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
            forecastFor(latitude, longitude, startAt, Duration.ZERO)

        override suspend fun forecastFor(
            latitude: Double,
            longitude: Double,
            startAt: Instant,
            duration: Duration
        ): NetworkResult<WeatherForecast> {
            calls += startAt
            val answer = next
            gate?.let {
                gate = null
                it.await()
            }
            return failure?.let { NetworkResult.Failure(it) } ?: NetworkResult.Success(answer)
        }
    }

    private object Here : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(48.86, 2.35)
    }

    private val weather = ScriptedWeather()

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle(), editSessionId: Long? = null) =
        viewModels.track(
            newSessionViewModel(
                profiles,
                sessions,
                clock,
                savedState = handle,
                weatherProvider = weather,
                locationProvider = Here,
                editSessionId = editSessionId
            )
        )

    private fun NewSessionViewModel.form() = requireNotNull(state.value.form)

    private fun NewSessionViewModel.fill() = edit {
        it.copy(
            startTimeText = "10:00",
            durationHoursText = "2",
            durationMinutesText = "30",
            intensityMode = IntensityMode.LEVEL,
            level = IntensityLevel.TEMPO
        )
    }

    /**
     * Prévision de 10:00 reçue, puis départ déplacé à 14:00 : « Calculer » doit d'abord récupérer la nouvelle
     * prévision (BUG-044), retenue ici. Renvoie la barrière à ouvrir.
     */
    private fun NewSessionViewModel.calculateWaitingForForecast(): CompletableDeferred<Unit> {
        fill()
        fetchWeather()
        edit { it.copy(startTimeText = "14:00") }
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        weather.next = forecast(26.0)
        calculate()
        return gate
    }

    @Test
    fun `calculation waiting for the forecast locks the screen until the result`() {
        val vm = viewModel()
        val gate = vm.calculateWaitingForForecast()

        assertTrue("écran bloqué pendant le calcul (CA1)", vm.state.value.calculating)
        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertEquals(WeatherFetch.Loading, vm.state.value.weather)

        gate.complete(Unit)
        awaitCondition { vm.state.value.step == SessionStep.RESULT }

        assertFalse("écran débloqué à la fin (CA3)", vm.state.value.calculating)
        assertEquals(26.0, requireNotNull(vm.state.value.calculation).request.temperatureCelsius!!, 1e-9)
    }

    @Test
    fun `second tap, edits, weather and intervals do nothing during the calculation`() {
        val vm = viewModel()
        val gate = vm.calculateWaitingForForecast()
        val calls = weather.calls.size
        val form = vm.form()

        // CA1 : double appui sans effet ; CA2 : saisie, sport, météo, choix Intervals.icu ignorés.
        vm.calculate()
        vm.edit { it.copy(durationHoursText = "5") }
        vm.selectSport(Sport.RUNNING)
        vm.fetchWeather()
        vm.openIntervals()

        assertEquals(calls, weather.calls.size)
        assertEquals(form, vm.form())
        assertFalse(vm.state.value.intervals.listOpen)

        gate.complete(Unit)
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        assertEquals("un seul calcul, une seule requête", calls, weather.calls.size)
        assertEquals(150.0, requireNotNull(vm.state.value.calculation).durationMinutes, 1e-9)
        assertEquals(Sport.CYCLING, vm.form().sport)
    }

    @Test
    fun `back during the calculation cancels it and saves nothing`() {
        val vm = viewModel()
        val gate = vm.calculateWaitingForForecast()

        // CA2 : le retour reste possible ; sur la saisie, il quitte l'écran (false) après avoir annulé le calcul.
        assertFalse(vm.back())
        assertFalse(vm.state.value.calculating)

        gate.complete(Unit)
        assertHoldsFor("aucun résultat après l'annulation") {
            vm.state.value.step == SessionStep.FORM && vm.state.value.calculation == null
        }

        assertEquals("aucun résultat après l'annulation", SessionStep.FORM, vm.state.value.step)
        assertNull(vm.state.value.calculation)
        assertNull(vm.state.value.savedRecord)
        assertTrue("rien d'enregistré", runBlocking { sessions.sessions().first() }.isEmpty())
    }

    @Test
    fun `weather network error during the calculation unlocks the screen and shows the result`() {
        val vm = viewModel()
        vm.fill()
        vm.fetchWeather()
        vm.edit { it.copy(startTimeText = "14:00") }
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        weather.failure = NetworkError.NoNetwork
        vm.calculate()
        assertTrue(vm.state.value.calculating)

        gate.complete(Unit)
        awaitCondition { !vm.state.value.calculating }

        // CA3 : calcul fait avec les valeurs du formulaire, échec météo signalé.
        assertEquals(SessionStep.RESULT, vm.state.value.step)
        assertTrue(vm.state.value.weather is WeatherFetch.Failed)
    }

    @Test
    fun `invalid form after the wait shows the errors and unlocks the screen (BUG-016 kept)`() {
        val vm = viewModel()
        vm.fill()
        vm.fetchWeather()
        // Départ déplacé et intensité à compléter : la prévision est attendue, puis le calcul est refusé.
        vm.edit { it.copy(startTimeText = "14:00", intensityMode = IntensityMode.IF, intensityFactorText = "") }
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        vm.calculate()
        assertTrue(vm.state.value.calculating)
        val focusBefore = vm.state.value.errorFocusRequest

        gate.complete(Unit)
        awaitCondition { !vm.state.value.calculating }

        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertTrue(vm.state.value.showErrors)
        assertEquals(focusBefore + 1, vm.state.value.errorFocusRequest)
        assertEquals(SessionField.INTENSITY_FACTOR, vm.state.value.firstErrorField)
        // Écran débloqué : la saisie est de nouveau prise en compte.
        vm.edit { it.copy(intensityFactorText = "0,7") }
        assertEquals("0,7", vm.form().intensityFactorText)
    }

    @Test
    fun `process death during the calculation never restores a locked screen`() {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        vm.calculateWaitingForForecast()
        assertTrue(vm.state.value.calculating)

        weather.gate = null
        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))

        assertFalse("jamais bloqué après restauration", restored.state.value.calculating)
        assertEquals(SessionStep.FORM, restored.state.value.step)
        assertEquals("14:00", restored.form().startTimeText)
        restored.calculate()
        awaitCondition { restored.state.value.step == SessionStep.RESULT }
        assertFalse(restored.state.value.calculating)
    }

    @Test
    fun `editing a saved session locks the screen while the forecast loads (023)`() {
        val creation = viewModel()
        creation.fill()
        creation.calculate()
        creation.save()
        awaitCondition { creation.state.value.saveStatus == SaveStatus.SAVED }
        val id = requireNotNull(creation.state.value.savedRecord).id

        val vm = viewModel(editSessionId = id)
        awaitCondition { vm.state.value.form != null }
        assertTrue(vm.state.value.edit.editing)
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        vm.fetchWeather()
        // « Calculer » pendant « Récupérer la météo » : la prévision est attendue, écran bloqué.
        vm.calculate()
        assertTrue(vm.state.value.calculating)
        vm.requestDelete()
        assertFalse("suppression impossible pendant le calcul", vm.state.value.edit.confirmDelete)

        gate.complete(Unit)
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        assertFalse(vm.state.value.calculating)
        assertEquals(21.0, requireNotNull(vm.state.value.calculation).request.temperatureCelsius!!, 1e-9)
    }
}

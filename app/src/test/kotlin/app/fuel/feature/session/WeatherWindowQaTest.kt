package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.feature.session.SessionForm.Companion.prefilled
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA BUG-033 : cas limites de la météo sur la fenêtre départ → fin (durée modifiée pendant une requête, séance à
 * cheval sur minuit, changement d'heure, heure Intervals.icu à 00:30, relances hors ligne, modification d'une
 * séance enregistrée, calcul lancé avant la relance). Les tests des bugs BUG-044 à BUG-047, corrigés,
 * protègent contre leur retour.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeatherWindowQaTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val mainDispatcher = MainDispatcherRule(dispatcher)

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val paris = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), paris)
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 210)

    private fun forecast(mean: Double, peak: Double = mean) = WeatherForecast(
        temperatureCelsius = mean,
        relativeHumidityPercent = 60.0,
        forecastTime = Instant.parse("2026-11-25T09:00:00Z"),
        minTemperatureCelsius = mean - 2,
        peakTemperatureCelsius = peak,
        peakRelativeHumidityPercent = 50.0
    )

    /** Réponses programmables : la première peut être retenue ([gate]) ; ensuite [next] ou [failure]. */
    private inner class ScriptedWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val calls = mutableListOf<Pair<Instant, Duration>>()
        var gate: CompletableDeferred<Unit>? = null
        var next: WeatherForecast = forecast(21.2, peak = 31.0)
        var failure: NetworkError? = null

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
            forecastFor(latitude, longitude, startAt, Duration.ZERO)

        override suspend fun forecastFor(
            latitude: Double,
            longitude: Double,
            startAt: Instant,
            duration: Duration
        ): NetworkResult<WeatherForecast> {
            calls += startAt to duration
            val answer = next
            gate?.let {
                gate = null
                it.await()
            }
            return failure?.let { NetworkResult.Failure(it) } ?: NetworkResult.Success(answer)
        }
    }

    private class GrantedLocation : CoarseLocationProvider {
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

    private fun viewModel() = viewModels.track(
        NewSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = SavedStateHandle(),
            weatherProvider = weather,
            locationProvider = GrantedLocation()
        )
    )

    private fun NewSessionViewModel.form() = requireNotNull(state.value.form)

    private fun NewSessionViewModel.fill(start: String = "10:00", hours: String = "2", minutes: String = "30") = edit {
        it.copy(
            startTimeText = start,
            durationHoursText = hours,
            durationMinutesText = minutes,
            intensityMode = IntensityMode.LEVEL,
            level = IntensityLevel.TEMPO
        )
    }

    private fun advance(millis: Long = 2_000) {
        dispatcher.scheduler.advanceTimeBy(millis)
        dispatcher.scheduler.runCurrent()
    }

    // ---------------------------------------------------------------------------------------------------------
    // Durée modifiée pendant une requête
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `duration changed while the automatic refresh runs - stale answer dropped, new window fetched`() {
        val vm = viewModel()
        vm.fill()
        vm.fetchWeather()

        // Première relance (3 h) retenue ; la durée change encore (4 h) pendant son chargement.
        vm.edit { it.copy(durationHoursText = "3", durationMinutesText = "0") }
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        advance()
        assertEquals(WeatherFetch.Loading, vm.state.value.weather)
        assertEquals(Duration.ofHours(3), weather.calls.last().second)
        weather.next = forecast(15.0)
        vm.edit { it.copy(durationHoursText = "4", durationMinutesText = "0") }
        advance()
        assertEquals(2, weather.calls.size)

        gate.complete(Unit)
        advance()

        // Réponse 3 h ignorée (BUG-020), nouvelle requête pour 4 h, appliquée.
        assertEquals(3, weather.calls.size)
        assertEquals(Duration.ofHours(4), weather.calls.last().second)
        assertEquals("15", vm.form().temperatureText)
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)
        assertEquals("14:00", requireNotNull(vm.form().forecastWindow).summary(paris).to)
    }

    @Test
    fun `duration changed during the very first request - the new window is fetched too`() {
        val vm = viewModel()
        vm.fill()
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        vm.fetchWeather()
        assertEquals(WeatherFetch.Loading, vm.state.value.weather)

        weather.next = forecast(15.0)
        vm.edit { it.copy(durationHoursText = "4", durationMinutesText = "0") }
        gate.complete(Unit)
        dispatcher.scheduler.runCurrent()

        // BUG-020 conservé : la réponse 2 h 30 n'est pas appliquée.
        assertEquals("", vm.form().temperatureText)

        advance()

        // CA3 : « changer la durée relance la récupération », même pendant la 1re requête (BUG-045).
        assertEquals("aucune relance après un changement pendant la 1re requête (BUG-045)", 2, weather.calls.size)
        assertEquals(Duration.ofHours(4), weather.calls.last().second)
        assertEquals("15", vm.form().temperatureText)
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)
    }

    // ---------------------------------------------------------------------------------------------------------
    // Séance de 6 h à cheval sur minuit ; changement d'heure
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `six hour session across midnight asks for the whole night window`() {
        val vm = viewModel()
        vm.fill(start = "21:00", hours = "6", minutes = "0")

        vm.fetchWeather()

        // 21:00 à Paris le 25/11 = 20:00 UTC ; fin le 26/11 à 03:00 (heure de Paris).
        assertEquals(Instant.parse("2026-11-25T20:00:00Z") to Duration.ofHours(6), weather.calls.single())
        val summary = requireNotNull(vm.form().forecastWindow).summary(paris)
        assertEquals("21:00", summary.from)
        assertEquals("03:00", summary.to)
    }

    @Test
    fun `window summary over the spring daylight saving change shows wall clock times`() {
        // 29/03/2026 à Paris : 02:00 → 03:00. Départ 01:00 (00:00 UTC), 3 h réelles ⇒ fin 05:00 heure locale.
        val window = ForecastWindow(
            startMillis = Instant.parse("2026-03-29T00:00:00Z").toEpochMilli(),
            endMillis = Instant.parse("2026-03-29T03:00:00Z").toEpochMilli(),
            minTemperatureCelsius = 4.0,
            maxTemperatureCelsius = 7.4,
            humidityPercent = 81.4
        )

        assertEquals(ForecastWindowSummary("01:00", "05:00", "4–7", "81"), window.summary(paris))
    }

    // ---------------------------------------------------------------------------------------------------------
    // Séance Intervals.icu avec une heure réelle à 00:30
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `intervals event planned at 00_30 keeps its real time, no default message`() {
        // Lecture de `start_date_local` = "2026-11-26T00:30:00" : voir StartTimeDefaultQaTest (module network).
        val workout = PlannedWorkout(
            id = "93000002", name = "Nocturne", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
            start = LocalDateTime.parse("2026-11-26T00:30:00"), durationMinutes = 120, intensityFactor = null,
            level = IntensityLevel.TEMPO, ftpWatts = null, plannedWorkJoules = null, distanceKm = null,
            trainingLoad = null, carbsPerHour = null, missing = emptySet()
        )
        val now = clock.instant()

        val form = SessionForm.initial(
            profile,
            now,
            paris
        ).prefilled(workout.toPrefill(profile, paris), profile, now, paris)

        assertFalse(workout.startTimeDefaulted)
        assertEquals("00:30", form.startTimeText)
        assertFalse(form.startTimeDefaulted)
        assertEquals(Instant.parse("2026-11-25T23:30:00Z").toEpochMilli(), form.startAtMillis(now, paris))
    }

    // ---------------------------------------------------------------------------------------------------------
    // Relance automatique hors ligne
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `offline - one automatic retry per window change, not one per unrelated edit`() {
        val vm = viewModel()
        vm.fill()
        vm.fetchWeather()
        assertEquals(1, weather.calls.size)

        weather.failure = NetworkError.NoNetwork
        vm.edit { it.copy(startTimeText = "11:00") }
        advance()
        assertEquals(2, weather.calls.size)

        // Saisies sans rapport avec la fenêtre (intensité) : la fenêtre n'a pas changé depuis l'échec.
        vm.edit { it.copy(level = IntensityLevel.EASY) }
        advance()
        vm.edit { it.copy(level = IntensityLevel.TEMPO) }
        advance()

        assertEquals(
            "relance météo automatique à chaque saisie hors ligne (BUG-045)",
            2,
            weather.calls.size
        )
    }

    // ---------------------------------------------------------------------------------------------------------
    // Calcul lancé avant la relance (pause de 1,5 s)
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `calculation done before the automatic refresh stays consistent with the form`() {
        val vm = viewModel()
        vm.fill()
        vm.fetchWeather()

        // Départ déplacé puis « Calculer » tout de suite (avant la relance) : calcul sur 21,2 °C, météo MANUAL.
        weather.next = forecast(26.0)
        vm.edit { it.copy(startTimeText = "14:00") }
        vm.calculate()
        assertEquals(SessionStep.RESULT, vm.state.value.step)
        advance()

        val form = vm.form()
        val calculated = requireNotNull(vm.state.value.calculation).request.temperatureCelsius
        // Le formulaire ne doit pas passer en « AUTO » avec d'autres valeurs que celles du résultat affiché.
        assertTrue(
            "résultat calculé à $calculated °C, formulaire passé à ${form.temperatureText} °C " +
                "(${form.weatherSource}) en arrière-plan (BUG-046)",
            form.weatherSource != WeatherSource.AUTO || form.toRequest(profile)?.temperatureCelsius == calculated
        )
    }

    // ---------------------------------------------------------------------------------------------------------
    // Modification d'une séance enregistrée (023 CA3) : départ seul modifié
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `moving only the start of a saved session with a forecast is still a start-only change`() {
        val vm = viewModel()
        vm.fill()
        vm.fetchWeather()
        val saved = requireNotNull(vm.form().toRequest(profile))
        val start = requireNotNull(vm.form().startAtMillis(clock.instant(), paris))
        val record = SavedSessionRecord(1, saved, start)

        // Départ décalé d'une heure, aucune nouvelle prévision (hors ligne, ou avant la relance) : mêmes valeurs.
        val moved = vm.form().copy(startTimeText = "11:00")
        val request = requireNotNull(moved.toRequest(profile))
        assertEquals(saved.temperatureCelsius, request.temperatureCelsius)
        assertEquals(saved.relativeHumidityPercent, request.relativeHumidityPercent)

        val change = SessionEditing.changeOf(
            record,
            request,
            requireNotNull(moved.startAtMillis(clock.instant(), paris))
        )

        // 023 CA3 : départ seul ⇒ horaires de prises conservés ; ici le pic retiré change l'entrée moteur (BUG-044).
        assertEquals(SessionChange.START_ONLY, change)
    }
}

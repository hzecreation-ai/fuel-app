package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionPrecalculator
import app.fuel.domain.toPrefill
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
 * BUG-033 : météo prise au jour et à l'heure de départ (saisie, Intervals.icu, pré-calcul), sur toute la fenêtre
 * départ → fin, relancée quand le départ ou la durée changent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeatherWindowFetchTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val mainDispatcher = MainDispatcherRule(dispatcher)

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val paris = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), paris)

    /** Fenêtre 10:00 → 12:30 : 18–24 °C, moyenne 21,2 °C, 58 % ; heure la plus chaude 31 °C (avertissement). */
    private val windowForecast = WeatherForecast(
        temperatureCelsius = 21.2,
        relativeHumidityPercent = 58.0,
        forecastTime = Instant.parse("2026-11-25T09:00:00Z"),
        minTemperatureCelsius = 18.0,
        peakTemperatureCelsius = 31.0,
        peakRelativeHumidityPercent = 40.0
    )

    private class FakeWeather(val forecast: WeatherForecast) : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val calls = mutableListOf<Pair<Instant, Duration>>()

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
            forecastFor(latitude, longitude, startAt, Duration.ZERO)

        override suspend fun forecastFor(
            latitude: Double,
            longitude: Double,
            startAt: Instant,
            duration: Duration
        ): NetworkResult<WeatherForecast> {
            calls += startAt to duration
            return NetworkResult.Success(forecast)
        }
    }

    private class FakeLocation(var granted: Boolean = true) : CoarseLocationProvider {
        override fun hasPermission() = granted

        override suspend fun current() = Coordinates(48.86, 2.35)
    }

    private val weather = FakeWeather(windowForecast)
    private val location = FakeLocation()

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
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = SavedStateHandle(),
            weatherProvider = weather,
            locationProvider = location
        )
    )

    private fun NewSessionViewModel.form() = requireNotNull(state.value.form)

    /** Formulaire calculable : départ 10:00, 2 h 30, niveau « tempo ». */
    private fun NewSessionViewModel.fillTenToHalfPastTwelve() = edit {
        it.copy(
            startTimeText = "10:00",
            durationHoursText = "2",
            durationMinutesText = "30",
            intensityMode = app.fuel.data.model.IntensityMode.LEVEL,
            level = IntensityLevel.TEMPO
        )
    }

    private fun advancePastRefreshDelay() {
        dispatcher.scheduler.advanceTimeBy(2_000)
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun `forecast covers the whole window from departure to end`() {
        val vm = viewModel()
        vm.fillTenToHalfPastTwelve()

        vm.fetchWeather()

        // 10:00 à Paris = 9:00 UTC ; 2 h 30 de séance.
        assertEquals(Instant.parse("2026-11-25T09:00:00Z") to Duration.ofMinutes(150), weather.calls.single())
        val form = vm.form()
        assertEquals("21,2", form.temperatureText)
        assertEquals("58", form.humidityText)
        assertEquals(WeatherSource.AUTO, form.weatherSource)
        val summary = requireNotNull(form.forecastWindow).summary(paris)
        assertEquals(ForecastWindowSummary("10:00", "12:30", "18–31", "58"), summary)
    }

    @Test
    fun `needs use the weighted mean, heat warning uses the hottest hour`() {
        val vm = viewModel()
        vm.fillTenToHalfPastTwelve()
        vm.fetchWeather()

        val request = requireNotNull(vm.form().toRequest(UserProfile(mainSport = Sport.CYCLING, ftpW = 210)))
        assertEquals(21.2, requireNotNull(request.temperatureCelsius), 1e-9)
        assertEquals(31.0, requireNotNull(request.peakTemperatureCelsius), 1e-9)
        vm.calculate()
        val hydration = requireNotNull(vm.state.value.calculation).hydration
        assertTrue(WarningCode.HEAT_STRESS in hydration.warnings)
        assertEquals(21.2, hydration.conditions.temperatureCelsius, 1e-9)

        // Valeur saisie à la main : plus de pic de prévision.
        vm.edit { it.withManualTemperature("20") }
        val manual = requireNotNull(vm.form().toRequest(UserProfile(mainSport = Sport.CYCLING, ftpW = 210)))
        assertNull(manual.peakTemperatureCelsius)
    }

    @Test
    fun `changing the duration fetches again for the new window`() {
        val vm = viewModel()
        vm.fillTenToHalfPastTwelve()
        vm.fetchWeather()

        vm.edit { it.copy(durationHoursText = "4", durationMinutesText = "0") }
        // Tout de suite : plus « AUTO » (BUG-019 conservé), pas encore de requête (pause de saisie).
        assertTrue(vm.form().forecastOutdated)
        assertEquals(WeatherSource.MANUAL, vm.form().weatherSource)
        assertEquals(1, weather.calls.size)

        advancePastRefreshDelay()

        assertEquals(Instant.parse("2026-11-25T09:00:00Z") to Duration.ofHours(4), weather.calls.last())
        assertEquals(2, weather.calls.size)
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)
        assertEquals("14:00", requireNotNull(vm.form().forecastWindow).summary(paris).to)
    }

    @Test
    fun `changing the departure fetches again once typing pauses`() {
        val vm = viewModel()
        vm.fillTenToHalfPastTwelve()
        vm.fetchWeather()

        // Saisie chiffre par chiffre : une seule requête, pour l'heure finale.
        vm.edit { it.copy(startTimeText = "1") }
        vm.edit { it.copy(startTimeText = "14") }
        vm.edit { it.copy(startTimeText = "14:30") }
        advancePastRefreshDelay()

        assertEquals(2, weather.calls.size)
        assertEquals(Instant.parse("2026-11-25T13:30:00Z"), weather.calls.last().first)
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)
    }

    @Test
    fun `no refetch without location permission, nor when back to the original window`() {
        val vm = viewModel()
        vm.fillTenToHalfPastTwelve()
        vm.fetchWeather()

        vm.edit { it.copy(startTimeText = "11:00") }
        vm.edit { it.copy(startTimeText = "10:00") }
        advancePastRefreshDelay()
        assertEquals(1, weather.calls.size)
        assertEquals(WeatherSource.AUTO, vm.form().weatherSource)

        location.granted = false
        vm.edit { it.copy(startTimeText = "11:00") }
        advancePastRefreshDelay()
        assertEquals(1, weather.calls.size)
        assertTrue(vm.form().forecastOutdated)
    }

    @Test
    fun `intervals time is read in the local timezone`() {
        val workout = workout(LocalDateTime.parse("2026-11-26T07:00:00"))
        val profile = UserProfile(mainSport = Sport.CYCLING)
        val newYork = ZoneId.of("America/New_York")
        val now = Instant.parse("2026-11-25T15:00:00Z")

        val form = SessionForm.initial(
            profile,
            now,
            newYork
        ).prefilled(workout.toPrefill(profile, newYork), profile, now, newYork)

        // 7 h à New York (UTC−5) = 12 h UTC, et non 7 h UTC ni l'heure courante.
        assertEquals(Instant.parse("2026-11-26T12:00:00Z").toEpochMilli(), form.startAtMillis(now, newYork))
        assertFalse(form.startTimeDefaulted)
    }

    @Test
    fun `all-day intervals event asks for the time in the form, the home precalculation keeps 09_00`() {
        val workout = workout(LocalDateTime.parse("2026-11-26T09:00:00"), defaulted = true)
        val profile = UserProfile(mainSport = Sport.CYCLING)
        val now = clock.instant()
        val initial = SessionForm.initial(profile, now, paris)

        // BUG-154 : formulaire ⇒ heure vide, signalée, pas de départ tant qu'elle n'est pas saisie.
        val asked = initial.prefilled(workout.toPrefill(profile, paris), profile, now, paris)
        assertEquals("", asked.startTimeText)
        assertTrue(asked.startTimeDefaulted)
        assertNull(asked.startAtMillis(now, paris))
        assertFalse(asked.copy(startTimeText = "08:30").startTimeDefaulted)

        // Pré-calcul de l'accueil (consultation, BUG-115) : départ par défaut 09:00 gardé (BUG-033).
        val form = initial.prefilled(workout.toPrefill(profile, paris), profile, now, paris, askUnknownTime = false)
        assertEquals("09:00", form.startTimeText)
        assertTrue(form.startTimeDefaulted)
        assertEquals(Instant.parse("2026-11-26T08:00:00Z").toEpochMilli(), form.startAtMillis(now, paris))
        assertFalse(form.copy(startTimeText = "08:30").startTimeDefaulted)
    }

    @Test
    fun `home precalculation uses the same window`() {
        val precalculator = SessionPrecalculator(weather, location, clock = clock, dispatcher = Dispatchers.Unconfined)
        val profile = runBlocking { profiles.profile.first() }
        val ride = workout(LocalDateTime.parse("2026-11-26T09:30:00"))

        runBlocking { precalculator.precompute(listOf(ride), profile) }

        assertEquals(Instant.parse("2026-11-26T08:30:00Z") to Duration.ofMinutes(150), weather.calls.single())
        val precomputed = requireNotNull(precalculator.get(ride, profile, SessionCalculator().parameters))
        assertEquals(WeatherSource.AUTO, precomputed.form.weatherSource)
        assertTrue(WarningCode.HEAT_STRESS in precomputed.calculation.hydration.warnings)
    }

    private fun workout(start: LocalDateTime, defaulted: Boolean = false) = PlannedWorkout(
        id = "93000001", name = "Sortie", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = start, durationMinutes = 150, intensityFactor = null, level = IntensityLevel.TEMPO, ftpWatts = null,
        plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null, missing = emptySet(),
        startTimeDefaulted = defaulted
    )
}

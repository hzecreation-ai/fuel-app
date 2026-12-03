package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionPrecalculator
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.robolectric.annotation.Config

/** Ticket 025 : pré-calcul des séances de l'accueil (cache, invalidation, ouverture immédiate). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SessionPrecalculatorTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()

    // Profil tel que relu par le dépôt (celui que reçoivent l'accueil et le parcours).
    private lateinit var profile: UserProfile
    private var nowMillis = Instant.parse("2026-11-25T08:07:00Z").toEpochMilli()
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("Europe/Paris")

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = Instant.ofEpochMilli(nowMillis)
    }

    private val ride = PlannedWorkout(
        id = "92000001", name = "Sortie longue Z2", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.parse("2026-11-26T09:30:00"), durationMinutes = 150, intensityFactor = 0.72,
        level = IntensityLevel.EASY, ftpWatts = 250, plannedWorkJoules = 1_620_000.0, distanceKm = null,
        trainingLoad = null, carbsPerHour = null, missing = emptySet()
    )
    private val incomplete = ride.copy(id = "92000006", durationMinutes = null, missing = setOf(MissingField.DURATION))

    private class FakeWeather(var fail: Boolean = false) : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        var calls = 0

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            calls++
            return if (fail) {
                NetworkResult.Failure(NetworkError.NoNetwork)
            } else {
                NetworkResult.Success(WeatherForecast(14.0, 70.0, startAt))
            }
        }
    }

    private class FakeLocation(var granted: Boolean = true, val hang: Boolean = false) : CoarseLocationProvider {
        var calls = 0

        override fun hasPermission() = granted

        override suspend fun current(): Coordinates {
            calls++
            if (hang) awaitCancellation()
            return Coordinates(45.76, 4.84)
        }
    }

    private val weather = FakeWeather()
    private val location = FakeLocation()
    private val precalculator =
        SessionPrecalculator(weather, location, clock = clock, dispatcher = Dispatchers.Unconfined)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 230) } }
        profile = runBlocking { profiles.profile.first() }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun precompute(vararg workouts: PlannedWorkout) =
        runBlocking { precalculator.precompute(workouts.toList(), profile) }

    private fun cached(
        workout: PlannedWorkout = ride,
        with: UserProfile = profile,
        parameters: EngineParameters = EngineParameters.DEFAULT
    ) = precalculator.get(workout, with, parameters)

    @Test
    fun `complete workouts are computed with the forecast, incomplete ones are skipped`() {
        precompute(ride, incomplete)

        val result = cached()
        assertNotNull(result)
        assertEquals(WeatherSource.AUTO, result!!.form.weatherSource)
        assertEquals(14.0, result.calculation.hydration.conditions.temperatureCelsius, 0.0)
        assertNull(cached(incomplete))
        // Une seule position et une prévision ; une nouvelle passe ne refait aucune requête (cache valide).
        precompute(ride, incomplete)
        assertEquals(1, location.calls)
        assertEquals(1, weather.calls)
    }

    @Test
    fun `cache is invalidated when workout, profile, engine parameters, permission or age change`() {
        precompute(ride)
        assertNotNull(cached())

        assertNull(cached(ride.copy(durationMinutes = 120)))
        assertNull(cached(with = profile.copy(weightKg = 70.0)))
        val otherParameters = EngineParameters.DEFAULT.copy(
            hydration = EngineParameters.DEFAULT.hydration.let { h ->
                h.copy(baseSweatRateMlPerHourByProfile = h.baseSweatRateMlPerHourByProfile.mapValues { it.value + 1 })
            }
        )
        assertNull(cached(parameters = otherParameters))
        location.granted = false
        assertNull(cached())
        location.granted = true
        assertNotNull(cached())
        nowMillis += SessionPrecalculator.MAX_AGE_MS
        assertNull(cached())
        nowMillis -= SessionPrecalculator.MAX_AGE_MS
        // Séance disparue de la liste, puis déconnexion : oubliée.
        precompute()
        assertNull(cached())
        precompute(ride)
        precalculator.clear()
        assertNull(cached())
    }

    @Test
    fun `saved workouts are not computed but their precomputation is kept (BUG-075)`() {
        val other = ride.copy(id = "92000003", start = LocalDateTime.parse("2026-11-25T18:00:00"))
        precompute(ride)
        val calls = weather.calls

        // Séance enregistrée : gardée telle quelle ; autre séance enregistrée jamais calculée : rien de calculé.
        runBlocking { precalculator.precompute(listOf(ride, other), profile, saved = setOf(ride.id, other.id)) }
        assertNotNull(cached())
        assertNull(cached(other))
        assertEquals(calls, weather.calls)

        // Supprimée (plus enregistrée) : la même passe réutilise le pré-calcul, sans nouvelle prévision.
        runBlocking { precalculator.precompute(listOf(ride, other), profile, saved = setOf(other.id)) }
        assertNotNull(cached())
        assertEquals(calls, weather.calls)

        // Sortie de la liste : oubliée, enregistrée ou non.
        runBlocking { precalculator.precompute(listOf(other), profile, saved = setOf(other.id)) }
        assertNull(cached())
    }

    @Test
    fun `weather failure is not cached`() {
        weather.fail = true
        precompute(ride)
        assertNull(cached())
    }

    @Test
    fun `precomputed workout opens immediately on the result, without location or forecast`() {
        precompute(ride)
        val hanging = FakeLocation(hang = true)
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                sessions,
                clock,
                savedState = SavedStateHandle(),
                weatherProvider = weather,
                locationProvider = hanging,
                intervalsWorkout = ride,
                precalculator = precalculator
            )
        )
        // Pas d'attente de la position (bloquée ici) : le résultat arrive dès la lecture du profil.
        runBlocking { withTimeout(2_000) { vm.state.first { it.step == SessionStep.RESULT } } }

        val state = vm.state.value
        assertEquals(SessionStep.RESULT, state.step)
        assertFalse(state.autoCalculating)
        assertTrue(state.openedOnResult)
        assertEquals(WeatherSource.AUTO, state.form!!.weatherSource)
        assertEquals(cached()!!.calculation, state.calculation)
        assertEquals(0, hanging.calls)
        assertEquals(1, weather.calls)
        assertFalse(state.hasUnsavedChanges)
    }

    @Test
    fun `without precomputation the on-demand calculation still runs`() {
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                sessions,
                clock,
                savedState = SavedStateHandle(),
                weatherProvider = weather,
                locationProvider = location,
                intervalsWorkout = ride,
                precalculator = precalculator
            )
        )
        runBlocking { vm.state.first { it.form != null && !it.autoCalculating } }
        assertEquals(SessionStep.RESULT, vm.state.value.step)
        assertEquals(1, weather.calls)
    }
}

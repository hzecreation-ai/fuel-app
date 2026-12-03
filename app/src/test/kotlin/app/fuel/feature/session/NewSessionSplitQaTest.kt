package app.fuel.feature.session

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.Sport
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.repository.PlannedWorkoutSource
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.NoLocationPermission
import app.fuel.testing.TestClocks
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA du ticket 091 (découpage du ViewModel « Nouvelle séance ») : le ViewModel câble bien ses contrôleurs.
 * - Remplace le test retiré de `WeatherFetchTest` : le bouton météo est toujours proposé, et sans permission de
 *   localisation rien n'est demandé au fournisseur (message « permission refusée »).
 * - Liste Intervals.icu proposée en « Nouvelle séance », jamais en « Modifier la séance » (comme l'appli avant 091).
 * - Prévision et saisie faite pendant le chargement : la saisie l'emporte (BUG-020), via l'état partagé.
 */
@RunWith(RobolectricTestRunner::class)
class NewSessionSplitQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = TestClocks.fixed()

    private class ConnectedSource : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)
        var requests = 0

        override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
            requests++
            return NetworkResult.Success(emptyList())
        }
    }

    private inner class CountingWeather(val pending: CompletableDeferred<NetworkResult<WeatherForecast>>? = null) :
        WeatherProvider {
        var calls = 0
        override val attributionUrl = "https://open-meteo.com/"

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            calls++
            return pending?.await() ?: NetworkResult.Success(WeatherForecast(31.0, 40.0, clock.instant()))
        }
    }

    private object Here : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(45.0, 5.0)
    }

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

    @Test
    fun `the weather button is always offered, and without permission the provider is never called`() {
        val weather = CountingWeather()
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                sessions,
                clock,
                weatherProvider = weather,
                locationProvider = NoLocationPermission
            )
        )
        awaitCondition("formulaire prêt") { vm.state.value.form != null }

        assertTrue(vm.state.value.weatherAvailable)
        assertEquals("https://open-meteo.com/", vm.weatherAttributionUrl)
        vm.edit { it.copy(durationHoursText = "2") }
        vm.fetchWeather()

        val failed = vm.state.value.weather as? WeatherFetch.Failed
        assertEquals(WeatherFailure.PERMISSION_DENIED, failed?.failure)
        assertEquals(0, weather.calls)
    }

    @Test
    fun `the Intervals list is offered in a new session but never while editing a saved session`() {
        val source = ConnectedSource()
        val repository = UpcomingWorkoutsRepository(source, clock::millis)
        val fresh = viewModels.track(newSessionViewModel(profiles, sessions, clock, upcomingWorkouts = repository))
        awaitCondition("liste proposée") { fresh.state.value.intervals.available }
        fresh.openIntervals()
        assertTrue(fresh.state.value.intervals.listOpen)
        assertTrue(fresh.back())
        assertFalse(fresh.state.value.intervals.listOpen)

        // Séance enregistrée à modifier, même compte connecté : pas de liste (route de modification, ticket 023).
        fresh.edit { it.copy(durationHoursText = "1", intensityFactorText = "0,70") }
        fresh.calculate()
        fresh.save()
        awaitCondition("séance enregistrée") { fresh.state.value.savedRecord != null && !fresh.state.value.saving }
        val id = fresh.state.value.savedRecord!!.id
        val requestsBefore = source.requests

        val editing = viewModels.track(
            newSessionViewModel(profiles, sessions, clock, upcomingWorkouts = repository, editSessionId = id)
        )
        awaitCondition("séance relue") { editing.state.value.form != null }
        editing.openIntervals()
        editing.refreshIntervals()

        assertFalse(editing.state.value.intervals.available)
        assertFalse(editing.state.value.intervals.listOpen)
        assertEquals(requestsBefore, source.requests)
    }

    @Test
    fun `a temperature typed while the forecast loads wins over it (BUG-020, shared state)`() {
        val pending = CompletableDeferred<NetworkResult<WeatherForecast>>()
        val weather = CountingWeather(pending)
        val vm = viewModels.track(
            newSessionViewModel(profiles, sessions, clock, weatherProvider = weather, locationProvider = Here)
        )
        awaitCondition("formulaire prêt") { vm.state.value.form != null }
        vm.edit { it.copy(durationHoursText = "2") }
        vm.fetchWeather()
        awaitCondition("prévision demandée") { weather.calls == 1 }
        assertEquals(WeatherFetch.Loading, vm.state.value.weather)

        vm.edit { it.copy(temperatureText = "12") }
        pending.complete(NetworkResult.Success(WeatherForecast(31.0, 40.0, clock.instant())))
        awaitCondition("prévision reçue") { vm.state.value.weather != WeatherFetch.Loading }

        assertEquals("12", vm.state.value.form!!.temperatureText)
    }
}

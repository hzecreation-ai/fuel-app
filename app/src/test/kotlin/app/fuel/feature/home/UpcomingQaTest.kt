package app.fuel.feature.home

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.session.NewSessionViewModel
import app.fuel.feature.session.PlannedWorkoutSource
import app.fuel.feature.session.SessionStep
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.NoLocationPermission
import app.fuel.testing.UnusedWeatherProvider
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA ticket 022 : exactitude du calcul direct (mêmes entrées que le formulaire du 018) et cycle de vie du cache
 * des séances à venir. Les tests `@Ignore` documentent des bugs ouverts : retirer l'annotation une fois corrigé.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpcomingQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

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
    private val run = ride.copy(
        id = "92000007", name = "Footing", typeLabel = "Run", sport = Sport.RUNNING, durationMinutes = 60,
        intensityFactor = null, level = IntensityLevel.EASY, ftpWatts = null, plannedWorkJoules = null
    )

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 230, weightKg = 70.0) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun viewModel(
        workout: PlannedWorkout? = null,
        weather: WeatherProvider = UnusedWeatherProvider,
        location: CoarseLocationProvider = NoLocationPermission
    ) = viewModels.track(
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = SavedStateHandle(),
            weatherProvider = weather,
            locationProvider = location,
            intervalsWorkout = workout
        )
    )

    /** Parcours du 018 : formulaire, « Choisir une séance Intervals.icu », puis « Calculer ». */
    private fun formCalculation(workout: PlannedWorkout): NewSessionViewModel {
        val vm = viewModel()
        awaitCondition { vm.state.value.form != null }
        vm.pickWorkout(workout)
        vm.calculate()
        assertEquals(SessionStep.RESULT, vm.state.value.step)
        return vm
    }

    private fun directCalculation(workout: PlannedWorkout): NewSessionViewModel {
        val vm = viewModel(workout)
        awaitCondition { !vm.state.value.autoCalculating }
        assertEquals(SessionStep.RESULT, vm.state.value.step)
        return vm
    }

    @Test
    fun `QA-I01 direct result equals the 018 form result for a ride with IF and planned work`() {
        val direct = directCalculation(ride).state.value
        val form = formCalculation(ride).state.value

        assertEquals(form.form, direct.form)
        assertEquals(form.calculation, direct.calculation)
        assertEquals(form.calculationStartAtMillis, direct.calculationStartAtMillis)
        // Travail prévu Intervals utilisé tel quel (pas de modification : BUG-024 non concerné).
        assertEquals(1_620_000.0, direct.calculation!!.request.plannedWorkJoules!!, 0.0)
    }

    @Test
    fun `QA-I02 direct result equals the 018 form result for a run with a level`() {
        val direct = directCalculation(run).state.value
        val form = formCalculation(run).state.value

        assertEquals(form.calculation, direct.calculation)
        assertEquals(SessionOrigin.INTERVALS, direct.form!!.origin.origin)
        assertEquals("92000007", direct.form!!.origin.externalId)
    }

    @Test
    fun `QA-I03 weather failure with position allowed still opens the result, default weather flagged`() {
        val failing = object : WeatherProvider {
            override val attributionUrl = "https://open-meteo.com/"

            override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
                NetworkResult.Failure(NetworkError.NoNetwork)
        }
        val location = object : CoarseLocationProvider {
            override fun hasPermission() = true

            override suspend fun current() = Coordinates(45.76, 4.84)
        }
        val vm = viewModel(ride, weather = failing, location = location)
        awaitCondition { !vm.state.value.autoCalculating }

        assertEquals(SessionStep.RESULT, vm.state.value.step)
        assertEquals(WeatherSource.NONE, vm.state.value.form!!.weatherSource)
        assertNotNull(vm.state.value.calculation)
    }

    @Test
    fun `QA-I04 forecast at the planned start is applied before the calculation`() {
        val starts = mutableListOf<Instant>()
        val weather = object : WeatherProvider {
            override val attributionUrl = "https://open-meteo.com/"

            override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
                NetworkResult.Success(WeatherForecast(30.0, 40.0, startAt)).also { starts += startAt }
        }
        val location = object : CoarseLocationProvider {
            override fun hasPermission() = true

            override suspend fun current() = Coordinates(45.76, 4.84)
        }
        val vm = viewModel(ride, weather = weather, location = location)
        awaitCondition { !vm.state.value.autoCalculating }

        // 26/11 9:30 heure de Paris = 8:30 UTC.
        assertEquals(listOf(Instant.parse("2026-11-26T08:30:00Z")), starts)
        assertEquals(30.0, vm.state.value.calculation!!.hydration.conditions.temperatureCelsius, 0.0)
        assertEquals(WeatherSource.AUTO, vm.state.value.form!!.weatherSource)
    }

    /** Source dont la requête ne se termine jamais (réseau lent), pour simuler l'annulation de l'appelant. */
    private class HangingSource : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)
        var calls = 0
        val never = CompletableDeferred<NetworkResult<List<PlannedWorkout>>>()

        override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
            calls++
            return never.await()
        }
    }

    @Test
    fun `QA-I05 a cancelled request does not leave the section loading nor block the next automatic load`() = runTest {
        val source = HangingSource()
        var now = 1_000_000L
        val repository = UpcomingWorkoutsRepository(source, nowMillis = { now })

        // Requête lancée par un HomeViewModel détruit avant la réponse (viewModelScope annulé).
        val job = launch(Dispatchers.Default) { repository.refresh() }
        while (source.calls == 0) yield()
        job.cancel()
        job.join()

        assertFalse("la section ne doit pas rester en chargement", repository.state.value.loading)
        now += 5_000
        repository.refreshInBackground()
        assertEquals("le chargement automatique suivant doit partir", 2, source.calls)
    }

    private fun UpcomingWorkoutsRepository.refreshInBackground() = runBlocking {
        val job = launch(Dispatchers.Default) { refresh() }
        // Attente de la fin (sans scrutation) ; au-delà d'1 s, le chargement est abandonné comme avant.
        withTimeoutOrNull(1_000) { job.join() } ?: job.cancel()
    }
}

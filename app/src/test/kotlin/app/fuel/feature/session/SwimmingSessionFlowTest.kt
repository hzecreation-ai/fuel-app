package app.fuel.feature.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.ReplanResult
import app.fuel.domain.ReplanWeather
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionEditing
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionOriginInfo
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionPrecalculator
import app.fuel.domain.SessionPrefill
import app.fuel.domain.SessionReplanner
import app.fuel.domain.SessionRequest
import app.fuel.domain.StartDay
import app.fuel.domain.storedRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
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
import org.robolectric.annotation.Config

/**
 * Ticket 084-e (CA4, CA5, CA7) : séance de natation dans le parcours de saisie (ViewModel), modification (023),
 * replanification (053) et pré-calcul de l'accueil (025), sur une base Room en mémoire. Le parcours est ouvert avec le
 * sport fixé (pré-remplissage ; au 084-e, la natation était masquée des listes, D6, visible depuis le 084-j).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwimmingSessionFlowTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private lateinit var profile: UserProfile
    private val zone = ZoneId.of("Europe/Paris")

    // Mardi 1er décembre 2026, 12:00 à Paris.
    private val clock = Clock.fixed(Instant.parse("2026-12-01T11:00:00Z"), zone)
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    /** Prévision et position comptées : un sport d'eau ne doit jamais les demander. */
    private class CountingWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        var calls = 0

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
            NetworkResult.Success(WeatherForecast(30.0, 50.0, startAt)).also { calls++ }
    }

    private class CountingLocation : CoarseLocationProvider {
        var calls = 0

        override fun hasPermission() = true

        override suspend fun current(): Coordinates = Coordinates(45.76, 4.84).also { calls++ }
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { clock.millis() })
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0) } }
        profile = runBlocking { profiles.profile.first() }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun at(day: Int, month: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    /** Eau libre 3 h, Tempo, eau 22 °C en combinaison, ravitaillement prévu (exemple de la maquette 084-a). */
    private val openWater = SessionForm(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        level = IntensityLevel.TEMPO,
        startDay = StartDay.TOMORROW,
        startTimeText = "08:00",
        durationHoursText = "3",
        durationMinutesText = "0",
        waterVenue = WaterVenue.OPEN_WATER,
        waterTemperatureText = "22",
        wetsuit = true,
        feedSupport = true
    )

    private fun saved(form: SessionForm, start: Long, weather: WeatherSource = WeatherSource.NONE): Long {
        val request = form.toRequest(profile)!!
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        return runBlocking { sessions.create(calculation.toSessionEntity(start, weather, SessionOriginInfo())) }
    }

    @Test
    fun `the view model computes and saves a swimming session opened with the sport set (CA7)`() {
        val weather = CountingWeather()
        val location = CountingLocation()
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                sessions,
                clock,
                prefill = SessionPrefill(sport = waterSport),
                weatherProvider = weather,
                locationProvider = location
            )
        )
        val initial = vm.state.value.form!!
        assertEquals(waterSport, initial.sport)
        assertEquals(WaterVenue.POOL, initial.venue)
        assertEquals(IntensityMode.LEVEL, initial.intensityMode)

        vm.edit {
            it.withWaterVenue(WaterVenue.OPEN_WATER)
                .copy(
                    durationHoursText = "3",
                    durationMinutesText = "0",
                    feedSupport = true,
                    waterTemperatureText = "45"
                )
        }
        vm.calculate()
        // Hors bornes : texte de l'erreur du moteur sous le champ, saisie gardée, pas de résultat.
        assertEquals(listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE), vm.state.value.engineErrors)
        assertEquals(SessionField.WATER_TEMPERATURE, vm.state.value.firstErrorField)
        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertEquals("45", vm.state.value.form!!.waterTemperatureText)

        vm.edit { it.copy(waterTemperatureText = "22") }
        vm.calculate()
        assertEquals(SessionStep.RESULT, vm.state.value.step)
        val calculation = vm.state.value.calculation!!
        assertEquals(IntakesDuringEffort.Allowed, calculation.intakesDuring)
        assertEquals(WaterVenue.OPEN_WATER, calculation.request.waterVenue)
        assertEquals(22.0, calculation.request.waterTemperatureCelsius!!, 0.0)
        assertTrue(calculation.request.feedSupport)
        assertNull(calculation.request.temperatureCelsius)

        vm.save()
        awaitCondition("séance enregistrée") { !vm.state.value.saving && vm.state.value.savedRecord != null }
        val row = runBlocking { sessions.sessions().first() }.single()
        assertEquals(WaterVenue.OPEN_WATER, row.waterVenue)
        assertEquals(22.0, row.waterTempC!!, 0.0)
        assertEquals(true, row.feedSupport)
        assertEquals(WeatherSource.NONE, row.weatherSource)
        // Ni position ni prévision pour un sport d'eau, même avec la permission.
        assertEquals(0, weather.calls)
        assertEquals(0, location.calls)
    }

    @Test
    fun `editing a saved swimming session reads the water fields back and keeps them (CA5)`() {
        val id = saved(openWater, at(2, 12, 8, 0))
        val entity = runBlocking { sessions.get(id)!! }

        val form = SessionEditing.formOf(entity, hasFtp = true, clock.instant(), zone)
        assertEquals(waterSport, form.sport)
        assertEquals(WaterVenue.OPEN_WATER, form.venue)
        assertEquals("22", form.waterTemperatureText)
        assertTrue(form.wetsuit)
        assertTrue(form.feedSupport)
        // Même entrée moteur : « Séance enregistrée » tant que rien ne change.
        assertEquals(entity.storedRequest(), form.toRequest(profile))

        // Entrée figée illisible : reconstruite depuis les colonnes (084-d), eau comprise.
        val rebuilt = entity.copy(inputsJson = "").storedRequest()
        assertEquals(WaterVenue.OPEN_WATER, rebuilt.waterVenue)
        assertEquals(22.0, rebuilt.waterTemperatureCelsius!!, 0.0)
        assertTrue(rebuilt.wetsuit)
        assertTrue(rebuilt.feedSupport)

        // Le parcours « Modifier la séance » ouvre le même formulaire.
        val vm = viewModels.track(newSessionViewModel(profiles, sessions, clock, editSessionId = id))
        awaitCondition("séance relue") { vm.state.value.form != null && !vm.state.value.edit.loading }
        assertEquals(form, vm.state.value.form)
        assertFalse(SessionFormLayout.confirmsLeave(vm.state.value))
    }

    @Test
    fun `a pool session without water setting is edited back to the pool with the default (CA5)`() {
        val pool = openWater.copy(waterVenue = WaterVenue.POOL, waterTemperatureText = "", wetsuit = false)
        val id = saved(pool, at(2, 12, 7, 0))
        val form = SessionEditing.formOf(runBlocking { sessions.get(id)!! }, hasFtp = true, clock.instant(), zone)
        assertEquals(WaterVenue.POOL, form.venue)
        assertEquals("", form.waterTemperatureText)
        assertFalse(form.wetsuit)
        assertFalse(form.feedSupport)
        assertFalse(form.waterSettingsCustom)
    }

    @Test
    fun `replanning a swimming session keeps its water conditions, without any forecast (CA5)`() = runBlocking {
        val id = saved(openWater, at(30, 11, 8, 0))
        val before = sessions.get(id)!!
        val weather = CountingWeather()
        val location = CountingLocation()
        val newStart = at(3, 12, 7, 30)

        val result = SessionReplanner(sessions, weather, location, clock = clock).replan(id, newStart, profile)

        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.NOT_AUTO), result)
        val after = sessions.get(id)!!
        assertEquals(newStart, after.plannedStartAt)
        assertEquals(before.inputsJson, after.inputsJson)
        assertEquals(WaterVenue.OPEN_WATER, after.waterVenue)
        assertEquals(22.0, after.waterTempC!!, 0.0)
        assertEquals(true, after.wetsuit)
        assertEquals(true, after.feedSupport)
        assertEquals(0, weather.calls)
        assertEquals(0, location.calls)
    }

    @Test
    fun `the home pre-calculation computes a swimming workout without position nor forecast (CA5)`() = runBlocking {
        val weather = CountingWeather()
        val location = CountingLocation()
        val precalculator =
            SessionPrecalculator(weather, location, clock = clock, dispatcher = Dispatchers.Unconfined)
        val swim = PlannedWorkout(
            id = "93000001", name = "Natation technique", category = "WORKOUT", typeLabel = "Swim", sport = waterSport,
            start = LocalDateTime.parse("2026-12-02T07:00:00"), durationMinutes = 60, intensityFactor = null,
            level = IntensityLevel.EASY, ftpWatts = null, plannedWorkJoules = null, distanceKm = null,
            trainingLoad = null, carbsPerHour = null, missing = emptySet()
        )

        precalculator.precompute(listOf(swim), profile)

        val result = precalculator.get(swim, profile, SessionCalculator().parameters)
        assertNotNull(result)
        assertEquals(WaterVenue.POOL, result!!.calculation.request.waterVenue)
        assertEquals(WeatherSource.NONE, result.form.weatherSource)
        assertEquals(0, weather.calls)
        assertEquals(0, location.calls)
    }

    /**
     * Revue + QA du 084-e : « Récupérer la météo » appelé directement (bouton masqué, mais point d'entrée public du
     * ViewModel) sur une séance de natation ne demande ni position ni prévision (garde de `startFetch`).
     */
    @Test
    fun `fetching the weather on a swimming session asks neither position nor forecast (CA2)`() {
        val weather = CountingWeather()
        val location = CountingLocation()
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                sessions,
                clock,
                prefill = SessionPrefill(sport = waterSport),
                weatherProvider = weather,
                locationProvider = location
            )
        )
        vm.fetchWeather()
        awaitCondition("météo au repos") { vm.state.value.weather != WeatherFetch.Loading }
        assertEquals(WeatherFetch.Idle, vm.state.value.weather)
        assertEquals(0, weather.calls)
        assertEquals(0, location.calls)
        assertEquals("", vm.state.value.form!!.temperatureText)
    }

    /**
     * Revue + QA du 084-e : « 18 à 24 °C » est écrit en dur dans les chaînes (maquette) ; ce test le lie à la ligne
     * « sans température » de la table du moteur, pour qu'un changement de la table fasse rougir l'affichage.
     */
    @Test
    fun `the default water text matches the engine line used without temperature (CA2)`() {
        val water = EngineParameters.DEFAULT.hydration.waterSweat
        val index = water.bands.indexOfFirst { it.sweatRateMlPerHour == water.withoutTemperatureMlPerHour }
        assertTrue("ligne « sans température » absente de la table", index > 0)
        val low = water.bands[index - 1].upToCelsius!!
        val high = water.bands[index].upToCelsius!!
        val range = "${SessionFormat.number(low)} à ${SessionFormat.number(high)} °C"
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(R.string.session_water_summary_default, R.string.session_water_settings_subtitle).forEach { res ->
            val text = context.getString(res).replace(' ', ' ').replace(' ', ' ')
            assertTrue("« $text » ne contient pas « $range »", text.contains(range))
        }
    }

    @Test
    fun `swimming request round trip through the form is stable`() {
        val request: SessionRequest = openWater.toRequest(profile)!!
        assertEquals(request, openWater.withSport(waterSport, hasFtp = true).toRequest(profile))
    }
}

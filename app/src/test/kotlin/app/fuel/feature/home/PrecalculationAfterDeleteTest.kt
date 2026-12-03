package app.fuel.feature.home

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.SweatProfile
import app.fuel.feature.session.NewSessionViewModel
import app.fuel.feature.session.SessionPrecalculator
import app.fuel.feature.session.SessionStep
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * BUG-075 : après la suppression d'une séance liée à un événement Intervals.icu (terminée, interrompue ou prévue),
 * le pré-calcul du 025 est réutilisé ou refait ; l'appui suivant sur la vignette ouvre le résultat sans calcul à la
 * demande (pas d'écran « Calcul en cours… »).
 *
 * Accueil réel ([HomeViewModel]) sur Room en mémoire, client Intervals.icu sur `MockEngine` (fausse clé), position
 * et météo simulées et comptées.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrecalculationAfterDeleteTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @Volatile
    private var nowMillis = Instant.parse("2026-11-25T08:07:00Z").toEpochMilli()
    private val clock = object : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("Europe/Paris")

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = Instant.ofEpochMilli(nowMillis)
    }
    private val intervals = MockIntervals(clock)
    private val repository = UpcomingWorkoutsRepository(intervals.source, nowMillis = { nowMillis })
    private val profiles = inMemoryProfileRepository()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var profile: UserProfile

    private class CountingWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val calls = AtomicInteger()

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            calls.incrementAndGet()
            return NetworkResult.Success(WeatherForecast(14.0, 70.0, startAt))
        }
    }

    /** Position simulée ; [hang] : la position n'arrive jamais (un pré-calcul refait ne peut pas aboutir). */
    private class CountingLocation : CoarseLocationProvider {
        val calls = AtomicInteger()

        @Volatile
        var hang = false

        override fun hasPermission() = true

        override suspend fun current(): Coordinates {
            calls.incrementAndGet()
            if (hang) awaitCancellation()
            return Coordinates(45.76, 4.84)
        }
    }

    private val weather = CountingWeather()
    private val location = CountingLocation()
    private val precalculator = SessionPrecalculator(weather, location, clock = clock)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking {
            profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 230) }
            profile = profiles.profile.first()
            intervals.connect()
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    /** Attend [condition] en laissant tourner le fil principal (Room, StateFlow), sans le bloquer. */
    private fun waitFor(condition: () -> Boolean) {
        repeat(500) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition jamais remplie")
    }

    private fun homeViewModel() = viewModels.track(
        HomeViewModel(
            sessions,
            PlanTemplateRepository(db.planTemplateDao()),
            clock,
            upcomingRepository = repository,
            profileRepository = profiles,
            precalculator = precalculator
        )
    )

    /** Séance de l'appli liée à l'événement « Seuil 3 x 12 min » (92000003, aujourd'hui 18 h). */
    private fun linkedSession(status: SessionStatus = SessionStatus.PLANNED) = SessionEntity(
        sport = Sport.CYCLING,
        plannedStartAt = Instant.parse("2026-11-25T17:00:00Z").toEpochMilli(),
        durationMin = 75,
        intensityMode = IntensityMode.IF,
        intensityValue1 = 0.85,
        status = status,
        origin = SessionOrigin.INTERVALS,
        originExternalId = EVENT,
        originName = "Seuil 3 x 12 min",
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 80.0,
        targetCarbsTotalG = 100.0,
        targetWaterMlph = 600.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    private fun item(home: HomeViewModel): UpcomingItem? = home.upcoming.value.items.firstOrNull {
        it.workout.id ==
            EVENT
    }

    private fun workout(): PlannedWorkout = repository.state.value.workouts.orEmpty().single { it.id == EVENT }

    private fun precomputed() = precalculator.get(workout(), profile, EngineParameters.DEFAULT)

    /**
     * Accueil ouvert, vignette pré-calculée (025), puis séance enregistrée depuis la vignette et terminée (045) :
     * renvoie l'accueil et l'id de la séance.
     */
    private fun precomputedThenSavedAndDone(): Pair<HomeViewModel, Long> {
        val home = homeViewModel()
        viewModels.launchInBackground { home.upcoming.collect {} }
        waitFor { home.upcoming.value.loaded }
        waitFor { precomputed() != null }

        val id = runBlocking { sessions.create(linkedSession()) }
        waitFor { item(home)?.savedSessionId == id }
        runBlocking { sessions.updateStatus(id, SessionStatus.DONE) }
        waitFor { item(home)?.done == true }
        return home to id
    }

    /** Appui sur la vignette après la suppression : même chemin que l'accueil (cible « calcul », ticket 022). */
    private fun openFromTile(home: HomeViewModel): NewSessionViewModel {
        assertEquals(UpcomingTarget.Calculate(EVENT), item(home)!!.target())
        return viewModels.track(
            NewSessionViewModel(
                profiles,
                sessions,
                clock,
                savedState = SavedStateHandle(),
                weatherProvider = weather,
                locationProvider = location,
                intervalsWorkout = workout(),
                precalculator = precalculator
            )
        )
    }

    // ---------------------------------------------------------------------------------------------------------
    // CA1 : reproduction (séance liée → terminée → supprimée → appui sur la vignette)
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `after deleting a finished linked session, the tile opens the precomputed result at once`() {
        val (home, id) = precomputedThenSavedAndDone()
        val positions = location.calls.get()
        val forecasts = weather.calls.get()
        // Toute nouvelle position resterait bloquée : seul un pré-calcul réutilisé peut répondre.
        location.hang = true

        // Suppression depuis la fiche (historique 016 ou accueil 045 : même ViewModel, même requête).
        assertTrue(runBlocking { sessions.deleteIfNotActive(id) })
        waitFor { item(home)?.savedSessionId == null }

        assertNotNull("pré-calcul perdu après la suppression", precomputed())
        val vm = openFromTile(home)
        runBlocking { withTimeout(2_000) { vm.state.first { it.step == SessionStep.RESULT } } }
        val state = vm.state.value
        assertFalse("calcul à la demande (écran « Calcul en cours… »)", state.autoCalculating)
        assertTrue(state.openedOnResult)
        assertEquals(precomputed()!!.calculation, state.calculation)
        // Ni position ni prévision : rien n'a été refait, ni par l'accueil, ni à l'ouverture.
        assertEquals(positions, location.calls.get())
        assertEquals(forecasts, weather.calls.get())
    }

    // ---------------------------------------------------------------------------------------------------------
    // CA3 : autres chemins de suppression
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `deleting a planned linked session from the home card keeps the precomputed result (023)`() {
        val home = homeViewModel()
        viewModels.launchInBackground { home.upcoming.collect {} }
        waitFor { home.upcoming.value.loaded && precomputed() != null }
        val id = runBlocking { sessions.create(linkedSession()) }
        waitFor { item(home)?.savedSessionId == id }
        location.hang = true

        var deleted = false
        home.deletePlanned(id) { deleted = true }
        waitFor { deleted && item(home)?.savedSessionId == null }

        assertNotNull(precomputed())
    }

    @Test
    fun `an abandoned linked session deleted from history keeps the precomputed result`() {
        val home = homeViewModel()
        viewModels.launchInBackground { home.upcoming.collect {} }
        waitFor { home.upcoming.value.loaded && precomputed() != null }
        val id = runBlocking { sessions.create(linkedSession(SessionStatus.ABANDONED)) }
        waitFor { item(home)?.savedSessionId == id }
        location.hang = true

        assertTrue(runBlocking { sessions.deleteIfNotActive(id) })
        waitFor { item(home)?.savedSessionId == null }

        assertNotNull(precomputed())
    }

    @Test
    fun `an import without the linked session makes the tile precomputed again (017)`() {
        val (home, _) = precomputedThenSavedAndDone()
        location.hang = true

        // Import d'une sauvegarde sans cette séance : toute la base est remplacée.
        runBlocking { db.backupDao().replaceAll(DatabaseContent(), emptyList()) }
        waitFor { item(home)?.savedSessionId == null }

        assertNotNull(precomputed())
    }

    @Test
    fun `an outdated precomputation is redone in the background as soon as the session is deleted`() {
        val (home, id) = precomputedThenSavedAndDone()
        // Séance faite : bien plus de 30 min plus tard, le pré-calcul d'avant (prévision) a vieilli.
        nowMillis += SessionPrecalculator.MAX_AGE_MS + 60_000L
        val positions = location.calls.get()
        val forecasts = weather.calls.get()

        assertTrue(runBlocking { sessions.deleteIfNotActive(id) })
        waitFor { item(home)?.savedSessionId == null }

        // Refait par l'accueil, sans attendre l'appui : une position pour la passe, une prévision par séance
        // périmée (celle-ci et l'autre séance complète, 92000001).
        val other = repository.state.value.workouts.orEmpty().single { it.id == "92000001" }
        waitFor { precomputed() != null && precalculator.get(other, profile, EngineParameters.DEFAULT) != null }
        assertEquals(positions + 1, location.calls.get())
        assertEquals(forecasts + 2, weather.calls.get())
        val vm = openFromTile(home)
        runBlocking { withTimeout(2_000) { vm.state.first { it.step == SessionStep.RESULT } } }
        assertFalse(vm.state.value.autoCalculating)
        assertEquals(forecasts + 2, weather.calls.get())
    }

    // ---------------------------------------------------------------------------------------------------------
    // CA4 : pas de régression du 025 / 045
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `a saved session is never recomputed while it stays saved, even once outdated (025)`() {
        val (home, _) = precomputedThenSavedAndDone()
        nowMillis += SessionPrecalculator.MAX_AGE_MS + 60_000L
        val positions = location.calls.get()
        val forecasts = weather.calls.get()

        // Nouvelle liste (actualisation) : passe de pré-calcul complète.
        home.refresh()
        waitFor { repository.state.value.fetchedAtMillis == nowMillis && !repository.state.value.loading }
        // L'autre séance complète (92000001), périmée elle aussi, est refaite ; la séance enregistrée ne l'est pas.
        val other = repository.state.value.workouts.orEmpty().single { it.id == "92000001" }
        waitFor { precalculator.get(other, profile, EngineParameters.DEFAULT) != null }

        assertNull(precomputed())
        assertEquals(positions + 1, location.calls.get())
        assertEquals(forecasts + 1, weather.calls.get())
        // 045 : la vignette reste « Terminée » et ouvre la fiche.
        assertTrue(item(home)!!.done)
        assertTrue(item(home)!!.target() is UpcomingTarget.Record)
    }

    // ---------------------------------------------------------------------------------------------------------
    // QA (revue BUG-075) : pré-calcul gardé mais devenu faux pendant que la séance existait
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `QA profile changed while the session exists, then deleted, the tile opens a result for the new profile`() {
        val (home, id) = precomputedThenSavedAndDone()
        val before = precomputed()!!.calculation

        // Profil modifié pendant que la séance enregistrée existe : l'ancien pré-calcul ne vaut plus.
        runBlocking { profiles.update { it.copy(sweatProfile = SweatProfile.HEAVY, weightKg = 82.0) } }
        val updated = runBlocking { profiles.profile.first { it.sweatProfile == SweatProfile.HEAVY } }
        waitFor { home.upcoming.value.loaded }
        assertNull(precalculator.get(workout(), updated, EngineParameters.DEFAULT))

        assertTrue(runBlocking { sessions.deleteIfNotActive(id) })
        waitFor { item(home)?.savedSessionId == null }
        // Refait par l'accueil avec le nouveau profil (jamais l'ancien résultat servi).
        waitFor { precalculator.get(workout(), updated, EngineParameters.DEFAULT) != null }
        assertNull(precalculator.get(workout(), profile, EngineParameters.DEFAULT))
        val fresh = precalculator.get(workout(), updated, EngineParameters.DEFAULT)!!.calculation
        assertNotEquals(before, fresh)

        val forecasts = weather.calls.get()
        val vm = openFromTile(home)
        runBlocking { withTimeout(2_000) { vm.state.first { it.step == SessionStep.RESULT } } }
        assertFalse(vm.state.value.autoCalculating)
        assertEquals(updated, vm.state.value.profile)
        assertEquals(fresh, vm.state.value.calculation)
        assertEquals(forecasts, weather.calls.get())
    }

    @Test
    fun `QA Intervals event changed while the session exists, then deleted, the tile opens the new event`() {
        val (home, id) = precomputedThenSavedAndDone()
        val old = workout()
        val before = precomputed()!!

        // Événement modifié côté Intervals.icu (75 → 90 min) puis liste actualisée, séance toujours enregistrée.
        val changed = MockIntervals.WEEK_JSON.replace(
            "\"start_date_local\": \"2026-11-25T18:00:00\", \"moving_time\": 4500",
            "\"start_date_local\": \"2026-11-25T18:00:00\", \"moving_time\": 5400"
        )
        assertNotEquals(MockIntervals.WEEK_JSON, changed)
        intervals.handler = { json(changed) }
        nowMillis += 2 * 60_000L
        home.refresh()
        waitFor { repository.state.value.fetchedAtMillis == nowMillis && !repository.state.value.loading }
        val updated = workout()
        assertNotEquals(old, updated)
        // Séance encore enregistrée : rien de calculé pour le nouvel événement, l'ancien résultat n'est pas servi.
        assertNull(precalculator.get(updated, profile, EngineParameters.DEFAULT))
        assertTrue(item(home)!!.done)

        assertTrue(runBlocking { sessions.deleteIfNotActive(id) })
        waitFor { item(home)?.savedSessionId == null }
        waitFor { precalculator.get(updated, profile, EngineParameters.DEFAULT) != null }
        val fresh = precalculator.get(updated, profile, EngineParameters.DEFAULT)!!
        assertNotEquals(before.form, fresh.form)
        assertNotEquals(before.calculation, fresh.calculation)

        val forecasts = weather.calls.get()
        val vm = openFromTile(home)
        runBlocking { withTimeout(2_000) { vm.state.first { it.step == SessionStep.RESULT } } }
        assertFalse(vm.state.value.autoCalculating)
        assertEquals(fresh.calculation, vm.state.value.calculation)
        assertEquals(forecasts, weather.calls.get())
    }

    private companion object {
        const val EVENT = "92000003"
    }
}

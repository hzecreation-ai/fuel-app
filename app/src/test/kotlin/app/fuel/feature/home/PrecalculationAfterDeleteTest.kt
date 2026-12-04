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
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionPrecalculator
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.feature.session.NewSessionViewModel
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
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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

    /**
     * BUG-194 : fil des passes de pré-calcul de l'accueil (`Dispatchers.Default`, comme en production), qui compte
     * les tâches lancées et finies. Chaque passe ([SessionPrecalculator.precompute]) commence par un `withContext` sur
     * ce répartiteur : [started] augmente donc à chaque passe ; [idle] : aucune passe en train de tourner.
     *
     * Pourquoi : l'accueil lit les séances enregistrées par **un seul abonnement partagé** (ticket 105), traité dans
     * des coroutines distinctes (vignettes [HomeViewModel.upcoming] et entrée des passes). Voir la vignette changer ne
     * dit pas que la passe a vu le changement, ni qu'elle est finie ; en CI, une passe encore en cours pendant `nowMillis +=` ou la modification du
     * profil écrivait un pré-calcul daté de la nouvelle heure ou pour le nouveau profil.
     */
    private class PassDispatcher : CoroutineDispatcher() {
        val started = AtomicInteger()
        private val finished = AtomicInteger()

        val idle: Boolean
            get() = finished.get() == started.get()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            started.incrementAndGet()
            Dispatchers.Default.dispatch(
                context,
                Runnable {
                    try {
                        block.run()
                    } finally {
                        finished.incrementAndGet()
                    }
                }
            )
        }
    }

    private val weather = CountingWeather()
    private val location = CountingLocation()
    private val passes = PassDispatcher()
    private val precalculator = SessionPrecalculator(weather, location, clock = clock, dispatcher = passes)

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

    /** L'autre séance complète de la semaine (« Sortie longue Z2 », 92000001), pré-calculée elle aussi. */
    private fun other(): PlannedWorkout = repository.state.value.workouts.orEmpty().single { it.id == OTHER }

    /**
     * BUG-194 : lance [action] puis attend que la passe de pré-calcul qu'elle provoque ait démarré **et** qu'aucune
     * passe ne tourne plus ([PassDispatcher]). Seulement pour une action qui change l'entrée des passes (liste
     * reçue, séances enregistrées, profil) : un changement de statut seul n'en lance aucune (ticket 020).
     */
    private fun <T> afterPrecalcPass(action: () -> T): T {
        val before = passes.started.get()
        val result = action()
        awaitCondition("passe de pré-calcul lancée par l'action, puis terminée") {
            passes.started.get() > before && passes.idle
        }
        return result
    }

    /**
     * Accueil ouvert, liste reçue et première passe de pré-calcul **finie** (BUG-194) : les deux séances complètes
     * sont pré-calculées et plus rien ne tourne en arrière-plan.
     */
    private fun openedHome(): HomeViewModel {
        val home = homeViewModel()
        viewModels.launchInBackground { home.upcoming.collect {} }
        awaitCondition("première passe de pré-calcul finie") {
            home.upcoming.value.loaded && precomputed() != null &&
                precalculator.get(other(), profile, EngineParameters.DEFAULT) != null && passes.idle
        }
        return home
    }

    /** Séance liée enregistrée depuis la vignette, une fois la passe qui l'exclut finie (BUG-194). */
    private fun saveLinked(home: HomeViewModel, status: SessionStatus = SessionStatus.PLANNED): Long {
        val id = afterPrecalcPass { runBlocking { sessions.create(linkedSession(status)) } }
        awaitCondition { item(home)?.savedSessionId == id }
        return id
    }

    /** Suppression de la séance depuis la fiche (historique 016 ou accueil 045 : même requête), passe finie. */
    private fun deleteFromRecord(home: HomeViewModel, id: Long) {
        assertTrue(afterPrecalcPass { runBlocking { sessions.deleteIfNotActive(id) } })
        awaitCondition { item(home)?.savedSessionId == null }
    }

    /**
     * Accueil ouvert, vignette pré-calculée (025), puis séance enregistrée depuis la vignette et terminée (045) :
     * renvoie l'accueil et l'id de la séance. Aucune passe ne tourne au retour (BUG-194).
     */
    private fun precomputedThenSavedAndDone(): Pair<HomeViewModel, Long> {
        val home = openedHome()
        val id = saveLinked(home)
        runBlocking { sessions.updateStatus(id, SessionStatus.DONE) }
        awaitCondition { item(home)?.done == true }
        return home to id
    }

    /** Appui sur la vignette après la suppression : même chemin que l'accueil (cible « calcul », ticket 022). */
    private fun openFromTile(home: HomeViewModel): NewSessionViewModel {
        assertEquals(UpcomingTarget.Calculate(EVENT), item(home)!!.target())
        return viewModels.track(
            newSessionViewModel(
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
        deleteFromRecord(home, id)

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
        val home = openedHome()
        val id = saveLinked(home)
        location.hang = true

        var deleted = false
        afterPrecalcPass { home.deletePlanned(id) { deleted = true } }
        awaitCondition { deleted && item(home)?.savedSessionId == null }

        assertNotNull(precomputed())
    }

    @Test
    fun `an abandoned linked session deleted from history keeps the precomputed result`() {
        val home = openedHome()
        val id = saveLinked(home, SessionStatus.ABANDONED)
        location.hang = true

        deleteFromRecord(home, id)

        assertNotNull(precomputed())
    }

    @Test
    fun `an import without the linked session makes the tile precomputed again (017)`() {
        val (home, _) = precomputedThenSavedAndDone()
        location.hang = true

        // Import d'une sauvegarde sans cette séance : toute la base est remplacée.
        afterPrecalcPass { runBlocking { db.backupDao().replaceAll(DatabaseContent(), emptyList()) } }
        awaitCondition { item(home)?.savedSessionId == null }

        assertNotNull(precomputed())
    }

    @Test
    fun `an outdated precomputation is redone in the background as soon as the session is deleted`() {
        val (home, id) = precomputedThenSavedAndDone()
        // Séance faite : bien plus de 30 min plus tard, le pré-calcul d'avant (prévision) a vieilli.
        nowMillis += SessionPrecalculator.MAX_AGE_MS + 60_000L
        val positions = location.calls.get()
        val forecasts = weather.calls.get()

        deleteFromRecord(home, id)

        // Refait par l'accueil, sans attendre l'appui : une position pour la passe, une prévision par séance
        // périmée (celle-ci et l'autre séance complète, 92000001).
        assertNotNull(precomputed())
        assertNotNull(precalculator.get(other(), profile, EngineParameters.DEFAULT))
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
        afterPrecalcPass { home.refresh() }
        awaitCondition { repository.state.value.fetchedAtMillis == nowMillis && !repository.state.value.loading }

        // L'autre séance complète (92000001), périmée elle aussi, est refaite ; la séance enregistrée ne l'est pas.
        assertNotNull(precalculator.get(other(), profile, EngineParameters.DEFAULT))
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
        val updated = afterPrecalcPass {
            runBlocking {
                profiles.update { it.copy(sweatProfile = SweatProfile.HEAVY, weightKg = 82.0) }
                profiles.profile.first { it.sweatProfile == SweatProfile.HEAVY }
            }
        }
        awaitCondition { home.upcoming.value.loaded }
        assertNull(precalculator.get(workout(), updated, EngineParameters.DEFAULT))

        deleteFromRecord(home, id)
        // Refait par l'accueil avec le nouveau profil (jamais l'ancien résultat servi).
        val fresh = precalculator.get(workout(), updated, EngineParameters.DEFAULT)?.calculation
        assertNotNull(fresh)
        assertNull(precalculator.get(workout(), profile, EngineParameters.DEFAULT))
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
        afterPrecalcPass { home.refresh() }
        awaitCondition { repository.state.value.fetchedAtMillis == nowMillis && !repository.state.value.loading }
        val updated = workout()
        assertNotEquals(old, updated)
        // Séance encore enregistrée : rien de calculé pour le nouvel événement, l'ancien résultat n'est pas servi.
        assertNull(precalculator.get(updated, profile, EngineParameters.DEFAULT))
        assertTrue(item(home)!!.done)

        deleteFromRecord(home, id)
        val fresh = precalculator.get(updated, profile, EngineParameters.DEFAULT)
        assertNotNull(fresh)
        assertNotEquals(before.form, fresh!!.form)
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
        const val OTHER = "92000001"
    }
}

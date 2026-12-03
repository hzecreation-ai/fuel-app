package app.fuel.feature.home

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.feature.session.SessionPrecalculator
import app.fuel.feature.session.ftpNeeded
import app.fuel.feature.session.needsInput
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.UpcomingError
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import java.net.UnknownHostException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
import org.robolectric.shadows.ShadowLooper

/**
 * Ticket 022 : séances à venir de l'accueil (CA1, CA4–CA7) avec le client Intervals.icu réel sur `MockEngine`
 * (aucun appel réseau, fausse clé).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpcomingWorkoutsTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))
    private var now = 1_000_000L
    private val intervals = MockIntervals(clock)
    private val repository = UpcomingWorkoutsRepository(intervals.source, nowMillis = { now })
    private val profiles = inMemoryProfileRepository()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 230) } }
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

    // ---------------------------------------------------------------------------------------------------------
    // Dépôt (cache de session, limite de fréquence)
    // ---------------------------------------------------------------------------------------------------------

    @Test
    fun `loads the 7 next days sorted by date, workouts and races only, with the key in the header only`() = runTest {
        intervals.connect()

        repository.refresh()

        val workouts = repository.state.value.workouts!!
        assertEquals(listOf("92000003", "92000001", "92000004", "92000002"), workouts.map { it.id })
        val request = intervals.requests.single()
        assertEquals("2026-11-25", request.url.parameters["oldest"])
        assertEquals("2026-12-01", request.url.parameters["newest"])
        assertEquals("WORKOUT,RACE_A,RACE_B,RACE_C", request.url.parameters["category"])
        assertTrue(request.headers[HttpHeaders.Authorization]!!.startsWith("Basic "))
        // CA7 : la clé n'est ni dans l'URL, ni dans l'état.
        assertFalse(request.url.toString().contains(MockIntervals.FAKE_KEY))
        assertFalse(repository.state.value.toString().contains(MockIntervals.FAKE_KEY))
        assertEquals(now, repository.state.value.fetchedAtMillis)
    }

    @Test
    fun `automatic loads are limited to one request per minute, forced ones are not`() = runTest {
        intervals.connect()
        repository.refresh()
        now += 30_000
        repository.refresh()
        assertEquals(1, intervals.requests.size)

        now += 31_000
        repository.refresh()
        assertEquals(2, intervals.requests.size)

        repository.refresh(force = true)
        assertEquals(3, intervals.requests.size)
    }

    @Test
    fun `without key there is no request and nothing in memory`() = runTest {
        repository.refresh(force = true)

        assertTrue(intervals.requests.isEmpty())
        assertNull(repository.state.value.workouts)
        assertNull(repository.state.value.error)
    }

    @Test
    fun `offline keeps the last list of the session with its time`() = runTest {
        intervals.connect()
        repository.refresh()
        val fetchedAt = now
        intervals.handler = { throw UnknownHostException("offline") }
        now += 120_000

        repository.refresh()

        val state = repository.state.value
        assertEquals(UpcomingError.OFFLINE, state.error)
        assertEquals(4, state.workouts!!.size)
        assertEquals(fetchedAt, state.fetchedAtMillis)
        assertFalse(state.loading)
    }

    @Test
    fun `refused key drops the list, other failures are generic`() = runTest {
        intervals.connect()
        repository.refresh()
        intervals.handler = { json("""{"status":401,"error":"Unauthorized"}""", HttpStatusCode.Unauthorized) }

        repository.refresh(force = true)
        assertEquals(UpcomingError.UNAUTHORIZED, repository.state.value.error)
        assertNull(repository.state.value.workouts)

        intervals.handler = { json("{}", HttpStatusCode.InternalServerError) }
        repository.refresh(force = true)
        assertEquals(UpcomingError.OTHER, repository.state.value.error)
    }

    @Test
    fun `find returns a workout of the last list, clear forgets everything`() = runTest {
        intervals.connect()
        repository.refresh()
        assertEquals("Sortie longue Z2", repository.find("92000001")?.name)

        repository.clear()

        assertNull(repository.find("92000001"))
        assertNull(repository.state.value.workouts)
    }

    // ---------------------------------------------------------------------------------------------------------
    // ViewModel de l'accueil
    // ---------------------------------------------------------------------------------------------------------

    private fun homeViewModel(precalculator: SessionPrecalculator? = null) = viewModels.track(
        HomeViewModel(
            sessions,
            PlanTemplateRepository(db.planTemplateDao()),
            clock,
            upcomingRepository = repository,
            profileRepository = profiles,
            precalculator = precalculator
        )
    )

    private fun savedIntervalsSession(externalId: String, status: SessionStatus = SessionStatus.PLANNED): Long =
        runBlocking {
            sessions.create(
                SessionEntity(
                    sport = Sport.CYCLING,
                    plannedStartAt = Instant.parse("2026-11-26T08:30:00Z").toEpochMilli(),
                    durationMin = 150,
                    intensityMode = IntensityMode.IF,
                    intensityValue1 = 0.72,
                    status = status,
                    origin = SessionOrigin.INTERVALS,
                    originExternalId = externalId,
                    originName = "Sortie longue Z2",
                    inputsJson = "{}",
                    engineVersion = 1,
                    paramsJson = "{}",
                    targetCarbsGph = 60.0,
                    targetCarbsTotalG = 150.0,
                    targetWaterMlph = 500.0,
                    targetSodiumMgph = 500.0,
                    calcDetailsJson = "{}"
                )
            )
        }

    @Test
    fun `a linked session is flagged done only once finished (045)`() = runTest {
        val planned = savedIntervalsSession("92000001")
        val finished = savedIntervalsSession("92000003", SessionStatus.DONE)
        val abandoned = savedIntervalsSession("92000004", SessionStatus.ABANDONED)

        assertEquals(
            mapOf(
                "92000001" to SavedIntervalsSession(planned, done = false),
                "92000003" to SavedIntervalsSession(finished, done = true),
                "92000004" to SavedIntervalsSession(abandoned, done = false)
            ),
            sessions.savedIntervalsSessions(clock).first()
        )
        // Fin de la séance : l'événement est désormais signalé « Terminée ».
        sessions.updateStatus(planned, SessionStatus.DONE)
        assertTrue(sessions.savedIntervalsSessions(clock).first().getValue("92000001").done)
    }

    @Test
    fun `home view model flags a finished linked session as done (045)`() {
        val finished = savedIntervalsSession("92000001", SessionStatus.DONE)
        runBlocking { intervals.connect() }
        val home = homeViewModel()
        val collector = viewModels.launchInBackground { home.upcoming.collect {} }
        try {
            waitFor { home.upcoming.value.loaded && home.upcoming.value.items.any { it.done } }
            val byId = home.upcoming.value.items.associateBy { it.workout.id }
            val item = byId.getValue("92000001")
            assertEquals(finished, item.savedSessionId)
            assertEquals(UpcomingTarget.Record(finished), item.target())
            assertFalse(byId.getValue("92000003").done)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `home view model lists the week, flags saved and incomplete sessions`() {
        val savedId = savedIntervalsSession("92000001")
        runBlocking { intervals.connect() }
        val home = homeViewModel()
        val collector = viewModels.launchInBackground { home.upcoming.collect {} }
        try {
            waitFor { home.upcoming.value.loaded && home.upcoming.value.items.any { it.savedSessionId != null } }

            val ui = home.upcoming.value
            assertTrue(ui.available && ui.connected)
            val byId = ui.items.associateBy { it.workout.id }
            assertEquals(savedId, byId.getValue("92000001").savedSessionId)
            assertNull(byId.getValue("92000003").savedSessionId)
            assertFalse(byId.getValue("92000003").needsInput)
            // Course sans durée, natation : calcul direct impossible (CA3c).
            assertTrue(byId.getValue("92000002").needsInput)
            assertTrue(byId.getValue("92000004").needsInput)
            assertEquals(1, intervals.requests.size)

            // Retour au premier plan dans la minute : pas de nouvelle requête (CA6).
            home.onStart()
            waitFor { !repository.state.value.loading }
            assertEquals(1, intervals.requests.size)
            home.refresh()
            waitFor { intervals.requests.size == 2 && !repository.state.value.loading }
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `home view model precomputes unsaved complete workouts without extra request (ticket 025)`() {
        savedIntervalsSession("92000001")
        runBlocking { intervals.connect() }
        val precalculator = SessionPrecalculator(clock = clock)
        val home = homeViewModel(precalculator)
        val collector = viewModels.launchInBackground { home.upcoming.collect {} }
        try {
            waitFor { home.upcoming.value.loaded }
            val profile = runBlocking { profiles.profile.first() }
            val byId = repository.state.value.workouts.orEmpty().associateBy { it.id }
            val pending = byId.getValue("92000003")
            waitFor { precalculator.get(pending, profile, EngineParameters.DEFAULT) != null }

            // Séance déjà enregistrée et séance à compléter : pas de pré-calcul.
            assertNull(precalculator.get(byId.getValue("92000001"), profile, EngineParameters.DEFAULT))
            assertNull(precalculator.get(byId.getValue("92000002"), profile, EngineParameters.DEFAULT))
            assertEquals(1, intervals.requests.size)

            // Déconnexion : le cache est vidé.
            runBlocking { intervals.account.disconnect() }
            waitFor { precalculator.get(pending, profile, EngineParameters.DEFAULT) == null }
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `home view model without key shows the connect line and clears the cache on disconnect`() {
        runBlocking { intervals.connect() }
        val home = homeViewModel()
        val collector = viewModels.launchInBackground { home.upcoming.collect {} }
        try {
            waitFor { home.upcoming.value.loaded }

            runBlocking { intervals.account.disconnect() }
            waitFor { !home.upcoming.value.connected }

            assertTrue(home.upcoming.value.available)
            assertTrue(home.upcoming.value.items.isEmpty())
            assertNull(repository.state.value.workouts)
        } finally {
            collector.cancel()
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // Règles pures
    // ---------------------------------------------------------------------------------------------------------

    private fun workout(
        sport: Sport? = Sport.CYCLING,
        intensityFactor: Double? = 0.72,
        missing: Set<MissingField> = emptySet(),
        category: String = "WORKOUT"
    ) = PlannedWorkout(
        id = "1", name = "x", category = category, typeLabel = "Ride", sport = sport,
        start = LocalDateTime.parse("2026-11-26T09:30:00"), durationMinutes = 90, intensityFactor = intensityFactor,
        level = IntensityLevel.EASY, ftpWatts = 250, plannedWorkJoules = null, distanceKm = null,
        trainingLoad = null, carbsPerHour = null, missing = missing
    )

    @Test
    fun `a ride with an IF needs a profile FTP, a missing field always needs input`() {
        val withFtp = UserProfile(ftpW = 230)
        val withoutFtp = UserProfile(ftpW = null)

        assertFalse(workout().needsInput(withFtp))
        assertTrue(workout().needsInput(withoutFtp))
        assertTrue(workout().ftpNeeded(withoutFtp))
        assertFalse(workout(sport = Sport.RUNNING, intensityFactor = null).needsInput(withoutFtp))
        assertTrue(workout(missing = setOf(MissingField.DURATION)).needsInput(withFtp))
    }

    @Test
    fun `day headers and race letters`() {
        val today = LocalDate.parse("2026-11-28")
        assertEquals(DayHeader.Today, DayHeader.of(today, today))
        assertEquals(DayHeader.Tomorrow, DayHeader.of(today.plusDays(1), today))
        assertEquals(DayHeader.Date("Mardi 1 déc."), DayHeader.of(LocalDate.parse("2026-12-01"), today))
        assertEquals(DayHeader.Unknown, DayHeader.of(null, today))
        assertEquals("A", workout(category = "RACE_A").raceLetter())
        assertNull(workout().raceLetter())
    }

    @Test
    fun `network errors map to the three messages of the design`() {
        assertEquals(UpcomingError.OFFLINE, UpcomingError.of(app.fuel.network.common.NetworkError.NoNetwork))
        assertEquals(UpcomingError.UNAUTHORIZED, UpcomingError.of(app.fuel.network.common.NetworkError.Unauthorized))
        assertEquals(UpcomingError.OTHER, UpcomingError.of(app.fuel.network.common.NetworkError.Timeout))
        assertEquals(UpcomingError.OTHER, UpcomingError.of(app.fuel.network.common.NetworkError.RateLimited(60)))
    }
}

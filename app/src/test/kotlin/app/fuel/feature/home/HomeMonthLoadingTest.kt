package app.fuel.feature.home

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.repository.UpcomingError
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import io.ktor.http.HttpStatusCode
import java.net.UnknownHostException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
import org.robolectric.shadows.ShadowLooper

/**
 * Ticket 082 : séances Intervals.icu chargées **par mois, à la demande** (calendrier de l'accueil, passé compris), en
 * cache mémoire, avec le client réel sur `MockEngine` (aucun appel réseau, fausse clé) ; « Mes séances » du ViewModel
 * de l'accueil (séances de l'appli et d'Intervals.icu de la plage, sans doublon, séances terminées comprises).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeMonthLoadingTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val zone = ZoneId.of("Europe/Paris")

    /** Mercredi 25 novembre 2026, 09:07. */
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), zone)
    private var now = 1_000_000L
    private val intervals = MockIntervals(clock)
    private val repository = UpcomingWorkoutsRepository(intervals.source, nowMillis = { now })
    private val profiles = inMemoryProfileRepository()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    private val november = YearMonth.of(2026, 11)

    /** Séances du mois, hors de la semaine (25 → 1er) : le 3 et le 20. */
    private val monthJson = """
        [
          {"id": 93000001, "name": "Seuil passé", "category": "WORKOUT", "type": "Ride",
           "start_date_local": "2026-11-03T18:00:00", "moving_time": 3600, "icu_intensity": 85,
           "description": "3 × 10 min au seuil."},
          {"id": 93000002, "name": "Sortie du 20", "category": "WORKOUT", "type": "Ride",
           "start_date_local": "2026-11-20T09:00:00", "moving_time": 7200, "icu_intensity": 70}
        ]
    """.trimIndent()

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun waitFor(condition: () -> Boolean) {
        repeat(500) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition jamais remplie")
    }

    @Test
    fun `a month is requested from its first to its last day, past included, key only in the header`() = runTest {
        intervals.connect()
        intervals.handler = { json(monthJson) }

        repository.loadMonth(november)

        val request = intervals.requests.single()
        assertEquals("2026-11-01", request.url.parameters["oldest"])
        assertEquals("2026-11-30", request.url.parameters["newest"])
        assertTrue(request.url.parameters["fields"]!!.split(",").contains("description"))
        assertFalse(request.url.toString().contains(MockIntervals.FAKE_KEY))
        val month = repository.months.value.getValue(november)
        assertEquals(listOf("93000001", "93000002"), month.workouts!!.map { it.id })
        assertEquals("3 × 10 min au seuil.", month.workouts!!.first().description)
        assertFalse(month.loading)
        assertFalse(repository.months.value.toString().contains(MockIntervals.FAKE_KEY))
    }

    @Test
    fun `a loaded month stays in cache, forced reloads ask again`() = runTest {
        intervals.connect()
        intervals.handler = { json(monthJson) }
        repository.loadMonth(november)
        now += 60_000
        repository.loadMonth(november)
        assertEquals(1, intervals.requests.size)

        repository.loadMonth(november, force = true)
        assertEquals(2, intervals.requests.size)

        now += UpcomingWorkoutsRepository.MONTH_REFRESH_MS
        repository.loadMonth(november)
        assertEquals(3, intervals.requests.size)
    }

    @Test
    fun `offline keeps the month already received, with the error`() = runTest {
        intervals.connect()
        intervals.handler = { json(monthJson) }
        repository.loadMonth(november)
        intervals.handler = { throw UnknownHostException("offline") }

        repository.loadMonth(november, force = true)

        val month = repository.months.value.getValue(november)
        assertEquals(UpcomingError.OFFLINE, month.error)
        assertEquals(2, month.workouts!!.size)
        // Mois jamais reçu, hors ligne : erreur seule, sans séance inventée.
        repository.loadMonth(YearMonth.of(2026, 10))
        assertNull(repository.months.value.getValue(YearMonth.of(2026, 10)).workouts)
    }

    @Test
    fun `refused key forgets every month, without key nothing is asked`() = runTest {
        repository.loadMonth(november)
        assertTrue(intervals.requests.isEmpty())

        intervals.connect()
        intervals.handler = { json(monthJson) }
        repository.loadMonth(november)
        intervals.handler = { json("""{"status":401}""", HttpStatusCode.Unauthorized) }
        repository.loadMonth(YearMonth.of(2026, 12))

        assertTrue(repository.months.value.isEmpty())
        assertEquals(UpcomingError.UNAUTHORIZED, repository.state.value.error)
    }

    @Test
    fun `find also looks in the loaded months, clear forgets them`() = runTest {
        intervals.connect()
        intervals.handler = { json(monthJson) }
        repository.loadMonth(november)

        assertEquals("Seuil passé", repository.find("93000001")?.name)

        repository.clear()
        assertNull(repository.find("93000001"))
        assertTrue(repository.months.value.isEmpty())
    }

    private fun session(externalId: String?, date: LocalDate, status: SessionStatus): Long = runBlocking {
        sessions.create(
            SessionEntity(
                sport = Sport.CYCLING,
                plannedStartAt = date.atTime(18, 0).atZone(zone).toInstant().toEpochMilli(),
                durationMin = 60,
                intensityMode = IntensityMode.IF,
                intensityValue1 = 0.85,
                status = status,
                origin = if (externalId != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
                originExternalId = externalId,
                originName = "Seuil passé".takeIf { externalId != null },
                inputsJson = "{}",
                engineVersion = 1,
                paramsJson = "{}",
                targetCarbsGph = 60.0,
                targetCarbsTotalG = 60.0,
                targetWaterMlph = 500.0,
                targetSodiumMgph = 500.0,
                calcDetailsJson = "{}"
            )
        )
    }

    @Test
    fun `home agenda shows the visible days, past done sessions included, without duplicate`() {
        // Séance du 3 novembre faite depuis son événement Intervals.icu : une seule ligne (celle de l'appli).
        val done = session("93000001", LocalDate.of(2026, 11, 3), SessionStatus.DONE)
        runBlocking { intervals.connect() }
        intervals.handler = { request ->
            if (request.url.parameters["oldest"] == "2026-11-01") json(monthJson) else json(MockIntervals.WEEK_JSON)
        }
        val home = viewModels.track(
            HomeViewModel(
                sessions,
                PlanTemplateRepository(db.planTemplateDao()),
                clock,
                upcomingRepository = repository,
                profileRepository = profiles
            )
        )
        val collector = viewModels.launchInBackground { home.agenda.collect {} }
        try {
            home.onVisibleDays(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), setOf(november))
            waitFor { home.agenda.value?.items?.any { it.workout.id == "93000002" } == true }
            val agenda = home.agenda.value
            assertNotNull(agenda)
            val rows = HomeAgendaModel.rows(agenda!!.sessions, agenda.items, zone)
            val onThird = HomeAgendaModel.rowsOn(LocalDate.of(2026, 11, 3), rows)
            assertEquals(1, onThird.size)
            assertEquals(done, (onThird.single() as WeekRow.Done).session.id)
            // La séance du 20 vient du mois ; les jours de la semaine (25 → 1er) restent ceux de la semaine.
            assertTrue(rows.any { (it as? WeekRow.Intervals)?.item?.workout?.id == "93000002" })
            assertTrue(intervals.requests.any { it.url.parameters["oldest"] == "2026-11-01" })
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `BUG-160 offline, the detail of a session of a month not loaded says offline and retries, not unknown`() {
        runBlocking { intervals.connect() }
        intervals.handler = { throw UnknownHostException("offline") }
        val detail = viewModels.track(
            IntervalsDetailViewModel("93000001", LocalDate.of(2026, 11, 3), repository, sessions, profiles)
        )
        val collector = viewModels.launchInBackground { detail.state.collect {} }
        try {
            waitFor { !detail.state.value.loading }
            assertEquals(UpcomingError.OFFLINE, detail.state.value.error)
            assertNull(detail.state.value.item)

            // De retour en ligne : « Réessayer » redemande le mois et trouve la séance.
            intervals.handler = { json(monthJson) }
            detail.retry()
            waitFor { detail.state.value.item != null }
            assertNull(detail.state.value.error)
            assertEquals("Seuil passé", detail.state.value.item!!.workout.name)
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `BUG-160 a month received without the session says unknown, without error`() {
        runBlocking { intervals.connect() }
        intervals.handler = { json(monthJson) }
        val detail = viewModels.track(
            IntervalsDetailViewModel("99999999", LocalDate.of(2026, 11, 3), repository, sessions, profiles)
        )
        val collector = viewModels.launchInBackground { detail.state.collect {} }
        try {
            waitFor { !detail.state.value.loading }
            assertNull(detail.state.value.error)
            assertNull(detail.state.value.item)
        } finally {
            collector.cancel()
        }
    }
}

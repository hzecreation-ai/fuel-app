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
 * QA du ticket 082 (§76 de `docs/tests.md`) : pas de rafale de requêtes en naviguant (cache par mois), « Mes séances »
 * mis à jour après l’enregistrement et la suppression d’une séance (client réel sur `MockEngine`, fausse clé).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeAgendaQaTest {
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

    private fun session(externalId: String, date: LocalDate): Long = runBlocking {
        sessions.create(
            SessionEntity(
                sport = Sport.CYCLING,
                plannedStartAt = date.atTime(18, 0).atZone(zone).toInstant().toEpochMilli(),
                durationMin = 60,
                intensityMode = IntensityMode.IF,
                intensityValue1 = 0.85,
                status = SessionStatus.PLANNED,
                origin = SessionOrigin.INTERVALS,
                originExternalId = externalId,
                originName = "Sortie du 20",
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

    private fun home(): HomeViewModel = viewModels.track(
        HomeViewModel(
            sessions,
            PlanTemplateRepository(db.planTemplateDao()),
            clock,
            upcomingRepository = repository,
            profileRepository = profiles
        )
    )

    private fun monthRequests(oldest: String) = intervals.requests.count { it.url.parameters["oldest"] == oldest }

    @Test
    fun `browsing days and months back and forth asks each month once`() {
        runBlocking { intervals.connect() }
        intervals.handler = { json(monthJson) }
        val home = home()
        val collector = viewModels.launchInBackground { home.agenda.collect {} }
        try {
            // Tous les jours de novembre, puis décembre, puis retour en novembre, plusieurs fois.
            repeat(3) {
                (1..30).forEach { d ->
                    val day = LocalDate.of(2026, 11, d)
                    home.onVisibleDays(day, day, HomeAgendaModel.visibleMonths(day))
                }
                val dec = LocalDate.of(2026, 12, 15)
                home.onVisibleDays(dec, dec, HomeAgendaModel.visibleMonths(dec))
                waitFor { repository.months.value.values.none { it.loading } }
            }
            waitFor { repository.months.value.size == 3 }
            // Octobre (semaine du 1er novembre), novembre et décembre : une requête chacun, rien de plus.
            assertEquals(1, monthRequests("2026-10-01"))
            assertEquals(1, monthRequests("2026-11-01"))
            assertEquals(1, monthRequests("2026-12-01"))
            // Plus la seule semaine de l'accueil (aujourd'hui → J+6), chargée à l'ouverture.
            assertEquals(1, monthRequests("2026-11-25"))
            assertEquals(4, intervals.requests.size)
            // « Actualiser » recharge la semaine et les seuls mois affichés.
            home.refresh()
            waitFor { monthRequests("2026-12-01") == 2 }
            assertEquals(1, monthRequests("2026-11-01"))
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `agenda follows saving then deleting a session of a shown day`() {
        runBlocking { intervals.connect() }
        intervals.handler = { request ->
            if (request.url.parameters["oldest"] == "2026-11-01") json(monthJson) else json(MockIntervals.WEEK_JSON)
        }
        val home = home()
        val collector = viewModels.launchInBackground { home.agenda.collect {} }
        try {
            home.onVisibleDays(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), setOf(november))
            waitFor { home.agenda.value?.items?.any { it.workout.id == "93000002" } == true }
            fun rowsOn20() = HomeAgendaModel.rowsOn(
                LocalDate.of(2026, 11, 20),
                home.agenda.value!!.let { HomeAgendaModel.rows(it.sessions, it.items, zone) }
            )
            assertTrue(rowsOn20().single() is WeekRow.Intervals)

            // Enregistrée : la ligne de l'appli remplace celle d'Intervals.icu (pas de doublon).
            val id = session("93000002", LocalDate.of(2026, 11, 20))
            waitFor { rowsOn20().singleOrNull() is WeekRow.App }
            assertEquals(id, (rowsOn20().single() as WeekRow.App).planned.session.id)

            // Supprimée : la séance Intervals.icu revient, de nouveau à planifier.
            runBlocking { sessions.delete(id) }
            waitFor { rowsOn20().singleOrNull() is WeekRow.Intervals }
            assertNull((rowsOn20().single() as WeekRow.Intervals).item.savedSessionId)
        } finally {
            collector.cancel()
        }
    }
}

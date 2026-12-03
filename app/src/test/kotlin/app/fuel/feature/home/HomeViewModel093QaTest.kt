package app.fuel.feature.home

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * QA du ticket 093 (§86, CA3) : jours et mois affichés dans un seul `StateFlow` du ViewModel de l'accueil.
 * Mêmes jours, autres mois (mois déjà en cache, donc sans nouvelle émission du dépôt) : l'agenda suit aussitôt ;
 * « Actualiser » recharge les mois du dernier `onVisibleDays`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeViewModel093QaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val zone = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), zone)
    private val intervals = MockIntervals(clock)
    private val repository = UpcomingWorkoutsRepository(intervals.source, nowMillis = { 1_000_000L })
    private val profiles = inMemoryProfileRepository()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    private val november = YearMonth.of(2026, 11)
    private val monthJson = """
        [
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

    private fun home() = viewModels.track(
        HomeViewModel(
            sessions,
            PlanTemplateRepository(db.planTemplateDao()),
            clock,
            upcomingRepository = repository,
            profileRepository = profiles
        )
    )

    @Test
    fun `QA-093-07 same days with other months updates the agenda at once`() {
        runBlocking { intervals.connect() }
        intervals.handler = { request ->
            if (request.url.parameters["oldest"] == "2026-11-01") json(monthJson) else json(MockIntervals.WEEK_JSON)
        }
        // Mois déjà en cache : le dépôt n'émettra plus rien quand l'écran le demandera.
        runBlocking { repository.loadMonth(november) }
        val home = home()
        val collector = viewModels.launchInBackground { home.agenda.collect {} }
        try {
            val from = LocalDate.of(2026, 11, 16)
            val to = LocalDate.of(2026, 11, 22)
            home.onVisibleDays(from, to, emptySet())
            waitFor { home.agenda.value != null }
            assertFalse(home.agenda.value!!.items.any { it.workout.id == "93000002" })

            home.onVisibleDays(from, to, setOf(november))
            waitFor { home.agenda.value?.items?.any { it.workout.id == "93000002" } == true }
            assertEquals(
                "mois en cache : pas de nouvelle requête",
                1,
                intervals.requests.count { it.url.parameters["oldest"] == "2026-11-01" }
            )
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun `QA-093-08 refresh reloads the months of the last visible range only`() {
        runBlocking { intervals.connect() }
        intervals.handler = { request ->
            if (request.url.parameters["oldest"] == "2026-11-01") json(monthJson) else json("[]")
        }
        val home = home()
        val collector = viewModels.launchInBackground { home.agenda.collect {} }
        try {
            home.onVisibleDays(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), setOf(november))
            waitFor { home.agenda.value?.items?.any { it.workout.id == "93000002" } == true }
            val monthRequests = { intervals.requests.count { it.url.parameters["oldest"] == "2026-11-01" } }
            assertEquals(1, monthRequests())

            home.refresh()
            waitFor { monthRequests() == 2 }
            // Aucun autre mois demandé que celui de la plage affichée.
            assertTrue(
                intervals.requests.all {
                    val oldest = it.url.parameters["oldest"]
                    oldest == "2026-11-01" || oldest == LocalDate.now(clock).toString()
                }
            )
        } finally {
            collector.cancel()
        }
    }
}

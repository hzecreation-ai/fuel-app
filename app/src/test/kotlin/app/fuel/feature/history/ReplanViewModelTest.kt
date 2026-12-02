package app.fuel.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.session.ReplanDay
import app.fuel.feature.session.ReplanIssue
import app.fuel.feature.session.ReplanWeather
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOriginInfo
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionReplanner
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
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
import org.robolectric.shadows.ShadowLooper

/** Ticket 053 : ViewModel du choix du nouveau départ (CA2, CA3, CA4, CA7 : rotation et mort du processus). */
@RunWith(RobolectricTestRunner::class)
class ReplanViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val zone = ZoneId.of("Europe/Paris")

    // Mardi 1er décembre 2026, 12:00 à Paris ; séance manquée la veille à 09:30.
    private val clock = Clock.fixed(Instant.parse("2026-12-01T11:00:00Z"), zone)
    private val missedStart = ZonedDateTime.of(2026, 11, 30, 9, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val profiles = inMemoryProfileRepository()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    private val ride = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 120.0,
        ftpWatts = 210.0,
        intensityFactor = 0.70,
        sweatProfile = app.fuel.data.model.SweatProfile.MEDIUM
    )

    private object HotWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) =
            NetworkResult.Success(WeatherForecast(32.0, 35.0, startAt))
    }

    private object Here : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(45.76, 4.84)
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { clock.millis() })
        runTest { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(500) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(10)
        }
        throw AssertionError("condition jamais remplie : $what")
    }

    private fun missed(
        request: SessionRequest = ride,
        weather: WeatherSource = WeatherSource.NONE,
        origin: SessionOriginInfo = SessionOriginInfo()
    ): Long = runBlocking {
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        sessions.create(
            calculation.toSessionEntity(missedStart, weather, origin),
            intakes = listOf(PlannedIntake(null, LiveFixtures.intake(0, 30, sessionId = 0)))
        )
    }

    private fun viewModel(id: Long, handle: SavedStateHandle = SavedStateHandle(), weather: Boolean = false) =
        viewModels.track(
            ReplanViewModel(
                id,
                SessionReplanner(
                    sessions,
                    HotWeather.takeIf { weather },
                    Here.takeIf { weather },
                    clock = clock
                ),
                profiles,
                handle,
                clock
            )
        )

    private fun session(id: Long) = runBlocking { sessions.get(id)!! }

    @Test
    fun `a past hour today is refused with a clear message, nothing is changed (CA2)`() {
        val id = missed()
        val vm = viewModel(id)
        vm.open(missedStart)
        // 09:30 est passé aujourd'hui : demain est proposé.
        assertEquals(ReplanDay.TOMORROW, vm.state.value.form!!.day)
        assertEquals(LocalDate.of(2026, 12, 1), vm.state.value.today)

        vm.selectDay(ReplanDay.TODAY)
        assertNull(vm.state.value.shownIssue)
        vm.confirm()

        assertEquals(ReplanIssue.PAST_START, vm.state.value.shownIssue)
        assertTrue(vm.state.value.open)
        assertEquals(missedStart, session(id).plannedStartAt)

        vm.setTime("18:00")
        assertNull(vm.state.value.shownIssue)
    }

    @Test
    fun `a manual Intervals session is moved to a calendar date and the screen is told (CA3, CA5)`() {
        val id = missed(origin = SessionOriginInfo(SessionOrigin.INTERVALS, "evt-7", "Sortie"))
        val vm = viewModel(id)
        vm.open(missedStart)
        vm.pickDate(LocalDate.of(2026, 12, 5))
        vm.setTime("08:15")
        vm.confirm()

        waitFor("replanifiée") { vm.state.value.done != null }
        val expected = ZonedDateTime.of(2026, 12, 5, 8, 15, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(ReplanDone(expected, scheduleReset = false, ReplanWeather.NOT_AUTO), vm.state.value.done)
        assertFalse(vm.state.value.open)
        val session = session(id)
        assertEquals(expected, session.plannedStartAt)
        assertEquals(SessionStatus.PLANNED, session.status)
        assertEquals("evt-7", session.originExternalId)

        vm.consumeDone()
        assertNull(vm.state.value.done)
    }

    @Test
    fun `automatic weather that changes the needs asks before clearing the schedule (CA4)`() {
        val cool = ride.copy(durationMinutes = 240.0, temperatureCelsius = 10.0, relativeHumidityPercent = 70.0)
        val id = missed(cool, WeatherSource.AUTO)
        val handle = SavedStateHandle()
        val vm = viewModel(id, handle, weather = true)
        vm.open(missedStart)
        vm.confirm()
        waitFor("confirmation") { vm.state.value.confirmScheduleReset }
        assertEquals(missedStart, session(id).plannedStartAt)

        // Mort du processus pendant la confirmation : elle est toujours là.
        val restored = viewModel(id, handle, weather = true)
        assertTrue(restored.state.value.confirmScheduleReset)
        assertEquals(ReplanDay.TOMORROW, restored.state.value.form!!.day)

        // Refus : retour au choix, rien n'est modifié.
        restored.dismissScheduleReset()
        assertFalse(restored.state.value.confirmScheduleReset)
        assertTrue(restored.state.value.open)

        restored.confirm()
        waitFor("confirmation de nouveau") { restored.state.value.confirmScheduleReset }
        restored.confirmScheduleReset()
        waitFor("replanifiée") { restored.state.value.done != null }
        assertEquals(ReplanWeather.REFRESHED, restored.state.value.done!!.weather)
        assertTrue(restored.state.value.done!!.scheduleReset)
        val details = runBlocking { sessions.getDetails(id)!! }
        assertEquals(32.0, details.session.tempC!!, 0.0)
        assertTrue(details.intakes.isEmpty())
    }

    @Test
    fun `the choice and the shown error survive process death, cancel changes nothing (CA7)`() {
        val id = missed()
        val handle = SavedStateHandle()
        val vm = viewModel(id, handle)
        vm.open(missedStart)
        vm.selectDay(ReplanDay.TODAY)
        vm.setTime("10:00")
        vm.confirm()

        val restored = viewModel(id, handle)
        assertTrue(restored.state.value.open)
        assertEquals(ReplanDay.TODAY, restored.state.value.form!!.day)
        assertEquals("10:00", restored.state.value.form!!.timeText)
        assertEquals(ReplanIssue.PAST_START, restored.state.value.shownIssue)

        restored.dismiss()
        assertFalse(restored.state.value.open)
        assertFalse(viewModel(id, handle).state.value.open)
        assertEquals(missedStart, session(id).plannedStartAt)
    }

    @Test
    fun `a session started meanwhile cannot be replanned`() {
        val id = missed()
        runBlocking { sessions.updateStatus(id, SessionStatus.RUNNING) }
        val vm = viewModel(id)
        vm.open(missedStart)
        vm.confirm()
        waitFor("refus") { vm.state.value.failure != null }
        assertEquals(ReplanFailure.NOT_EDITABLE, vm.state.value.failure)
        assertEquals(missedStart, session(id).plannedStartAt)
    }

    // --- Revue + QA du 01/12/2026 (docs/tests.md §47) ---

    @Test
    fun `Q-053-V1 the final message survives process death until shown (CA7)`() {
        val id = missed()
        val handle = SavedStateHandle()
        val vm = viewModel(id, handle)
        vm.open(missedStart)
        vm.confirm()
        waitFor("replanifiée") { vm.state.value.done != null }

        // Mort du processus avant l'affichage du message : il est rendu à la reprise, une seule fois.
        val restored = viewModel(id, handle)
        assertEquals(vm.state.value.done, restored.state.value.done)
        assertFalse(restored.state.value.open)
        restored.consumeDone()
        assertNull(viewModel(id, handle).state.value.done)
    }

    @Test
    fun `Q-053-V2 a session deleted meanwhile is reported, nothing is created`() {
        val id = missed()
        runBlocking { sessions.delete(id) }
        val vm = viewModel(id)
        vm.open(missedStart)
        vm.confirm()
        waitFor("refus") { vm.state.value.failure != null }
        assertEquals(ReplanFailure.NOT_FOUND, vm.state.value.failure)
        assertTrue(vm.state.value.open)
        assertTrue(runBlocking { sessions.sessions().first() }.isEmpty())
    }

    @Test
    fun `Q-053-V3 editing is ignored while the choice is closed`() {
        val id = missed()
        val vm = viewModel(id)
        vm.setTime("18:00")
        vm.selectDay(ReplanDay.TODAY)
        vm.confirm()
        assertFalse(vm.state.value.open)
        assertEquals(missedStart, session(id).plannedStartAt)
    }
}

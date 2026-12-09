package app.fuel.reminders

import android.app.AlarmManager
import android.app.Application
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.testing.LiveFixtures
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Ticket 084-g (CA2, CA5, CA7) : une séance de natation ne programme **aucun** rappel (ni alarme, ni notification de
 * prise ou de boisson), son intervalle vient du sport (30 min, prime sur le profil) ; le service de premier plan n'est
 * utile que pour un sport avec rappels. Vélo et trail : inchangés.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SwimmingRemindersTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private var now = 1_700_000_000_000L
    private var elapsed = 5_000_000L
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val effects = Effects()
    private val wording = ReminderWording("boire", "Bidon %1\$d à finir", "Boire ~%1\$s mL")
    private val formats = ReminderFormats("%1\$s g · %2\$d/%3\$d", "Prise %1\$d/%2\$d", "Hydratation · %1\$s")

    private class Effects : LiveEffects {
        val shown = mutableListOf<String>()
        var service: LiveSnapshot? = null

        override fun showReminder(sessionId: Long, reminder: LiveReminder) {
            shown += reminder.key
        }

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() = Unit

        override fun syncService(snapshot: LiveSnapshot?) {
            service = snapshot
        }
    }

    private class Device : LiveSessionDevice(RuntimeEnvironment.getApplication()) {
        var id: Long? = null

        override fun owns(sessionId: Long) = id == sessionId

        override fun mark(sessionId: Long) {
            id = sessionId
        }

        override fun clear() {
            id = null
        }
    }

    private val openWater = SessionRequest(
        sport = Sport.SWIMMING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = 180.0,
        level = IntensityLevel.TEMPO,
        bodyMassKg = 68.0,
        waterVenue = WaterVenue.OPEN_WATER,
        waterTemperatureCelsius = 20.0,
        wetsuit = true,
        feedSupport = true
    )

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
    }

    @After
    fun tearDown() = db.close()

    private fun entity(request: SessionRequest) =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
            .toSessionEntity(0L, WeatherSource.NONE)
            .copy(status = SessionStatus.PLANNED)

    private fun saved(request: SessionRequest): Long = runBlocking {
        sessions.create(entity(request), intakes = LiveFixtures.plannedIntakes(4, everyMin = 30, firstMin = 60))
    }

    private fun details(id: Long): SessionDetails = runBlocking { sessions.getDetails(id)!! }

    @Test
    fun `swimming interval comes from the sport and wins over the profile preference`() {
        val profile = UserProfile(reminderIntervalMin = 15)
        assertEquals(30, LiveReminders.intervalOf(entity(openWater).copy(intakeIntervalMin = null), profile))
        // Trail : pas d'intervalle propre, la préférence du profil (contre-épreuve 2 du 112 : passerait à 30).
        val trail = entity(SessionRequest(Sport.TRAIL, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5))
        assertEquals(15, LiveReminders.intervalOf(trail.copy(intakeIntervalMin = null), profile))
        assertEquals(
            UserProfile.DEFAULT_REMINDER_INTERVAL_MIN,
            LiveReminders.intervalOf(trail.copy(intakeIntervalMin = null), UserProfile())
        )
    }

    @Test
    fun `swimming builds no reminder and no drink track, cycling keeps its reminders`() {
        val swim = details(saved(openWater))
        assertTrue(LiveReminders.build(swim, UserProfile(), wording, formats).isEmpty())
        assertNull(LiveReminders.hydrationOf(swim, UserProfile()))

        val ride = details(saved(SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 180.0, rpe = 5)))
        assertEquals(4, LiveReminders.build(ride, UserProfile(), wording, formats).size)
    }

    @Test
    fun `starting a swimming session schedules no alarm, shows nothing and needs no foreground service`() {
        val id = saved(openWater)
        val controller = LiveSessionController(
            context,
            sessions,
            inMemoryProfileRepository(),
            clock = { now },
            elapsedClock = { elapsed },
            device = Device(),
            effects = effects
        )

        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id)!!.status })
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        // Même après l'heure de toutes les prises : aucune notification.
        now += 4 * 60 * 60_000L
        elapsed += 4 * 60 * 60_000L
        runBlocking { controller.fireDue() }
        assertTrue(effects.shown.isEmpty())
        assertFalse(LiveSessionService.needed(effects.service!!))
        assertEquals(30, runBlocking { sessions.get(id)!!.intakeIntervalMin })
    }

    @Test
    fun `the foreground service stays needed for a sport with reminders`() {
        val snapshot = LiveSnapshot(LiveFixtures.session(), emptyList(), emptyList())
        assertTrue(LiveSessionService.needed(snapshot))
    }

    @Test
    fun `BUG-208 - finishing a swimming session leaves its stops planned, never missed`() {
        val id = saved(openWater)
        val controller = LiveSessionController(
            context,
            sessions,
            inMemoryProfileRepository(),
            clock = { now },
            elapsedClock = { elapsed },
            device = Device(),
            effects = effects
        )
        assertEquals(StartResult.Started, runBlocking { controller.start(id) })
        now += 4 * 60 * 60_000L
        elapsed += 4 * 60 * 60_000L

        assertEquals(id, runBlocking { controller.stop() })

        val details = details(id)
        assertEquals(SessionStatus.DONE, details.session.status)
        assertTrue(details.intakes.isNotEmpty())
        assertTrue(details.intakes.none { it.status == IntakeStatus.MISSED })
    }
}

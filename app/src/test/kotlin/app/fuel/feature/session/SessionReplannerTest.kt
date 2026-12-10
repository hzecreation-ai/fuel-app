package app.fuel.feature.session

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.ReplanResult
import app.fuel.domain.ReplanWeather
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOriginInfo
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionReplanner
import app.fuel.domain.SessionRequest
import app.fuel.domain.savedIntervalsSessions
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.ForecastCoverage
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 053 : replanifier une séance « Pas démarrée » (CA3 à CA6), sur une base Room en mémoire. Même séance, plan et
 * prises gardés, météo `AUTO` récupérée de nouveau, séance Intervals.icu sans doublon.
 */
@RunWith(RobolectricTestRunner::class)
class SessionReplannerTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val zone = ZoneId.of("Europe/Paris")

    // Mardi 1er décembre 2026, 12:00 à Paris ; la séance était prévue la veille à 09:30.
    private val clock = Clock.fixed(Instant.parse("2026-12-01T11:00:00Z"), zone)
    private val missedStart = at(30, 11, 9, 30)
    private val newStart = at(2, 12, 7, 0)
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 210)

    private val ride = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 120.0,
        ftpWatts = 210.0,
        intensityFactor = 0.70,
        sweatProfile = SweatProfile.MEDIUM
    )

    private class FakeWeather(private val temperature: Double, private val fail: Boolean = false) : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val calls = AtomicInteger()

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            calls.incrementAndGet()
            return if (fail) {
                NetworkResult.Failure(NetworkError.NoNetwork)
            } else {
                NetworkResult.Success(WeatherForecast(temperature, 40.0, startAt))
            }
        }
    }

    private object Here : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(45.76, 4.84)
    }

    private fun at(day: Int, month: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { clock.millis() })
        products = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() = db.close()

    private fun replanner(weather: WeatherProvider? = null) =
        SessionReplanner(sessions, weather, Here.takeIf { weather != null }, clock = clock)

    /** Séance prévue la veille, jamais démarrée, avec un plan (2 gels) et deux prises enregistrées. */
    private fun missedSession(
        request: SessionRequest = ride,
        weather: WeatherSource = WeatherSource.NONE,
        origin: SessionOriginInfo = SessionOriginInfo(),
        status: SessionStatus = SessionStatus.PLANNED
    ): Long = runBlocking {
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val entity = calculation.toSessionEntity(missedStart, weather, origin).copy(status = status)
        val gel = products.get(products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0)))!!
        val id = sessions.create(entity, listOf(PlannedItem(gel, 2.0)))
        sessions.replaceSchedule(
            id,
            listOf(PlannedItem(gel, 2.0)),
            listOf(PlannedIntake(0, intake(1800)), PlannedIntake(0, intake(3600))),
            intervalMinutes = 30
        )
        id
    }

    private fun intake(offsetSec: Int) = ScheduledIntakeEntity(
        sessionId = 0,
        plannedOffsetSec = offsetSec,
        kind = IntakeKind.EAT,
        label = "Gel",
        carbsG = 25.0,
        waterMl = 0.0,
        sodiumMg = 0.0
    )

    private fun details(id: Long) = runBlocking { sessions.getDetails(id)!! }

    @Test
    fun `the same session gets the new start, keeps its plan and schedule and leaves the history (CA3, CA6)`() =
        runBlocking {
            val id = missedSession()
            val before = details(id)
            assertEquals(listOf(id), sessions.history(nowMs = clock.millis()).first().map { it.session.id })

            val result = replanner().replan(id, newStart, profile)

            assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.NOT_AUTO), result)
            val after = details(id)
            assertEquals(1, sessions.sessions().first().size)
            assertEquals(newStart, after.session.plannedStartAt)
            assertEquals(SessionStatus.PLANNED, after.session.status)
            // Plan et prises gardés, décalages relatifs inchangés : les heures réelles suivent le nouveau départ.
            assertEquals(1, after.items.size)
            assertEquals(listOf(1800, 3600), after.intakes.map { it.plannedOffsetSec })
            assertEquals(30, after.session.intakeIntervalMin)
            assertEquals(before.session.targetCarbsTotalG, after.session.targetCarbsTotalG, 0.0)
            assertEquals(before.session.inputsJson, after.session.inputsJson)
            // CA6 : plus dans l'historique tant que la nouvelle fin n'est pas passée…
            assertTrue(sessions.history(nowMs = clock.millis()).first().isEmpty())
            // … et de retour, « Pas démarrée », si elle est de nouveau manquée.
            val afterNewEnd = newStart + 121 * 60_000L
            assertEquals(listOf(id), sessions.history(nowMs = afterNewEnd).first().map { it.session.id })
        }

    @Test
    fun `an Intervals session keeps its origin and is still linked to its event, without duplicate (CA5)`() =
        runBlocking {
            val id = missedSession(origin = SessionOriginInfo(SessionOrigin.INTERVALS, "evt-42", "Sortie Z2"))

            replanner().replan(id, newStart, profile)

            val session = details(id).session
            assertEquals(SessionOrigin.INTERVALS, session.origin)
            assertEquals("evt-42", session.originExternalId)
            assertEquals("Sortie Z2", session.originName)
            // La liste Intervals.icu relie toujours l'événement à la même séance : pas de nouvelle séance proposée.
            assertEquals(id, sessions.savedIntervalsSessions(clock).first()["evt-42"]?.sessionId)
            assertEquals(1, sessions.sessions().first().size)
        }

    @Test
    fun `automatic weather is fetched again for the new start, schedule reset only after confirmation (CA4)`() =
        runBlocking {
            // Sortie de 4 h : à 31 °C, l'eau et le sodium à prévoir augmentent (à 2 h, ils restent au plancher).
            val cool = ride.copy(durationMinutes = 240.0, temperatureCelsius = 12.0, relativeHumidityPercent = 70.0)
            val id = missedSession(cool, WeatherSource.AUTO)
            val before = details(id).session
            val weather = FakeWeather(temperature = 31.0)
            val replanner = replanner(weather)

            // Besoins changés par la nouvelle météo alors que des prises sont enregistrées : confirmation, rien d'écrit.
            assertEquals(ReplanResult.ConfirmScheduleReset, replanner.replan(id, newStart, profile))
            assertEquals(missedStart, details(id).session.plannedStartAt)
            assertEquals(2, details(id).intakes.size)

            val result = replanner.replan(id, newStart, profile, resetConfirmed = true)

            assertEquals(ReplanResult.Replanned(newStart, scheduleReset = true, ReplanWeather.REFRESHED), result)
            assertEquals(2, weather.calls.get())
            val after = details(id)
            assertEquals(newStart, after.session.plannedStartAt)
            assertEquals(WeatherSource.AUTO, after.session.weatherSource)
            assertEquals(31.0, after.session.tempC!!, 0.0)
            assertNotEquals(before.targetWaterMlph, after.session.targetWaterMlph, 0.1)
            // Plan gardé, prises PENDING effacées : horaires à recalculer (règle du 023).
            assertEquals(1, after.items.size)
            assertTrue(after.intakes.isEmpty())
        }

    @Test
    fun `automatic weather with the same forecast keeps the schedule`() = runBlocking {
        val id = missedSession(ride.copy(temperatureCelsius = 12.0, relativeHumidityPercent = 40.0), WeatherSource.AUTO)

        val result = replanner(FakeWeather(temperature = 12.0)).replan(id, newStart, profile)

        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.REFRESHED), result)
        assertEquals(2, details(id).intakes.size)
        assertEquals(WeatherSource.AUTO, details(id).session.weatherSource)
    }

    @Test
    fun `a warmer forecast that leaves the targets unchanged keeps the schedule`() = runBlocking {
        // Sortie de 2 h : eau et sodium au plancher à 12 °C comme à 31 °C, seul le détail du calcul change.
        val id = missedSession(ride.copy(temperatureCelsius = 12.0, relativeHumidityPercent = 70.0), WeatherSource.AUTO)
        val before = details(id).session

        val result = replanner(FakeWeather(temperature = 31.0)).replan(id, newStart, profile)

        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.REFRESHED), result)
        val after = details(id)
        assertEquals(31.0, after.session.tempC!!, 0.0)
        assertEquals(before.targetWaterMlph, after.session.targetWaterMlph, 0.0)
        assertEquals(2, after.intakes.size)
    }

    @Test
    fun `forecast unavailable keeps the previous values, like the form (CA4)`() = runBlocking {
        val auto = ride.copy(
            temperatureCelsius = 12.0,
            relativeHumidityPercent = 70.0,
            peakTemperatureCelsius = 14.0,
            peakRelativeHumidityPercent = 65.0
        )
        val id = missedSession(auto, WeatherSource.AUTO)

        val result = replanner(FakeWeather(temperature = 31.0, fail = true)).replan(id, newStart, profile)

        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.KEPT), result)
        val session = details(id).session
        assertEquals(12.0, session.tempC!!, 0.0)
        assertEquals(70.0, session.humidityPct!!, 0.0)
        // Plus liée au départ : la prévision devient une valeur gardée (BUG-019), les horaires restent.
        assertEquals(WeatherSource.MANUAL, session.weatherSource)
        assertEquals(2, details(id).intakes.size)
    }

    @Test
    fun `manual weather is left unchanged and no forecast is asked (CA4)`() = runBlocking {
        val id =
            missedSession(ride.copy(temperatureCelsius = 25.0, relativeHumidityPercent = 50.0), WeatherSource.MANUAL)
        val weather = FakeWeather(temperature = 5.0)

        val result = replanner(weather).replan(id, newStart, profile)

        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.NOT_AUTO), result)
        assertEquals(0, weather.calls.get())
        val session = details(id).session
        assertEquals(WeatherSource.MANUAL, session.weatherSource)
        assertEquals(25.0, session.tempC!!, 0.0)
        assertEquals(2, details(id).intakes.size)
    }

    @Test
    fun `a past start, a deleted or a started session is refused (CA2)`() = runBlocking {
        val id = missedSession()
        assertEquals(ReplanResult.PastStart, replanner().replan(id, clock.millis(), profile))
        assertEquals(missedStart, details(id).session.plannedStartAt)

        assertEquals(ReplanResult.NotFound, replanner().replan(id + 100, newStart, profile))

        val done = missedSession(status = SessionStatus.DONE)
        assertEquals(ReplanResult.NotEditable, replanner().replan(done, newStart, profile))
        assertEquals(missedStart, details(done).session.plannedStartAt)
    }

    // --- Revue + QA du 01/12/2026 (docs/tests.md §47) ---

    /** Position non autorisée : aucune demande depuis la fiche (Q-053-R1). */
    private object NoPermission : CoarseLocationProvider {
        override fun hasPermission() = false

        override suspend fun current() = Coordinates(45.76, 4.84)
    }

    /** Fournisseur dont l'horizon ne couvre pas le départ (Q-053-R2). */
    private class TooFarWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        val calls = AtomicInteger()

        override fun coverage(startAt: Instant): ForecastCoverage = ForecastCoverage.TOO_FAR

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            calls.incrementAndGet()
            return NetworkResult.Success(WeatherForecast(31.0, 40.0, startAt))
        }
    }

    @Test
    fun `Q-053-R1 automatic weather without location permission is kept, no call (CA4)`() = runBlocking {
        val id = missedSession(ride.copy(temperatureCelsius = 12.0, relativeHumidityPercent = 70.0), WeatherSource.AUTO)
        val weather = FakeWeather(temperature = 31.0)

        val result = SessionReplanner(sessions, weather, NoPermission, clock = clock).replan(id, newStart, profile)

        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.KEPT), result)
        assertEquals(0, weather.calls.get())
        assertEquals(12.0, details(id).session.tempC!!, 0.0)
        assertEquals(2, details(id).intakes.size)
    }

    @Test
    fun `Q-053-R2 automatic weather beyond the forecast horizon is kept, no call (CA4)`() = runBlocking {
        val id = missedSession(ride.copy(temperatureCelsius = 12.0, relativeHumidityPercent = 70.0), WeatherSource.AUTO)
        val weather = TooFarWeather()
        val farStart = at(31, 12, 7, 0)

        val result = SessionReplanner(sessions, weather, Here, clock = clock).replan(id, farStart, profile)

        assertEquals(ReplanResult.Replanned(farStart, scheduleReset = false, ReplanWeather.KEPT), result)
        assertEquals(0, weather.calls.get())
        assertEquals(farStart, details(id).session.plannedStartAt)
        assertEquals(12.0, details(id).session.tempC!!, 0.0)
    }

    @Test
    fun `Q-053-R3 a session without plan nor schedule is replanned without confirmation`() = runBlocking {
        val cool = ride.copy(durationMinutes = 240.0, temperatureCelsius = 12.0, relativeHumidityPercent = 70.0)
        val calculation = (SessionCalculator().calculate(cool) as SessionOutcome.Success).calculation
        val id = sessions.create(calculation.toSessionEntity(missedStart, WeatherSource.AUTO, SessionOriginInfo()))

        val result = replanner(FakeWeather(temperature = 31.0)).replan(id, newStart, profile)

        // Les cibles changent, mais aucune prise à effacer : pas de confirmation.
        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.REFRESHED), result)
        val after = details(id)
        assertEquals(newStart, after.session.plannedStartAt)
        assertTrue(after.items.isEmpty())
        assertTrue(after.intakes.isEmpty())
    }

    @Test
    fun `Q-053-R4 a profile changed since saving changes the needs even with manual weather (BUG-095)`() = runBlocking {
        val hot = ride.copy(durationMinutes = 240.0, temperatureCelsius = 28.0, relativeHumidityPercent = 60.0)
        val id = missedSession(hot, WeatherSource.MANUAL)
        val sweaty = profile.copy(sweatProfile = SweatProfile.HEAVY)
        val weather = FakeWeather(temperature = 5.0)

        // Météo saisie à la main : aucune prévision ; c'est le profil qui change les besoins (règle du 023).
        assertEquals(ReplanResult.ConfirmScheduleReset, replanner(weather).replan(id, newStart, sweaty))
        assertEquals(0, weather.calls.get())
        assertEquals(missedStart, details(id).session.plannedStartAt)

        val result = replanner(weather).replan(id, newStart, sweaty, resetConfirmed = true)
        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = true, ReplanWeather.NOT_AUTO), result)
        assertTrue(details(id).intakes.isEmpty())
    }

    @Test
    fun `Q-053-R5 replanning twice keeps one session and the last start`() = runBlocking {
        val id = missedSession()
        val later = at(3, 12, 18, 45)

        replanner().replan(id, newStart, profile)
        val result = replanner().replan(id, later, profile)

        assertEquals(ReplanResult.Replanned(later, scheduleReset = false, ReplanWeather.NOT_AUTO), result)
        assertEquals(1, sessions.sessions().first().size)
        assertEquals(later, details(id).session.plannedStartAt)
        assertEquals(listOf(1800, 3600), details(id).intakes.map { it.plannedOffsetSec })
    }

    @Test
    fun `Q-053-R6 BUG-096 observed - FTP removed from the profile silently changes the intensity mode`() = runBlocking {
        // Séance vélo en IF (0,70) sans prise enregistrée ; la FTP a été retirée du profil depuis.
        val calculation = (SessionCalculator().calculate(ride) as SessionOutcome.Success).calculation
        val id = sessions.create(calculation.toSessionEntity(missedStart, WeatherSource.NONE, SessionOriginInfo()))

        val result = replanner().replan(id, newStart, profile.copy(ftpW = null))

        // Constat : replanifiée sans rien dire, en mode « niveau » par défaut au lieu de l'IF saisi.
        assertEquals(ReplanResult.Replanned(newStart, scheduleReset = false, ReplanWeather.NOT_AUTO), result)
        assertEquals(IntensityMode.LEVEL, details(id).session.intensityMode)
    }
}

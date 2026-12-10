package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SavedSessionRecord
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionChange
import app.fuel.domain.SessionEditing
import app.fuel.domain.SessionOriginInfo
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.StartDay
import app.fuel.domain.editable
import app.fuel.domain.storedRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 023 : formulaire pré-rempli depuis une séance enregistrée (CA1, CA5) et nature du changement (CA3). */
class SessionEditingTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val now = Instant.parse("2026-11-25T08:07:00Z")
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0)
    private val calculator = SessionCalculator()

    private fun at(day: Int, hour: Int, minute: Int): Long =
        ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun saved(
        request: SessionRequest,
        start: Long,
        weather: WeatherSource = WeatherSource.MANUAL,
        origin: SessionOriginInfo = SessionOriginInfo()
    ) = (calculator.calculate(request) as SessionOutcome.Success).calculation.toSessionEntity(start, weather, origin)

    private val ride = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 150.0,
        ftpWatts = 210.0,
        intensityFactor = 0.72,
        variabilityIndex = 1.05,
        temperatureCelsius = 24.5,
        relativeHumidityPercent = 60.0,
        sweatProfile = SweatProfile.MEDIUM,
        bodyMassKg = 70.0,
        plannedWorkJoules = 1_900_000.0
    )

    @Test
    fun `every value of the session is prefilled and gives back the same request`() {
        val session = saved(
            ride,
            at(26, 9, 30),
            WeatherSource.AUTO,
            SessionOriginInfo(SessionOrigin.INTERVALS, "evt-7", "Sortie Z2")
        )

        val form = SessionEditing.formOf(session, hasFtp = true, now, zone)

        assertEquals(Sport.CYCLING, form.sport)
        assertEquals(IntensityMode.IF, form.intensityMode)
        assertEquals(StartDay.TOMORROW, form.startDay)
        assertNull(form.startDateIso)
        assertEquals("09:30", form.startTimeText)
        assertEquals("2", form.durationHoursText)
        assertEquals("30", form.durationMinutesText)
        assertEquals("0,72", form.intensityFactorText)
        assertEquals("1,05", form.variabilityIndexText)
        assertEquals("24,5", form.temperatureText)
        assertEquals("60", form.humidityText)
        assertEquals(WeatherSource.AUTO, form.weatherSource)
        assertEquals(SessionOriginInfo(SessionOrigin.INTERVALS, "evt-7", "Sortie Z2"), form.origin)
        assertEquals(1_900_000.0, form.plannedWorkJoulesInUse!!, 0.0)
        // Même entrée moteur et même départ : rien n'a changé (« Séance enregistrée »).
        assertEquals(ride, form.toRequest(profile))
        assertEquals(session.plannedStartAt, form.startAtMillis(now, zone))
    }

    @Test
    fun `trail course, RPE and level are prefilled`() {
        val trail = SessionRequest(
            sport = Sport.TRAIL,
            intensityMode = IntensityMode.RPE,
            distanceKm = 32.5,
            elevationGainM = 1800.0,
            rpe = 7,
            sweatProfile = SweatProfile.MEDIUM,
            bodyMassKg = 70.0
        )
        val form = SessionEditing.formOf(saved(trail, at(25, 18, 0)), hasFtp = true, now, zone)
        assertEquals(StartDay.TODAY, form.startDay)
        assertEquals("", form.durationHoursText)
        assertEquals("32,5", form.distanceText)
        assertEquals("1800", form.elevationText)
        assertEquals(7, form.rpe)
        assertEquals(trail, form.toRequest(profile))

        val run = SessionRequest(
            sport = Sport.RUNNING,
            intensityMode = IntensityMode.LEVEL,
            durationMinutes = 60.0,
            level = IntensityLevel.THRESHOLD,
            sweatProfile = SweatProfile.MEDIUM,
            bodyMassKg = 70.0
        )
        val runForm = SessionEditing.formOf(saved(run, at(25, 18, 0)), hasFtp = true, now, zone)
        assertEquals(IntensityLevel.THRESHOLD, runForm.level)
        assertEquals(WeatherSource.NONE, runForm.weatherSource)
        assertEquals(run, runForm.toRequest(profile))
    }

    @Test
    fun `a start other than today or tomorrow keeps its exact date`() {
        val later = SessionEditing.formOf(saved(ride, at(29, 8, 0)), hasFtp = true, now, zone)
        assertEquals("2026-11-29", later.startDateIso)
        assertEquals(at(29, 8, 0), later.startAtMillis(now, zone))

        val past = SessionEditing.formOf(saved(ride, at(24, 8, 0)), hasFtp = true, now, zone)
        assertEquals("2026-11-24", past.startDateIso)
        assertEquals(at(24, 8, 0), past.startAtMillis(now, zone))
    }

    @Test
    fun `changing duration or IF drops the planned work (BUG-024), the start does not`() {
        val form = SessionEditing.formOf(saved(ride, at(26, 9, 30)), hasFtp = true, now, zone)

        assertEquals(1_900_000.0, form.copy(startTimeText = "10:00").plannedWorkJoulesInUse!!, 0.0)
        assertNull(form.copy(durationHoursText = "3").plannedWorkJoulesInUse)
        assertNull(form.copy(intensityFactorText = "0,8").plannedWorkJoulesInUse)
    }

    @Test
    fun `an automatic forecast becomes manual when the start moves (BUG-019)`() {
        val form = SessionEditing.formOf(saved(ride, at(26, 9, 30), WeatherSource.AUTO), hasFtp = true, now, zone)
        assertEquals(WeatherSource.AUTO, form.weatherSource)
        assertEquals(WeatherSource.MANUAL, form.copy(startTimeText = "14:00").weatherSource)
    }

    @Test
    fun `reopened forecast shows its window and keeps the hottest hour until the start moves (BUG-033)`() {
        val withPeak = ride.copy(peakTemperatureCelsius = 31.0, peakRelativeHumidityPercent = 40.0)
        val start = at(26, 10, 0)
        val session = saved(withPeak, start, WeatherSource.AUTO)
        val form = SessionEditing.formOf(session, hasFtp = true, now, zone)

        // R1 : fenêtre reconstruite (10:00 → 12:30, moyenne enregistrée), pas « heure de départ ».
        assertEquals(
            ForecastWindowSummary("10:00", "12:30", "24,5", "60"),
            requireNotNull(form.forecastWindow).summary(zone)
        )
        val record = SavedSessionRecord(session.id, requireNotNull(form.toRequest(profile)), start)
        assertEquals(31.0, session.storedRequest().peakTemperatureCelsius)

        // Rien de changé : même entrée moteur, pic compris.
        assertEquals(31.0, record.request.peakTemperatureCelsius)
        assertEquals(
            SessionChange.NONE,
            SessionEditing.changeOf(record, requireNotNull(form.toRequest(profile)), start)
        )

        // Décision du porteur (BUG-044) : départ décalé sans nouvelle prévision ⇒ plus de pic (prévision périmée),
        // donc cibles à recalculer ; « Calculer » récupère d'abord la prévision du nouveau créneau (ViewModel).
        val moved = form.copy(startTimeText = "11:00")
        assertNull(moved.toRequest(profile)?.peakTemperatureCelsius)
        val change = SessionEditing.changeOf(record, requireNotNull(moved.toRequest(profile)), at(26, 11, 0))
        assertEquals(SessionChange.TARGETS, change)
    }

    @Test
    fun `only the duration changed is told apart from a moved start (R2 of BUG-033)`() {
        val form = SessionEditing.formOf(saved(ride, at(26, 10, 0), WeatherSource.AUTO), hasFtp = true, now, zone)

        val longer = form.copy(durationHoursText = "4", durationMinutesText = "0")
        assertTrue(longer.forecastOutdated)
        assertTrue(longer.forecastDurationOnlyChanged)
        val moved = form.copy(startTimeText = "11:00")
        assertTrue(moved.forecastOutdated)
        assertFalse(moved.forecastDurationOnlyChanged)
    }

    @Test
    fun `a power mode falls back to the sport default when the profile has no FTP anymore`() {
        val form = SessionEditing.formOf(saved(ride, at(26, 9, 30)), hasFtp = false, now, zone)
        assertEquals(IntensityMode.LEVEL, form.intensityMode)
    }

    @Test
    fun `change kind - start only, targets, nothing`() {
        val record = SavedSessionRecord(1, ride, at(26, 9, 30))
        assertEquals(SessionChange.NONE, SessionEditing.changeOf(record, ride, at(26, 9, 30)))
        assertEquals(SessionChange.START_ONLY, SessionEditing.changeOf(record, ride, at(27, 7, 0)))
        assertEquals(
            SessionChange.TARGETS,
            SessionEditing.changeOf(record, ride.copy(durationMinutes = 180.0), at(26, 9, 30))
        )
        assertEquals(
            SessionChange.TARGETS,
            SessionEditing.changeOf(record, ride.copy(temperatureCelsius = 30.0), at(27, 7, 0))
        )
    }

    @Test
    fun `only draft and planned sessions are editable (CA4)`() {
        val session = saved(ride, at(26, 9, 30))
        assertTrue(session.copy(status = SessionStatus.DRAFT).editable)
        assertTrue(session.copy(status = SessionStatus.PLANNED).editable)
        listOf(SessionStatus.RUNNING, SessionStatus.PAUSED, SessionStatus.DONE, SessionStatus.ABANDONED).forEach {
            assertFalse(session.copy(status = it).editable)
        }
    }

    @Test
    fun `an unreadable snapshot is rebuilt from the columns`() {
        val session = saved(ride, at(26, 9, 30)).copy(inputsJson = "not json")
        val request = session.storedRequest()
        assertEquals(Sport.CYCLING, request.sport)
        assertEquals(150.0, request.durationMinutes!!, 0.0)
        assertEquals(0.72, request.intensityFactor!!, 0.0)
    }
}

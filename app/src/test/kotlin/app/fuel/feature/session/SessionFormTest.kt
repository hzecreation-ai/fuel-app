package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.FieldIssue
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionOriginInfo
import app.fuel.domain.SessionPrefill
import app.fuel.domain.StartDay
import app.fuel.engine.InputError
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionFormTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val now = Instant.parse("2026-11-25T08:07:00Z") // 09:07 à Paris
    private val cyclist =
        UserProfile(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0, sweatProfile = SweatProfile.HEAVY)

    @Test
    fun `initial form follows the profile and starts at the next quarter hour`() {
        val form = SessionForm.initial(cyclist, now, zone)
        assertEquals(Sport.CYCLING, form.sport)
        assertEquals(IntensityMode.IF, form.intensityMode)
        assertEquals("09:15", form.startTimeText)
        assertEquals(StartDay.TODAY, form.startDay)

        val late = SessionForm.initial(
            UserProfile(mainSport = Sport.TRAIL),
            Instant.parse("2026-11-25T22:55:00Z"),
            zone
        )
        assertEquals("00:00", late.startTimeText)
        assertEquals(StartDay.TOMORROW, late.startDay)
        assertEquals(IntensityMode.LEVEL, late.intensityMode)
    }

    @Test
    fun `power modes only for cycling with a FTP`() {
        assertEquals(4, SessionForm.availableModes(Sport.CYCLING, hasFtp = true).size)
        assertEquals(
            listOf(IntensityMode.LEVEL, IntensityMode.RPE),
            SessionForm.availableModes(Sport.CYCLING, hasFtp = false)
        )
        assertEquals(
            listOf(IntensityMode.LEVEL, IntensityMode.RPE),
            SessionForm.availableModes(Sport.RUNNING, hasFtp = true)
        )
        val running = SessionForm.initial(cyclist, now, zone).withSport(Sport.RUNNING, hasFtp = true)
        assertEquals(IntensityMode.LEVEL, running.intensityMode)
    }

    @Test
    fun `request is built from the text fields and the profile`() {
        val form = SessionForm.initial(cyclist, now, zone).copy(
            durationHoursText = "1",
            durationMinutesText = "25",
            intensityFactorText = "0,70",
            temperatureText = "-3,5"
        )
        val request = form.toRequest(cyclist)!!
        assertEquals(85.0, request.durationMinutes!!, 0.0)
        assertEquals(210.0, request.ftpWatts!!, 0.0)
        assertEquals(0.70, request.intensityFactor!!, 0.0)
        assertNull(request.variabilityIndex)
        assertEquals(-3.5, request.temperatureCelsius!!, 0.0)
        assertEquals(SweatProfile.HEAVY, request.sweatProfile)
        assertEquals(70.0, request.bodyMassKg!!, 0.0)
        assertEquals(WeatherSource.MANUAL, form.weatherSource)
    }

    @Test
    fun `unreadable or missing fields are reported`() {
        val form = SessionForm.initial(
            cyclist,
            now,
            zone
        ).copy(startTimeText = "25:00", durationMinutesText = "1h", intensityFactorText = "")
        val issues = form.fieldIssues()
        assertEquals(FieldIssue.INVALID, issues[SessionField.START_TIME])
        assertEquals(FieldIssue.INVALID, issues[SessionField.DURATION])
        assertEquals(FieldIssue.REQUIRED, issues[SessionField.INTENSITY_FACTOR])
        assertNull(form.toRequest(cyclist))
    }

    @Test
    fun `trail duration is optional when a distance is given`() {
        val trail = SessionForm.initial(UserProfile(mainSport = Sport.TRAIL), now, zone)
        assertEquals(FieldIssue.REQUIRED, trail.fieldIssues()[SessionField.DURATION])
        val withCourse = trail.copy(distanceText = "20", elevationText = "1000")
        assertTrue(withCourse.fieldIssues().isEmpty())
        assertEquals(1000.0, withCourse.toRequest(UserProfile())!!.elevationGainM!!, 0.0)
    }

    @Test
    fun `start time is computed for today or tomorrow`() {
        val form = SessionForm.initial(cyclist, now, zone).copy(startTimeText = "7h30", startDay = StartDay.TOMORROW)
        assertEquals(Instant.parse("2026-11-26T06:30:00Z").toEpochMilli(), form.startAtMillis(now, zone))
        assertEquals(LocalTime.of(7, 5), SessionForm.parseTime("07:05"))
        assertNull(SessionForm.parseTime("7"))
    }

    @Test
    fun `prefill from an external session fills the form`() {
        val prefill = SessionPrefill(
            sport = Sport.CYCLING,
            startAtMillis = Instant.parse("2026-11-26T07:00:00Z").toEpochMilli(),
            durationMinutes = 150,
            intensityMode = IntensityMode.IF,
            intensityFactor = 0.75,
            plannedWorkJoules = 1_500_000.0,
            origin = SessionOriginInfo(SessionOrigin.INTERVALS, "evt-1", "Sortie Z2")
        )
        val form = SessionForm.initial(cyclist, now, zone).prefilled(prefill, cyclist, now, zone)
        assertEquals(StartDay.TOMORROW, form.startDay)
        assertEquals("08:00", form.startTimeText)
        assertEquals("2", form.durationHoursText)
        assertEquals("30", form.durationMinutesText)
        assertEquals("0,75", form.intensityFactorText)
        assertEquals(1_500_000.0, form.toRequest(cyclist)!!.plannedWorkJoules!!, 0.0)
        assertEquals("evt-1", form.origin.externalId)
    }

    @Test
    fun `weather insertion point marks the source as automatic`() {
        val form = SessionForm().withWeather(18.4, 72.0)
        assertEquals("18,4", form.temperatureText)
        assertEquals("72", form.humidityText)
        assertEquals(WeatherSource.AUTO, form.weatherSource)
        assertEquals(WeatherSource.MANUAL, form.copy(weatherFromForecast = false).weatherSource)
        assertEquals(WeatherSource.NONE, SessionForm().weatherSource)
    }

    @Test
    fun `engine errors point to their field`() {
        assertEquals(SessionField.DURATION, SessionForm.fieldOf(InputError.DURATION_TOO_SHORT))
        assertEquals(SessionField.TEMPERATURE, SessionForm.fieldOf(InputError.TEMPERATURE_OUT_OF_RANGE))
        assertNull(SessionForm.fieldOf(InputError.FTP_OUT_OF_RANGE))
    }

    @Test
    fun `review fixes - round hour, elevation without distance, first field in screen order`() {
        assertEquals(LocalTime.of(7, 0), SessionForm.parseTime("7h"))
        val trail = SessionForm(sport = Sport.TRAIL, startTimeText = "08:00", elevationText = "1500")
        assertTrue(trail.elevationIgnored)
        assertEquals(false, trail.copy(distanceText = "20").elevationIgnored)
        val errors = listOf(InputError.TEMPERATURE_OUT_OF_RANGE, InputError.DISTANCE_OUT_OF_RANGE)
        assertEquals(SessionField.DISTANCE, trail.copy(durationHoursText = "2").firstErrorField(errors))
        assertEquals(SessionField.START_TIME, trail.copy(startTimeText = "").firstErrorField(errors))
    }
}

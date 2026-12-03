package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.FieldIssue
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionPrefill
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-154 (décision du porteur du 02/12/2026) : une séance Intervals.icu à **date seule** pré-remplit le formulaire
 * avec l'heure vide, à saisir ; une heure posée (même 00:00) est pré-remplie telle quelle.
 */
class SessionFormUnknownTimeTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val now = Instant.parse("2026-11-25T08:07:00Z")
    private val profile = UserProfile(mainSport = Sport.CYCLING)

    private fun prefill(start: String, defaulted: Boolean) = SessionPrefill(
        sport = Sport.RUNNING,
        startAtMillis = LocalDateTime.parse(start).atZone(zone).toInstant().toEpochMilli(),
        durationMinutes = 75,
        intensityMode = IntensityMode.LEVEL,
        level = IntensityLevel.TEMPO,
        startTimeDefaulted = defaulted
    )

    private fun form(start: String, defaulted: Boolean) =
        SessionForm.initial(profile, now, zone).prefilled(prefill(start, defaulted), profile, now, zone)

    @Test
    fun `CA1 a date-only event leaves the time empty and flagged, the rest prefilled`() {
        val form = form("2026-11-28T09:00:00", defaulted = true)

        assertEquals("", form.startTimeText)
        assertTrue(form.startTimeDefaulted)
        assertEquals("2026-11-28", form.startDateIso)
        assertEquals(Sport.RUNNING, form.sport)
        assertEquals("1", form.durationHoursText)
        assertEquals("15", form.durationMinutesText)
        assertEquals(IntensityLevel.TEMPO, form.level)
    }

    @Test
    fun `CA3 a real time, midnight included, is prefilled as is without help`() {
        listOf("00:00", "00:30", "08:15").forEach { time ->
            val form = form("2026-11-28T$time:00", defaulted = false)
            assertEquals(time, form.startTimeText)
            assertFalse(form.startTimeDefaulted)
        }
    }

    @Test
    fun `CA4 calculating without the time flags START_TIME as required and gives no request`() {
        val form = form("2026-11-28T09:00:00", defaulted = true)

        assertEquals(FieldIssue.REQUIRED, form.fieldIssues()[SessionField.START_TIME])
        assertEquals(SessionField.START_TIME, form.firstErrorField(emptyList()))
        assertNull(form.toRequest(profile))
        assertNull(form.startAtMillis(now, zone))
    }

    @Test
    fun `CA5 typing 00_00 makes a valid form at midnight of the planned day, help hidden`() {
        val form = form("2026-11-28T09:00:00", defaulted = true).copy(startTimeText = "00:00")

        assertTrue(form.fieldIssues().isEmpty())
        assertFalse(form.startTimeDefaulted)
        assertNotNull(form.toRequest(profile))
        assertEquals(
            LocalDateTime.parse("2026-11-28T00:00:00").atZone(zone).toInstant().toEpochMilli(),
            form.startAtMillis(now, zone)
        )
    }

    @Test
    fun `CA6 typing 18_00 puts the weather window at 18_00`() {
        val form = form("2026-11-28T09:00:00", defaulted = true).copy(startTimeText = "18:00")

        assertTrue(form.departureKey, form.departureKey.contains("18:00"))
        assertTrue(form.weatherWindowKey.startsWith(form.departureKey))
        assertEquals(
            LocalDateTime.parse("2026-11-28T18:00:00").atZone(zone).toInstant().toEpochMilli(),
            form.startAtMillis(now, zone)
        )
    }
}

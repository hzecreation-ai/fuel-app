package app.fuel.feature.session

import app.fuel.data.model.UserProfile
import app.fuel.domain.FieldIssue
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionPrefill
import app.fuel.domain.StartDay
import app.fuel.engine.Sport
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-159 (décision du chef de projet, cohérente avec BUG-154) : « Planifier ce jour-là » (ticket 082) pré-remplit le
 * **jour** choisi et laisse l'heure **vide**, à saisir (« obligatoire » tant qu'elle l'est) ; aucune heure inventée.
 */
class SessionFormPlanDayTest {
    private val zone = ZoneId.of("Europe/Paris")

    /** Mercredi 25 novembre 2026, 15:07 : un départ à 09:00 aujourd'hui serait déjà passé. */
    private val now = Instant.parse("2026-11-25T14:07:00Z")
    private val profile = UserProfile(mainSport = Sport.CYCLING)

    private fun form(day: LocalDate) = SessionForm.initial(profile, now, zone).prefilled(
        SessionPrefill(startAtMillis = day.atStartOfDay(zone).toInstant().toEpochMilli(), askStartTime = true),
        profile,
        now,
        zone
    )

    @Test
    fun `today keeps today with an empty time to enter, never a past departure`() {
        val form = form(LocalDate.of(2026, 11, 25))

        assertEquals(StartDay.TODAY, form.startDay)
        assertNull(form.startDateIso)
        assertEquals("", form.startTimeText)
        assertTrue(form.startTimeDefaulted)
        assertTrue(form.startTimeAsked)
        assertEquals(FieldIssue.REQUIRED, form.fieldIssues()[SessionField.START_TIME])
        assertEquals(SessionField.START_TIME, form.firstErrorField(emptyList()))
    }

    @Test
    fun `another day keeps the chosen date, the time is asked, not invented`() {
        val tomorrow = form(LocalDate.of(2026, 11, 26))
        assertEquals(StartDay.TOMORROW, tomorrow.startDay)
        assertEquals("", tomorrow.startTimeText)

        val saturday = form(LocalDate.of(2026, 11, 28))
        assertEquals("2026-11-28", saturday.startDateIso)
        assertEquals("", saturday.startTimeText)
        assertEquals(FieldIssue.REQUIRED, saturday.fieldIssues()[SessionField.START_TIME])
    }

    @Test
    fun `once a time is typed the field is valid and the help goes away`() {
        val typed = form(LocalDate.of(2026, 11, 28)).copy(startTimeText = "07:30")
        assertFalse(typed.startTimeDefaulted)
        assertNull(typed.fieldIssues()[SessionField.START_TIME])
    }
}

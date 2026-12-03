package app.fuel.feature.session

import app.fuel.domain.ReplanDay
import app.fuel.domain.ReplanForm
import app.fuel.domain.ReplanIssue
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ticket 053 (CA2) : choix du nouveau départ, seul un départ futur est accepté. */
class ReplanFormTest {
    private val zone = ZoneId.of("Europe/Paris")

    // Mardi 1er décembre 2026, 12:00 à Paris.
    private val now = ZonedDateTime.of(2026, 12, 1, 12, 0, 0, 0, zone).toInstant()
    private val today = LocalDate.of(2026, 12, 1)

    private fun at(date: LocalDate, hour: Int, minute: Int) =
        ZonedDateTime.of(date, java.time.LocalTime.of(hour, minute), zone).toInstant().toEpochMilli()

    @Test
    fun `initial choice keeps the original time, today if still ahead, otherwise tomorrow`() {
        val lateYesterday = at(today.minusDays(1), 18, 30)
        assertEquals(ReplanForm(ReplanDay.TODAY, null, "18:30"), ReplanForm.initial(lateYesterday, now, zone))

        val morningYesterday = at(today.minusDays(1), 9, 30)
        assertEquals(ReplanForm(ReplanDay.TOMORROW, null, "09:30"), ReplanForm.initial(morningYesterday, now, zone))
    }

    @Test
    fun `start is computed for today, tomorrow and a calendar date`() {
        assertEquals(at(today, 18, 0), ReplanForm(ReplanDay.TODAY, null, "18h").startAtMillis(now, zone))
        assertEquals(
            at(today.plusDays(1), 7, 30),
            ReplanForm(ReplanDay.TOMORROW, null, "7:30").startAtMillis(now, zone)
        )
        val date = LocalDate.of(2026, 12, 12)
        val other = ReplanForm(ReplanDay.TODAY, null, "07:00").withDate(date)
        assertEquals(ReplanDay.OTHER, other.day)
        assertEquals(at(date, 7, 0), other.startAtMillis(now, zone))
        assertNull(other.issue(now, zone))
    }

    @Test
    fun `a past time today, an unreadable time or a missing date is refused`() {
        assertEquals(ReplanIssue.PAST_START, ReplanForm(ReplanDay.TODAY, null, "11:59").issue(now, zone))
        assertEquals(ReplanIssue.PAST_START, ReplanForm(ReplanDay.TODAY, null, "12:00").issue(now, zone))
        assertNull(ReplanForm(ReplanDay.TODAY, null, "12:01").issue(now, zone))
        assertEquals(ReplanIssue.TIME_INVALID, ReplanForm(ReplanDay.TOMORROW, null, "").issue(now, zone))
        assertEquals(ReplanIssue.TIME_INVALID, ReplanForm(ReplanDay.TOMORROW, null, "25:00").issue(now, zone))
        assertEquals(ReplanIssue.DATE_NEEDED, ReplanForm(ReplanDay.OTHER, null, "08:00").issue(now, zone))
        // Date du calendrier devenue passée (choix restauré après minuit).
        val yesterday = ReplanForm(ReplanDay.OTHER, today.minusDays(1).toString(), "23:00")
        assertEquals(ReplanIssue.PAST_START, yesterday.issue(now, zone))
    }

    @Test
    fun `the date stays the chosen day when the clock passes midnight`() {
        val form = ReplanForm(ReplanDay.TOMORROW, null, "08:00")
        val afterMidnight = Instant.parse("2026-12-01T23:30:00Z")
        // Demain se lit toujours par rapport au jour courant.
        assertEquals(at(LocalDate.of(2026, 12, 3), 8, 0), form.startAtMillis(afterMidnight, zone))
    }

    // --- Revue + QA du 01/12/2026 (docs/tests.md §47) : heure d'été / d'hiver ---

    @Test
    fun `Q-053-F1 a start in the spring-forward gap moves to the next valid hour`() {
        val beforeChange = ZonedDateTime.of(2027, 3, 27, 12, 0, 0, 0, zone).toInstant()
        // Dimanche 28 mars 2027 : 02:00 → 03:00 à Paris, 02:30 n'existe pas.
        val form = ReplanForm(ReplanDay.TOMORROW, null, "02:30")
        assertNull(form.issue(beforeChange, zone))
        assertEquals(Instant.parse("2027-03-28T01:30:00Z").toEpochMilli(), form.startAtMillis(beforeChange, zone))
    }

    @Test
    fun `Q-053-F2 a start in the autumn overlap keeps the first occurrence`() {
        val beforeChange = ZonedDateTime.of(2026, 10, 24, 12, 0, 0, 0, zone).toInstant()
        // Dimanche 25 octobre 2026 : 02:30 existe deux fois ; la première (heure d'été) est retenue.
        val form = ReplanForm(ReplanDay.TOMORROW, null, "02:30")
        assertEquals(Instant.parse("2026-10-25T00:30:00Z").toEpochMilli(), form.startAtMillis(beforeChange, zone))
    }

    @Test
    fun `Q-053-F3 the original time is proposed in the local zone, seconds dropped`() {
        val withSeconds = ZonedDateTime.of(2026, 11, 30, 18, 30, 42, 0, zone).toInstant().toEpochMilli()
        assertEquals(ReplanForm(ReplanDay.TODAY, null, "18:30"), ReplanForm.initial(withSeconds, now, zone))
        // Heure d'origine égale à l'heure actuelle : départ non futur, demain est proposé.
        val sameMinute = ZonedDateTime.of(2026, 11, 30, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(ReplanDay.TOMORROW, ReplanForm.initial(sameMinute, now, zone).day)
    }
}

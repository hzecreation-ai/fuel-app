package app.fuel.ui.components

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 082 : règles pures du calendrier mensuel (grille lundi → dimanche, navigation, titres). */
class MonthCalendarModelTest {
    @Test
    fun `december 2026 starts on Monday 30 November and ends on Sunday 3 January`() {
        val weeks = MonthCalendarModel.weeks(YearMonth.of(2026, 12))
        assertEquals(5, weeks.size)
        assertTrue(weeks.all { it.size == 7 })
        assertEquals(LocalDate.of(2026, 11, 30), weeks.first().first())
        assertEquals(LocalDate.of(2027, 1, 3), weeks.last().last())
        assertTrue(weeks.all { it.first().dayOfWeek == DayOfWeek.MONDAY })
    }

    @Test
    fun `a month can take 6 rows, or 4 when it fits exactly`() {
        // Août 2026 : commence un samedi, 31 jours ⇒ 6 rangées.
        assertEquals(6, MonthCalendarModel.weeks(YearMonth.of(2026, 8)).size)
        // Février 2027 : commence un lundi, 28 jours ⇒ 4 rangées.
        assertEquals(4, MonthCalendarModel.weeks(YearMonth.of(2027, 2)).size)
    }

    @Test
    fun `previous and next month keep the day number, bounded to the last day`() {
        assertEquals(LocalDate.of(2026, 11, 2), MonthCalendarModel.shiftMonth(LocalDate.of(2026, 12, 2), -1))
        assertEquals(LocalDate.of(2027, 1, 2), MonthCalendarModel.shiftMonth(LocalDate.of(2026, 12, 2), 1))
        assertEquals(LocalDate.of(2026, 11, 30), MonthCalendarModel.shiftMonth(LocalDate.of(2026, 12, 31), -1))
        assertEquals(LocalDate.of(2027, 2, 28), MonthCalendarModel.shiftMonth(LocalDate.of(2027, 1, 31), 1))
    }

    @Test
    fun `title and column letters in French`() {
        assertEquals("Décembre 2026", MonthCalendarModel.title(YearMonth.of(2026, 12)))
        assertEquals(listOf("L", "M", "M", "J", "V", "S", "D"), MonthCalendarModel.letters())
    }

    @Test
    fun `the dot says there is more than one session`() {
        val day = LocalDate.of(2026, 12, 2)
        assertFalse(CalendarDay(day, 1, CalendarDisc.Ready).hasMore)
        assertTrue(CalendarDay(day, 2, CalendarDisc.Ready).hasMore)
    }
}

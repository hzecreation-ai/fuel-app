package app.fuel.network.intervals

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA BUG-033 CA1 : heures Intervals.icu proches de minuit, formats de date. */
class StartTimeDefaultQaTest {
    private fun startOf(text: String?) =
        PlannedWorkoutMapper.map(EventDto(id = 1, type = "Ride", startDateLocal = text, movingTime = 7_200.0))

    @Test
    fun `real time at 00_30 is kept, not defaulted`() {
        for (text in listOf("2026-12-02T00:30:00", "2026-12-02T00:30", "2026-12-02T00:30:00.000Z")) {
            val workout = startOf(text)
            assertEquals(text, LocalDateTime.parse("2026-12-02T00:30:00"), workout.start)
            assertFalse(text, workout.startTimeDefaulted)
        }
    }

    @Test
    fun `one minute past midnight and seconds are real times`() {
        assertFalse(startOf("2026-12-02T00:01:00").startTimeDefaulted)
        assertFalse(startOf("2026-12-02T00:00:30").startTimeDefaulted)
    }

    @Test
    fun `midnight is a real time, only a date without time is defaulted (owner decision 30_11)`() {
        for (text in listOf("2026-12-02T00:00", "2026-12-02T00:00:00", "2026-12-02T00:00:00.000")) {
            val workout = startOf(text)
            assertEquals(text, LocalDateTime.parse("2026-12-02T00:00:00"), workout.start)
            assertFalse(text, workout.startTimeDefaulted)
        }
        val dateOnly = startOf(" 2026-12-02 ")
        assertEquals(LocalDateTime.parse("2026-12-02T09:00:00"), dateOnly.start)
        assertTrue(dateOnly.startTimeDefaulted)
    }
}

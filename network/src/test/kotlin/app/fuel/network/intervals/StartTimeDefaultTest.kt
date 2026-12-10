package app.fuel.network.intervals

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Heure de départ d'un événement Intervals.icu (BUG-033 CA1) : heure planifiée, ou 09:00 si journée entière. */
class StartTimeDefaultTest {
    private fun startOf(text: String?) =
        PlannedWorkoutMapper.map(EventDto(id = 1, type = "Ride", startDateLocal = text))

    @Test
    fun `planned time is kept as local time, midnight included`() {
        val midnight = startOf("2026-12-02T00:00:00Z")
        assertEquals(LocalDateTime.parse("2026-12-02T00:00:00"), midnight.start)
        assertFalse(midnight.startTimeDefaulted)
        val workout = startOf("2026-12-02T10:00:00")

        assertEquals(LocalDateTime.parse("2026-12-02T10:00:00"), workout.start)
        assertFalse(workout.startTimeDefaulted)
    }

    @Test
    fun `event without time starts at 09_00 by default, flagged`() {
        for (text in listOf("2026-12-02", " 2026-12-02 ")) {
            val workout = startOf(text)

            assertEquals(text, LocalDateTime.parse("2026-12-02T09:00:00"), workout.start)
            assertTrue(text, workout.startTimeDefaulted)
        }
    }

    @Test
    fun `no or unreadable date gives no start`() {
        assertNull(startOf(null).start)
        assertNull(startOf("demain").start)
        assertFalse(startOf("demain").startTimeDefaulted)
    }
}

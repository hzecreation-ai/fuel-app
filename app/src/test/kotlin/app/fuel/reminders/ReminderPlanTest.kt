package app.fuel.reminders

import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures.intake
import app.fuel.testing.LiveFixtures.session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Logique pure des rappels de la séance en cours (ticket 015). */
class ReminderPlanTest {
    private val min = 60_000L

    private fun reminder(id: Long?, offsetMin: Int, key: String = id?.let { "i$it" } ?: "h$offsetMin") =
        LiveReminder(key, id, offsetMin * 60, "Gel", "25 g glucides")

    @Test
    fun `elapsed time excludes pauses and freezes while paused or after the end`() {
        val running = session(startedAt = 0, pausedTotalMs = 5 * min)
        assertEquals(25 * min, ReminderPlan.elapsedMs(running, 30 * min))
        val paused = session(status = SessionStatus.PAUSED, startedAt = 0, pausedAt = 20 * min)
        assertEquals(20 * min, ReminderPlan.elapsedMs(paused, 50 * min))
        val done = session(status = SessionStatus.DONE, startedAt = 0).copy(endedAt = 90 * min)
        assertEquals(90 * min, ReminderPlan.elapsedMs(done, 500 * min))
        assertEquals(0, ReminderPlan.elapsedMs(session(status = SessionStatus.PLANNED, startedAt = null), 10 * min))
    }

    @Test
    fun `finished pauses shift every planned reminder (RAP-1 CA3)`() {
        val start = 1_000_000L
        assertEquals(start + 20 * min, ReminderPlan.plannedWallMs(session(startedAt = start), 20 * 60))
        assertEquals(
            start + 27 * min,
            ReminderPlan.plannedWallMs(session(startedAt = start, pausedTotalMs = 7 * min), 20 * 60)
        )
    }

    @Test
    fun `only the next 50 pending reminders are scheduled`() {
        // 600 prises (48 h toutes les 5 min, ScheduleParameters.maxIntakes) : note du ticket 007.
        val reminders = (1..600).map { reminder(it.toLong(), it * 5) }
        val statuses = reminders.associate { it.intakeId!! to IntakeStatus.PENDING }
        val upcoming = ReminderPlan.upcoming(session(durationMin = 2880), reminders, statuses, 0)
        assertEquals(ReminderPlan.MAX_SCHEDULED_ALARMS, upcoming.size)
        assertEquals((1..50).map { it * 5 * 60 }, upcoming.map { it.offsetSec })
        // Après 100 prises traitées, la fenêtre glisse.
        val later = statuses + (1L..100L).associateWith { IntakeStatus.TAKEN }
        assertEquals(101 * 5 * 60, ReminderPlan.upcoming(session(), reminders, later, 0).first().offsetSec)
    }

    @Test
    fun `nothing is scheduled outside a running session`() {
        val reminders = listOf(reminder(1, 20))
        val statuses = mapOf(1L to IntakeStatus.PENDING)
        for (status in listOf(SessionStatus.PAUSED, SessionStatus.DONE, SessionStatus.PLANNED)) {
            assertTrue(ReminderPlan.upcoming(session(status = status), reminders, statuses, 0).isEmpty())
            assertTrue(ReminderPlan.due(session(status = status), reminders, statuses, 30 * min).isEmpty())
        }
    }

    @Test
    fun `due reminders are pending intakes whose time has come, never drink-only reminders`() {
        val reminders = listOf(reminder(1, 20), reminder(2, 40), reminder(null, 30), reminder(3, 60))
        val statuses = mapOf(1L to IntakeStatus.PENDING, 2L to IntakeStatus.FIRED, 3L to IntakeStatus.PENDING)
        val due = ReminderPlan.due(session(), reminders, statuses, 45 * min)
        assertEquals(listOf("i1"), due.map { it.key })
        // Le rappel de boisson seul passé n'est plus « à envoyer » ; celui à venir l'est.
        val upcoming = ReminderPlan.upcoming(session(), reminders, statuses, 25 * min)
        assertEquals(listOf("h30", "i3"), upcoming.map { it.key })
    }

    @Test
    fun `current intake is the oldest unanswered one, else the next pending`() {
        val intakes = listOf(
            intake(1, 20, IntakeStatus.TAKEN),
            intake(2, 40, IntakeStatus.FIRED),
            intake(3, 60, IntakeStatus.FIRED),
            intake(4, 80)
        )
        assertEquals(2L, ReminderPlan.current(intakes)?.id)
        assertEquals(4L, ReminderPlan.current(intakes.take(1) + intakes.last())?.id)
        assertNull(ReminderPlan.current(listOf(intake(1, 20, IntakeStatus.SKIPPED))))
    }

    @Test
    fun `formats use tabular friendly fixed widths`() {
        assertEquals("1:12:45", ReminderPlan.formatChrono((72 * 60 + 45) * 1_000L))
        assertEquals("0:00:00", ReminderPlan.formatChrono(-5))
        assertEquals("6:20", ReminderPlan.formatCountdown(380_000))
        // Arrondi à la seconde supérieure : jamais « 0:00 » avant l'échéance.
        assertEquals("0:01", ReminderPlan.formatCountdown(1))
        assertEquals("1:05:00", ReminderPlan.formatCountdown(65 * min))
        assertEquals("1:20", ReminderPlan.formatSessionTime(80 * min))
    }

    @Test
    fun `notification texts never exceed 40 characters nor cut an emoji`() {
        assertEquals("Gel", ReminderPlan.fitNotificationText("Gel"))
        val long = ReminderPlan.fitNotificationText("x".repeat(38) + "😀😀")
        assertTrue(long, long.length <= ReminderPlan.MAX_NOTIFICATION_TEXT)
        assertTrue(long, long.endsWith("…"))
        assertTrue(long, !Character.isHighSurrogate(long[long.length - 2]))
    }
}

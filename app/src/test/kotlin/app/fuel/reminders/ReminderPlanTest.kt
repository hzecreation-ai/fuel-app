package app.fuel.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPlanTest {
    private val minute = 60_000L
    private val session = PocSession(
        id = 1,
        startWallMs = 1_000_000L,
        intervalMs = 20 * minute,
        intakeCount = 18,
        variant = AlarmVariant.EXACT_ALLOW_WHILE_IDLE,
        fgsMode = FgsMode.SPECIAL_USE,
        status = SessionStatus.RUNNING
    )

    @Test
    fun plannedTimesAreRegularFromStart() {
        assertEquals(1_000_000L + 20 * minute, ReminderPlan.plannedWallMs(session, 1))
        assertEquals(1_000_000L + 360 * minute, ReminderPlan.plannedWallMs(session, 18))
    }

    @Test(expected = IllegalArgumentException::class)
    fun indexOutsidePlanIsRejected() {
        ReminderPlan.plannedWallMs(session, 19)
    }

    @Test
    fun dueIndicesOnlyContainsPastUnhandledIntakes() {
        val now = session.startWallMs + 61 * minute
        val handled = session.copy(handledIndices = setOf(1))
        assertEquals(listOf(2, 3), ReminderPlan.dueIndices(handled, now))
        assertEquals(emptyList<Int>(), ReminderPlan.dueIndices(handled.copy(status = SessionStatus.PAUSED), now))
    }

    @Test
    fun pauseThenResumeShiftsRemainingIntakesByPauseDuration() {
        val paused = ReminderPlan.pause(session, session.startWallMs + 30 * minute)
        assertEquals(SessionStatus.PAUSED, paused.status)
        val resumed = ReminderPlan.resume(paused, session.startWallMs + 45 * minute)
        assertEquals(SessionStatus.RUNNING, resumed.status)
        assertEquals(15 * minute, resumed.pausedTotalMs)
        assertEquals(session.startWallMs + 55 * minute, ReminderPlan.plannedWallMs(resumed, 2))
        // Le temps de séance affiché ne compte pas la pause.
        assertEquals(40 * minute, ReminderPlan.sessionTimeMs(resumed, 2))
    }

    @Test
    fun resumeWithoutPauseIsNoOp() {
        assertEquals(session, ReminderPlan.resume(session, 123))
    }

    @Test
    fun sessionFinishesWhenAllIntakesHandled() {
        var s = session.copy(intakeCount = 2)
        s = ReminderPlan.markHandled(s, 1)
        assertEquals(SessionStatus.RUNNING, s.status)
        assertEquals(2, ReminderPlan.nextPending(s))
        s = ReminderPlan.markHandled(s, 2)
        assertEquals(SessionStatus.FINISHED, s.status)
        assertEquals(null, ReminderPlan.nextPending(s))
    }

    @Test
    fun sessionTimeIsFormattedAsHoursMinutes() {
        assertEquals("0:20", ReminderPlan.formatSessionTime(20 * minute))
        assertEquals("1:20", ReminderPlan.formatSessionTime(80 * minute))
        assertEquals("6:00", ReminderPlan.formatSessionTime(360 * minute + 59_999))
        assertEquals("0:00", ReminderPlan.formatSessionTime(-5))
    }

    @Test
    fun notificationTextIsCappedAt40Characters() {
        val long = "x".repeat(60)
        val fitted = ReminderPlan.fitNotificationText(long)
        assertEquals(ReminderPlan.MAX_NOTIFICATION_TEXT, fitted.length)
        assertTrue(fitted.endsWith("…"))
        assertEquals("Prise 1/18 · 0:20", ReminderPlan.fitNotificationText("Prise 1/18 · 0:20"))
    }
}

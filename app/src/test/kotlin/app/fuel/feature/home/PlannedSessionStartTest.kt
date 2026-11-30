package app.fuel.feature.home

import app.fuel.data.model.SessionStatus
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 040, CA1, CA3 et CA5 : séances qui montrent l'icône « lecture » (plan et horaires enregistrés). */
class PlannedSessionStartTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val today = LocalDate.of(2026, 11, 30)

    private fun at(date: LocalDate, hour: Int = 9) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun item(
        hasPlan: Boolean = true,
        hasSchedule: Boolean = true,
        outdated: Boolean = false,
        status: SessionStatus = SessionStatus.PLANNED,
        startAt: Long = at(today)
    ) = plannedFixture(1).let {
        it.copy(
            session = it.session.copy(status = status, plannedStartAt = startAt),
            hasPlan = hasPlan,
            hasSchedule = hasSchedule,
            scheduleOutdated = outdated
        )
    }

    @Test
    fun `a planned session with a plan and intake times, today or later, can be started`() {
        assertTrue(PlannedSessionStart.canStart(item(), today, zone))
        // Plus tôt dans la journée : toujours démarrable (départ en retard).
        assertTrue(PlannedSessionStart.canStart(item(startAt = at(today, hour = 0)), today, zone))
        assertTrue(PlannedSessionStart.canStart(item(startAt = at(today.plusDays(3))), today, zone))
    }

    @Test
    fun `no play icon without a plan`() {
        assertFalse(PlannedSessionStart.canStart(item(hasPlan = false), today, zone))
    }

    @Test
    fun `no play icon on a session from a past day`() {
        assertFalse(PlannedSessionStart.canStart(item(startAt = at(today.minusDays(1), hour = 23)), today, zone))
    }

    @Test
    fun `no play icon on a running, paused, done or abandoned session`() {
        for (status in SessionStatus.entries.filter { it != SessionStatus.PLANNED }) {
            assertFalse(status.name, PlannedSessionStart.canStart(item(status = status), today, zone))
        }
    }

    @Test
    fun `no play icon with a plan but no saved intake times (owner decision of 30 11)`() {
        assertFalse(PlannedSessionStart.canStart(item(hasSchedule = false), today, zone))
    }

    @Test
    fun `no play icon when intake times are to be recomputed (ticket 023)`() {
        assertFalse(PlannedSessionStart.canStart(item(hasSchedule = false, outdated = true), today, zone))
        assertFalse(PlannedSessionStart.canStart(item(outdated = true), today, zone))
    }
}

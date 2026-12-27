package app.fuel.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Calendrier du rappel de départ (ticket 126, CA6 et CA7 bis ; décision du porteur du 27/12/2026) : relances toutes
 * les 5 min jusqu'à 1 h après l'heure prévue (jamais après la fin de la séance), dernier rappel annoncé, retrait 5 min
 * après, « Dans 5 min » qui ne repousse pas la limite. Horloge simulée (instants passés en paramètre).
 */
class DepartureScheduleTest {
    private val h = 1_800_000_000_000L
    private val min = 60_000L

    /** Heures des rappels qui sonnent sans aucun appui (alarme suivie à chaque fois), jusqu'au retrait. */
    private fun alertsWithoutPress(cycle: DepartureCycle): Pair<List<Long>, Long> {
        val alerts = mutableListOf<Long>()
        var now = h - 2 * 60 * min
        while (true) {
            when (val phase = cycle.phaseAt(now)) {
                is DeparturePhase.Waiting -> now = phase.alarmAt

                is DeparturePhase.Showing -> {
                    if (alerts.lastOrNull() != now) alerts += now
                    now = phase.alarmAt
                }

                is DeparturePhase.Snoozed -> error("aucun appui")

                DeparturePhase.Over -> return alerts to now
            }
        }
    }

    @Test
    fun `before the planned time the only alarm is at the planned time`() {
        val cycle = DepartureCycle.of(h, durationMin = 240)
        assertEquals(DeparturePhase.Waiting(h), cycle.phaseAt(h - 2 * 60 * min))
        assertEquals(DeparturePhase.Showing(h + 5 * min, last = false), cycle.phaseAt(h))
    }

    @Test
    fun `a 4 h session is reminded at H then 12 times every 5 min up to H+60, removed at H+65 (CA6)`() {
        val (alerts, removedAt) = alertsWithoutPress(DepartureCycle.of(h, durationMin = 240))
        assertEquals((0..12).map { h + it * 5 * min }, alerts)
        assertEquals(12, alerts.size - 1)
        assertEquals(h + 65 * min, removedAt)
        // Le rappel de H+60 est annoncé comme le dernier.
        assertEquals(DeparturePhase.Showing(h + 65 * min, last = true), DepartureCycle.of(h, 240).phaseAt(h + 60 * min))
        assertEquals(
            DeparturePhase.Showing(h + 60 * min, last = false),
            DepartureCycle.of(h, 240).phaseAt(h + 55 * min)
        )
    }

    @Test
    fun `a 40 min session stops at its planned end, 8 relaunches at most (CA6)`() {
        val (alerts, removedAt) = alertsWithoutPress(DepartureCycle.of(h, durationMin = 40))
        assertEquals((0..8).map { h + it * 5 * min }, alerts)
        assertEquals(h + 45 * min, removedAt)
    }

    @Test
    fun `snooze at H+2 brings the reminder back at H+7, then every 5 min (CA7 bis)`() {
        val snoozed = DepartureCycle.of(h, 240).snoozedAt(h + 2 * min)!!
        assertEquals(h + 7 * min, snoozed.anchor)
        assertEquals(DeparturePhase.Snoozed(h + 7 * min), snoozed.phaseAt(h + 2 * min))
        assertEquals(DeparturePhase.Showing(h + 12 * min, last = false), snoozed.phaseAt(h + 7 * min))
        // La limite reste H+60 : dernier rappel à H+57, retrait à H+62.
        assertEquals(h + 57 * min, snoozed.lastAlertAt)
        assertEquals(h + 62 * min, snoozed.removeAt)
        assertEquals(DeparturePhase.Over, snoozed.phaseAt(h + 62 * min))
    }

    @Test
    fun `snooze at H+58 never relaunches after H+60 (CA7 bis)`() {
        assertNull(DepartureCycle.of(h, 240).snoozedAt(h + 58 * min))
        // À H+55 pile : relance à H+60, la dernière.
        val atLimit = DepartureCycle.of(h, 240).snoozedAt(h + 55 * min)!!
        assertEquals(DeparturePhase.Showing(h + 65 * min, last = true), atLimit.phaseAt(h + 60 * min))
    }

    @Test
    fun `swipe at H+3 counts as snooze, relaunch at H+8 (owner decision 27 12)`() {
        val swiped = DepartureCycle.of(h, 240).snoozedAt(h + 3 * min)!!
        assertEquals(DeparturePhase.Snoozed(h + 8 * min), swiped.phaseAt(h + 3 * min + 1))
    }

    @Test
    fun `an exact alarm a little early does not ring the same relaunch twice`() {
        val cycle = DepartureCycle.of(h, 240)
        assertEquals(h + 10 * min, cycle.nextAlertAfter(h + 5 * min - 500))
        assertTrue(cycle.phaseAt(h - 500) is DeparturePhase.Showing)
    }

    @Test
    fun `a session shorter than 5 min has only the reminder at H`() {
        val (alerts, removedAt) = alertsWithoutPress(DepartureCycle.of(h, durationMin = 3))
        assertEquals(listOf(h), alerts)
        assertEquals(h + 5 * min, removedAt)
    }
}

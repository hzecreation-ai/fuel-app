package app.fuel.feature.history

import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionStatus
import app.fuel.engine.Sport
import app.fuel.testing.LiveFixtures
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-g (CA9) : fiche et ligne d'historique d'une séance sans rappel (natation) : le prévu seul, sans
 * « Marquer pris » ni jauges réalisé / prévu ; vélo : inchangé.
 */
class SwimmingRecordTest {
    private val min = 60_000L

    private fun record(sport: Sport, status: SessionStatus = SessionStatus.DONE): SessionRecord {
        val session = LiveFixtures.session(status = status, startedAt = 0, durationMin = 180)
            .copy(sport = sport, endedAt = 180 * min)
        val intakes = listOf(LiveFixtures.intake(1, 60), LiveFixtures.intake(2, 90))
        return HistoryModel.recordOf(SessionDetails(session, emptyList(), intakes, null), null)
    }

    @Test
    fun `a finished swimming session shows the plan only, without marking intakes taken`() {
        val swim = record(Sport.SWIMMING)
        assertFalse(swim.tracksIntakes)
        assertTrue(swim.correctable)
        assertFalse(swim.intakesCorrectable)
        val comparison = RecordComparisonModel.of(swim)
        assertFalse(comparison.showsGauges)
        assertTrue(comparison.plannedOnly)
        assertFalse(comparison.noPlan)
        assertNull(comparison.summary)
    }

    @Test
    fun `a finished ride keeps its gauges and marking intakes taken`() {
        val ride = record(Sport.CYCLING)
        assertTrue(ride.tracksIntakes)
        assertTrue(ride.intakesCorrectable)
        val comparison = RecordComparisonModel.of(ride)
        assertTrue(comparison.showsGauges)
        assertFalse(comparison.plannedOnly)
    }

    @Test
    fun `a running swimming session shows nothing yet`() {
        val comparison = RecordComparisonModel.of(record(Sport.SWIMMING, SessionStatus.RUNNING))
        assertFalse(comparison.plannedOnly)
        assertFalse(comparison.showsGauges)
    }
}

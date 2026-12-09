package app.fuel.feature.history

import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.recovery.RecoveryAdvice
import app.fuel.engine.session.AfterAdvice
import app.fuel.testing.LiveFixtures
import org.junit.Assert.assertEquals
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

    @Test
    fun `BUG-208 - a past planned swimming session is not left as not started, a ride still is`() {
        val pool = record(Sport.SWIMMING, SessionStatus.PLANNED)
        assertEquals(RecordKind.DONE, pool.kind)
        assertFalse(pool.intakesCorrectable)
        assertEquals(RecordKind.NOT_STARTED, record(Sport.CYCLING, SessionStatus.PLANNED).kind)
        assertEquals(RecordKind.NOT_STARTED, record(Sport.RUNNING, SessionStatus.DRAFT).kind)
    }

    @Test
    fun `BUG-208 - the after advice of the engine comes with the recovery before the usual meal`() {
        val recovery = RecoveryAdvice(24.0, 30.0, 15.0)
        val swim = record(Sport.SWIMMING).copy(
            afterAdvice = listOf(AfterAdvice.DRINK_TO_THIRST, AfterAdvice.USUAL_MEAL),
            recovery = recovery
        )
        assertEquals(
            listOf(
                RecordAfterRow.Advice(AfterAdvice.DRINK_TO_THIRST),
                RecordAfterRow.Recovery(recovery),
                RecordAfterRow.Advice(AfterAdvice.USUAL_MEAL)
            ),
            RecordAfterAdvice.rows(swim)
        )
        // Sans repas habituel, la récupération vient à la fin ; sans conseil « après » (vélo), rien.
        assertEquals(
            listOf(RecordAfterRow.Advice(AfterAdvice.DRINK_TO_THIRST), RecordAfterRow.Recovery(recovery)),
            RecordAfterAdvice.rows(swim.copy(afterAdvice = listOf(AfterAdvice.DRINK_TO_THIRST)))
        )
        assertTrue(RecordAfterAdvice.rows(record(Sport.CYCLING).copy(recovery = recovery)).isEmpty())
    }

    @Test
    fun `BUG-208 - the record of a saved swimming session carries the after advice of the engine`() {
        val calculation = (SessionCalculator().calculate(pool) as SessionOutcome.Success).calculation
        val session = calculation.toSessionEntity(0L, WeatherSource.NONE)
            .copy(id = 1, status = SessionStatus.PLANNED, plannedStartAt = 0L)
        val record = recordWithTargetsOf(SessionDetails(session, emptyList(), emptyList(), null), UserProfile())

        assertTrue(record.nothingDuring)
        assertEquals(RecordKind.DONE, record.kind)
        assertEquals(calculation.advice.after, record.afterAdvice)
        assertTrue(record.afterAdvice.isNotEmpty())
        assertEquals(calculation.carbs.recovery, record.recovery)
    }

    private val pool = SessionRequest(
        sport = Sport.SWIMMING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = 60.0,
        level = IntensityLevel.TEMPO,
        bodyMassKg = 68.0,
        waterVenue = WaterVenue.POOL,
        waterTemperatureCelsius = 27.0
    )
}

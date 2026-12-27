package app.fuel.domain

import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.engine.Sport
import app.fuel.testing.LiveFixtures
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prédicat « séance prête » extrait de l'accueil (ticket 126, ADR 015 § 3.2) et éligibilité au rappel de départ
 * (ticket 126, D1 et D3 : séance simple, vélo, course ou trail ; ni natation ni triathlon).
 */
class PlannedSessionReadinessTest {
    private val zone = ZoneId.of("Europe/Paris")
    private val today = LocalDate.of(2026, 12, 28)
    private val eight = today.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()

    private val gel = ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0)

    private fun details(
        withItems: Boolean = true,
        intakes: Int = 3,
        intervalMin: Int? = 20,
        transform: (SessionEntity) -> SessionEntity = { it }
    ): SessionDetails {
        val session = transform(
            LiveFixtures.plannedEntity().copy(id = 7, plannedStartAt = eight, intakeIntervalMin = intervalMin)
        )
        return SessionDetails(
            session = session,
            items = if (withItems) listOf(SessionItemEntity(1, 7, null, gel.toJson(), 3.0)) else emptyList(),
            intakes = (1..intakes).map { LiveFixtures.intake(it.toLong(), it * 20, sessionId = 7) },
            feedback = null
        )
    }

    @Test
    fun `readiness reads plan, saved intake times and outdated times like the home screen`() {
        val ready = PlannedSessionReadiness.readiness(details().session, details())
        assertEquals(SessionReadiness(true, true, false, false), ready)
        assertTrue(ready.scheduleDone)

        // Horaires effacés après un calcul (intervalle connu) : « à recalculer » (ticket 023).
        val outdated = details(intakes = 0)
        assertEquals(
            SessionReadiness(hasPlan = true, hasSchedule = false, scheduleOutdated = true, nothingDuring = false),
            PlannedSessionReadiness.readiness(outdated.session, outdated)
        )
        // Jamais calculés : ni horaires ni « à recalculer ».
        val never = details(intakes = 0, intervalMin = null)
        assertFalse(PlannedSessionReadiness.readiness(never.session, never).scheduleOutdated)
        // Sans plan : rien.
        val empty = details(withItems = false)
        assertFalse(PlannedSessionReadiness.readiness(empty.session, empty).hasPlan)
        assertFalse(PlannedSessionReadiness.readiness(empty.session, null).hasPlan)
    }

    @Test
    fun `a ready cycling session has a departure reminder`() {
        assertTrue(PlannedSessionReadiness.hasDepartureReminder(details(), today, zone))
        assertTrue(
            PlannedSessionReadiness.hasDepartureReminder(details { it.copy(sport = Sport.RUNNING) }, today, zone)
        )
    }

    @Test
    fun `no departure reminder without intake times, with outdated times or without a plan (D1)`() {
        assertFalse(PlannedSessionReadiness.hasDepartureReminder(details(intakes = 0), today, zone))
        assertFalse(PlannedSessionReadiness.hasDepartureReminder(details(intakes = 0, intervalMin = null), today, zone))
        assertFalse(PlannedSessionReadiness.hasDepartureReminder(details(withItems = false), today, zone))
    }

    @Test
    fun `no departure reminder for swimming, pool or open water, nor for a triathlon (owner decision 27 12)`() {
        assertFalse(
            PlannedSessionReadiness.hasDepartureReminder(details { it.copy(sport = Sport.SWIMMING) }, today, zone)
        )
        assertFalse(
            PlannedSessionReadiness.hasDepartureReminder(
                details { it.copy(format = SessionFormat.MULTISPORT) },
                today,
                zone
            )
        )
    }

    @Test
    fun `no departure reminder for a session that is not planned or from a past day`() {
        for (status in SessionStatus.entries.filter { it != SessionStatus.PLANNED }) {
            assertFalse(
                status.name,
                PlannedSessionReadiness.hasDepartureReminder(details { it.copy(status = status) }, today, zone)
            )
        }
        assertFalse(PlannedSessionReadiness.hasDepartureReminder(details(), today.plusDays(1), zone))
    }
}

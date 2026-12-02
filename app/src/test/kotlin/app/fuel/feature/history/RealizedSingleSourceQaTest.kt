package app.fuel.feature.history

import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * QA du ticket 089 (CA3) : `HistoryModel.recordOf` est la seule source du réalisé (HIS-1 CA2) depuis la suppression de
 * `SessionRepository.realizedTotals`. Le test supprimé couvrait aussi les prises en attente et une prise « Pris » sans
 * élément du plan (ancienne prise ajoutée à la main, encore présente dans d'anciennes bases ou exports) : couverts ici.
 */
class RealizedSingleSourceQaTest {
    private val min = 60_000L

    private fun session(status: SessionStatus) =
        LiveFixtures.session(status = status, startedAt = 0, durationMin = 120).copy(endedAt = 90 * min)

    /** Une prise par statut, plus une prise « Pris » sans élément du plan. */
    private val intakes = listOf(
        LiveFixtures.intake(1, 20, IntakeStatus.PENDING, carbs = 11.0).copy(waterMl = 100.0, sodiumMg = 10.0),
        LiveFixtures.intake(2, 30, IntakeStatus.FIRED, carbs = 13.0).copy(waterMl = 200.0, sodiumMg = 20.0),
        LiveFixtures.intake(3, 40, IntakeStatus.TAKEN, carbs = 25.0).copy(waterMl = 150.0, sodiumMg = 100.0),
        LiveFixtures.intake(4, 50, IntakeStatus.SKIPPED, carbs = 17.0).copy(waterMl = 300.0, sodiumMg = 30.0),
        LiveFixtures.intake(5, 60, IntakeStatus.MISSED, carbs = 19.0).copy(waterMl = 400.0, sodiumMg = 40.0),
        LiveFixtures.intake(6, 70, IntakeStatus.TAKEN, carbs = 10.0)
            .copy(sessionItemId = null, waterMl = 100.0, sodiumMg = 0.0)
    )

    @Test
    fun `only taken intakes count, whatever the other statuses, an intake without plan item included`() {
        listOf(SessionStatus.DONE, SessionStatus.ABANDONED, SessionStatus.RUNNING, SessionStatus.PAUSED).forEach {
            val record = HistoryModel.recordOf(SessionDetails(session(it), emptyList(), intakes, null), null)

            assertEquals("$it", 35.0, record.carbs.taken, 1e-9)
            assertEquals("$it", 250.0, record.water.taken, 1e-9)
            assertEquals("$it", 100.0, record.sodium.taken, 1e-9)
            assertEquals("$it", 2, record.takenCount)
            // Le prévu garde toutes les lignes.
            assertEquals("$it", 95.0, record.carbs.planned, 1e-9)
        }
    }

    @Test
    fun `nothing taken gives zero, never a missing value`() {
        val none = intakes.map { if (it.status == IntakeStatus.TAKEN) it.copy(status = IntakeStatus.MISSED) else it }
        val record = HistoryModel.recordOf(SessionDetails(session(SessionStatus.DONE), emptyList(), none, null), null)

        assertEquals(0.0, record.carbs.taken, 0.0)
        assertEquals(0.0, record.water.taken, 0.0)
        assertEquals(0.0, record.sodium.taken, 0.0)
        assertEquals(0, record.takenCount)
    }
}

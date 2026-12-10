package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.SessionUpdateResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 085-d1 (revue de l'architecte du 085-d § 7) : « Mettre à jour » un triathlon, dans une seule transaction :
 * instantané et cinq segments remplacés sur la même séance, plan gardé, prises `PENDING` supprimées si demandé ; refusé
 * pour une séance en cours ou absente, et jamais de passage d'une séance simple à un triathlon ni l'inverse.
 */
@RunWith(RobolectricTestRunner::class)
class MultisportUpdateTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { 1_700_000_000_000L })
    }

    @After
    fun tearDown() = db.close()

    private val triathlon = TestData.session(
        sport = Sport.CYCLING
    ).copy(format = SessionFormat.MULTISPORT, durationMin = 165)

    private fun sport(position: Int, sport: Sport, minutes: Int, km: Double?) = SessionSegmentEntity(
        sessionId = 0,
        position = position,
        kind = SegmentKind.SPORT,
        sport = sport,
        durationMin = minutes,
        distanceKm = km,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.RACE
    )

    private fun transition(position: Int, minutes: Int) =
        SessionSegmentEntity(sessionId = 0, position = position, kind = SegmentKind.TRANSITION, durationMin = minutes)

    private fun segments(bikeMinutes: Int, runKm: Double?) = listOf(
        sport(0, Sport.SWIMMING, 32, 1.5),
        transition(1, 4),
        sport(2, Sport.CYCLING, bikeMinutes, 40.0),
        transition(3, 2),
        sport(4, Sport.RUNNING, 52, runKm)
    )

    private val gel = PlannedItem(
        productId = null,
        snapshot = ProductSnapshot(name = "Gel", type = ProductType.GEL, carbsG = 25.0),
        quantity = 2.0,
        segmentPosition = 2
    )

    private suspend fun create(): Long = sessions.createMultisport(
        triathlon,
        segments(75, 10.0),
        items = listOf(gel),
        intakes = listOf(PlannedIntake(0, TestData.intake(offsetSec = 3_000, carbsG = 25.0).copy(segmentPosition = 2)))
    )

    @Test
    fun `update replaces the snapshot and the segments on the same session, keeping the plan`() = runTest {
        val id = create()
        val snapshot = triathlon.copy(durationMin = 180, targetCarbsTotalG = 99.0)
        val result = sessions.updateMultisportCalculation(id, snapshot, segments(90, 10.5), resetSchedule = false)

        assertEquals(SessionUpdateResult.UPDATED, result)
        val details = sessions.getDetails(id)!!
        assertEquals(180, details.session.durationMin)
        assertEquals(99.0, details.session.targetCarbsTotalG, 0.0)
        assertEquals(SessionFormat.MULTISPORT, details.session.format)
        assertEquals(1, details.items.size)
        assertEquals(1, details.intakes.size)
        val read = sessions.segments(id)
        assertEquals(listOf(0, 1, 2, 3, 4), read.map { it.position })
        assertEquals(90, read[2].durationMin)
        assertEquals(10.5, read[4].distanceKm!!, 0.0)
        assertTrue(read.all { it.sessionId == id })
    }

    @Test
    fun `resetSchedule deletes pending intakes only`() = runTest {
        val id = create()
        sessions.updateMultisportCalculation(id, triathlon, segments(90, null), resetSchedule = true)
        val details = sessions.getDetails(id)!!
        assertTrue(details.intakes.none { it.status == IntakeStatus.PENDING })
        assertEquals(1, details.items.size)
    }

    @Test
    fun `a started or missing triathlon is not modified`() = runTest {
        val id = create()
        sessions.update(sessions.get(id)!!.copy(status = SessionStatus.RUNNING))
        assertEquals(
            SessionUpdateResult.NOT_EDITABLE,
            sessions.updateMultisportCalculation(id, triathlon.copy(durationMin = 10), segments(5, null))
        )
        assertEquals(165, sessions.get(id)!!.durationMin)
        assertEquals(75, sessions.segments(id)[2].durationMin)
        assertEquals(
            SessionUpdateResult.NOT_FOUND,
            sessions.updateMultisportCalculation(999L, triathlon, segments(75, null))
        )
    }

    @Test
    fun `never switch form, and inconsistent segments are refused before any write`() = runTest {
        val single = sessions.create(TestData.session())
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                sessions.updateMultisportCalculation(single, triathlon, segments(75, null))
            }
        }
        assertEquals(SessionFormat.SINGLE, sessions.get(single)!!.format)
        assertTrue(sessions.segments(single).isEmpty())

        val id = create()
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                sessions.updateMultisportCalculation(
                    id,
                    triathlon.copy(format = SessionFormat.SINGLE),
                    segments(75, null)
                )
            }
        }
        val broken = segments(90, null).toMutableList().apply { this[1] = this[1].copy(sport = Sport.RUNNING) }
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { sessions.updateMultisportCalculation(id, triathlon, broken) }
        }
        assertEquals(75, sessions.segments(id)[2].durationMin)
        // Une séance simple ne devient pas un triathlon par « Mettre à jour » (séance simple).
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { sessions.updateCalculation(id, TestData.session(), resetSchedule = false) }
        }
    }
}

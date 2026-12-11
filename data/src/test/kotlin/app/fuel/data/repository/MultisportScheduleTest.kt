package app.fuel.data.repository

import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 085-d3 (revue de l'architecte du 085-d § 6) : horaires d'un triathlon, dans une seule transaction : prises et
 * produits avec leur segment, intervalle et rythme par segment, ceux de la séance laissés à `null` ; refusé pour une
 * séance démarrée (BUG-052) ou simple. « Mettre à jour » le triathlon garde les réglages de chaque segment.
 */
@RunWith(RobolectricTestRunner::class)
class MultisportScheduleTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { 1_700_000_000_000L })
    }

    @After
    fun tearDown() = db.close()

    private val triathlon = TestData.session(sport = Sport.CYCLING).copy(format = SessionFormat.MULTISPORT)

    private fun sport(position: Int, sport: Sport, minutes: Int) = SessionSegmentEntity(
        sessionId = 0,
        position = position,
        kind = SegmentKind.SPORT,
        sport = sport,
        durationMin = minutes,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.RACE
    )

    private fun transition(position: Int, minutes: Int) =
        SessionSegmentEntity(sessionId = 0, position = position, kind = SegmentKind.TRANSITION, durationMin = minutes)

    private val segments = listOf(
        sport(0, Sport.SWIMMING, 32),
        transition(1, 4),
        sport(2, Sport.CYCLING, 75),
        transition(3, 2),
        sport(4, Sport.RUNNING, 52)
    )

    private fun gel(position: Int) = PlannedItem(
        productId = null,
        snapshot = ProductSnapshot(name = "Gel", type = ProductType.GEL, carbsG = 25.0),
        quantity = 2.0,
        segmentPosition = position
    )

    private val intakes = listOf(
        PlannedIntake(0, TestData.intake(offsetSec = 3_060, carbsG = 25.0).copy(segmentPosition = 2)),
        PlannedIntake(1, TestData.intake(offsetSec = 8_580, carbsG = 25.0).copy(segmentPosition = 4))
    )

    private val settings = mapOf(2 to SegmentSchedule(20, 15), 4 to SegmentSchedule(25, 10))

    @Test
    fun `the schedule writes intakes, items and the settings of each segment`() = runTest {
        val id = sessions.createMultisport(triathlon, segments)
        val written = sessions.replaceMultisportSchedule(id, listOf(gel(2), gel(4)), intakes, settings)

        assertTrue(written)
        val details = sessions.getDetails(id)!!
        assertEquals(listOf(2, 4), details.orderedIntakes().map { it.segmentPosition })
        assertEquals(listOf(3_060, 8_580), details.orderedIntakes().map { it.plannedOffsetSec })
        // Chaque prise est rattachée au produit de son segment.
        val itemOf = details.items.associateBy { it.id }
        assertEquals(listOf(2, 4), details.orderedIntakes().map { itemOf.getValue(it.sessionItemId!!).segmentPosition })
        val read = sessions.segments(id)
        assertEquals(listOf(null, null, 20, null, 25), read.map { it.intakeIntervalMin })
        assertEquals(listOf(null, null, 15, null, 10), read.map { it.hydrationRhythmMin })
        assertNull(details.session.intakeIntervalMin)
        assertNull(details.session.hydrationRhythmMin)
    }

    @Test
    fun `a started triathlon keeps its intakes and settings (BUG-052)`() = runTest {
        val id = sessions.createMultisport(triathlon, segments)
        sessions.replaceMultisportSchedule(id, listOf(gel(2)), intakes.take(1), settings)
        sessions.update(sessions.get(id)!!.copy(status = SessionStatus.RUNNING))

        val written = sessions.replaceMultisportSchedule(
            id,
            emptyList(),
            emptyList(),
            mapOf(2 to SegmentSchedule(30, 20))
        )

        assertFalse(written)
        assertEquals(1, sessions.getDetails(id)!!.intakes.count { it.status == IntakeStatus.PENDING })
        assertEquals(20, sessions.segments(id)[2].intakeIntervalMin)
    }

    @Test
    fun `a simple session is refused`() = runTest {
        val id = sessions.create(TestData.session())
        assertFalse(sessions.replaceMultisportSchedule(id, emptyList(), emptyList(), settings))
        assertFalse(sessions.replaceMultisportSchedule(9_999, emptyList(), emptyList(), settings))
    }

    @Test
    fun `updating the triathlon keeps the interval and rhythm of each segment`() = runTest {
        val id = sessions.createMultisport(triathlon, segments)
        sessions.replaceMultisportSchedule(id, listOf(gel(2)), intakes.take(1), settings)

        sessions.updateMultisportCalculation(id, triathlon.copy(durationMin = 200), segments, resetSchedule = true)

        val read = sessions.segments(id)
        assertEquals(listOf(null, null, 20, null, 25), read.map { it.intakeIntervalMin })
        assertEquals(listOf(null, null, 15, null, 10), read.map { it.hydrationRhythmMin })
    }
}

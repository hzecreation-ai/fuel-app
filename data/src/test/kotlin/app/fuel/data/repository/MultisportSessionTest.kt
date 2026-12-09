package app.fuel.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import kotlinx.coroutines.flow.first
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
 * Ticket 085-b (ADR 014 § 1) : séance multisport et ses segments. Enregistrement en une transaction, relecture dans
 * l'ordre de `position`, `segmentPosition` des produits emportés et des prises, suppression en cascade ; une séance
 * simple n'a aucune ligne de segment.
 */
@RunWith(RobolectricTestRunner::class)
class MultisportSessionTest {
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao(), clock = { NOW })
    }

    @After
    fun tearDown() = db.close()

    private fun count(sql: String): Int = db.openHelper.readableDatabase.query(sql).use {
        it.moveToFirst()
        it.getInt(0)
    }

    /** Triathlon M : `session.sport` = vélo (segment principal), durée = total, transitions comprises. */
    private val triathlon = TestData.session(sport = Sport.CYCLING).copy(
        format = SessionFormat.MULTISPORT,
        durationMin = 155
    )

    private val swim = SessionSegmentEntity(
        sessionId = 0,
        position = 0,
        kind = SegmentKind.SPORT,
        sport = Sport.SWIMMING,
        durationMin = 30,
        distanceKm = 1.5,
        intensityMode = IntensityMode.RPE,
        intensityValue1 = 6.0
    )
    private val t1 = SessionSegmentEntity(
        sessionId = 0,
        position = 1,
        kind = SegmentKind.TRANSITION,
        durationMin = 3
    )
    private val bike = SessionSegmentEntity(
        sessionId = 0,
        position = 2,
        kind = SegmentKind.SPORT,
        sport = Sport.CYCLING,
        durationMin = 75,
        distanceKm = 40.0,
        elevationGainM = 300.0,
        intensityMode = IntensityMode.IF,
        intensityValue1 = 0.75,
        intensityValue2 = 1.05
    )
    private val t2 = SessionSegmentEntity(
        sessionId = 0,
        position = 3,
        kind = SegmentKind.TRANSITION,
        durationMin = 2
    )
    private val run = SessionSegmentEntity(
        sessionId = 0,
        position = 4,
        kind = SegmentKind.SPORT,
        sport = Sport.RUNNING,
        durationMin = 45,
        distanceKm = 10.0,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO
    )
    private val segments = listOf(swim, t1, bike, t2, run)

    private val bottle = PlannedItem(
        productId = null,
        snapshot = ProductSnapshot(name = "Boisson 500 mL", type = ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0),
        quantity = 1.0,
        segmentPosition = 2
    )
    private val flask = PlannedItem(
        productId = null,
        snapshot = ProductSnapshot(name = "Flasque gel", type = ProductType.GEL, carbsG = 25.0),
        quantity = 1.0,
        segmentPosition = 4
    )

    private suspend fun createTriathlon(): Long = sessions.createMultisport(
        triathlon,
        // Ordre d'enregistrement mélangé : la relecture suit `position`.
        segments = listOf(run, t1, swim, t2, bike),
        items = listOf(bottle, flask),
        intakes = listOf(
            PlannedIntake(0, TestData.intake(offsetSec = 3_000, carbsG = 20.0).copy(segmentPosition = 2)),
            PlannedIntake(1, TestData.intake(offsetSec = 7_800, carbsG = 25.0).copy(segmentPosition = 4))
        )
    )

    @Test
    fun `a triathlon is saved with its segments, read back in position order`() = runTest {
        val id = createTriathlon()

        val saved = sessions.get(id)!!
        assertEquals(SessionFormat.MULTISPORT, saved.format)
        assertEquals(Sport.CYCLING, saved.sport)
        assertEquals(155, saved.durationMin)

        val read = sessions.segments(id)
        assertEquals(listOf(0, 1, 2, 3, 4), read.map { it.position })
        assertEquals(segments.map { it.copy(sessionId = id) }, read.map { it.copy(id = 0) })
        assertEquals(read, sessions.observeSegments(id).first())
        // Transitions sans sport, kind par son nom en base.
        assertNull(read[1].sport)
        assertNull(read[3].sport)
        assertNull(read[1].intensityMode)
        assertEquals(
            2,
            count(
                "SELECT COUNT(*) FROM session_segment WHERE kind = 'TRANSITION' AND sport IS NULL " +
                    "AND intensityMode IS NULL"
            )
        )
        assertEquals(1, count("SELECT COUNT(*) FROM session_segment WHERE kind = 'SPORT' AND sport = 'SWIMMING'"))
        assertEquals(1, count("SELECT COUNT(*) FROM session WHERE format = 'MULTISPORT'"))
    }

    @Test
    fun `items and intakes keep their segment position`() = runTest {
        val id = createTriathlon()
        val details = sessions.getDetails(id)!!

        assertEquals(
            mapOf("Boisson 500 mL" to 2, "Flasque gel" to 4),
            details.items.associate { ProductSnapshot.fromJson(it.productSnapshotJson).name to it.segmentPosition }
        )
        val intakes = details.orderedIntakes()
        assertEquals(listOf(2, 4), intakes.map { it.segmentPosition })
        // `plannedOffsetSec` reste sur l'axe global de la séance.
        assertEquals(listOf(3_000, 7_800), intakes.map { it.plannedOffsetSec })
        val bottleId = details.items.single { it.segmentPosition == 2 }.id
        assertEquals(bottleId, intakes.first().sessionItemId)
    }

    @Test
    fun `the segment start time can be set and read back`() = runTest {
        val id = createTriathlon()
        val bikeRow = sessions.segments(id).single { it.position == 2 }
        db.openHelper.writableDatabase.execSQL(
            "UPDATE session_segment SET startedAt = 1234 WHERE id = ?",
            arrayOf<Any>(bikeRow.id)
        )
        assertEquals(1_234L, sessions.segments(id).single { it.position == 2 }.startedAt)
    }

    @Test
    fun `deleting the session deletes its segments`() = runTest {
        val id = createTriathlon()
        val other = createTriathlon()
        assertEquals(10, count("SELECT COUNT(*) FROM session_segment"))

        sessions.delete(id)

        assertNull(sessions.get(id))
        assertEquals(emptyList<SessionSegmentEntity>(), sessions.segments(id))
        assertEquals(5, count("SELECT COUNT(*) FROM session_segment"))
        assertEquals(5, sessions.segments(other).size)
        assertEquals(0, count("SELECT COUNT(*) FROM session_item WHERE sessionId = $id"))
        assertEquals(0, count("SELECT COUNT(*) FROM scheduled_intake WHERE sessionId = $id"))
    }

    @Test
    fun `deleting from the history or while planned also deletes the segments`() = runTest {
        val done = createTriathlon()
        sessions.updateStatus(done, SessionStatus.DONE)
        val planned = createTriathlon()

        assertTrue(sessions.deleteIfNotActive(done))
        assertTrue(sessions.deletePlanned(planned))

        assertEquals(0, count("SELECT COUNT(*) FROM session_segment"))
    }

    @Test
    fun `two segments at the same position roll back the whole session`() = runTest {
        val failure = runCatching {
            db.sessionDao().insertMultisportSessionWithPlan(
                triathlon,
                listOf(swim, bike.copy(position = 0)),
                emptyList(),
                emptyList()
            )
        }.exceptionOrNull()

        assertTrue("exception attendue : $failure", failure is SQLiteConstraintException)
        assertEquals(0, count("SELECT COUNT(*) FROM session"))
        assertEquals(0, count("SELECT COUNT(*) FROM session_segment"))
    }

    @Test
    fun `the repository refuses an invalid multisport session without writing anything`() = runTest {
        val invalid = listOf(
            // Séance simple passée comme multisport.
            suspend { sessions.createMultisport(triathlon.copy(format = SessionFormat.SINGLE), segments) },
            suspend { sessions.createMultisport(triathlon, emptyList()) },
            suspend { sessions.createMultisport(triathlon, listOf(swim, swim)) },
            suspend { sessions.createMultisport(triathlon, listOf(run.copy(position = 5))) }
        )
        invalid.forEach { call ->
            val failure = runCatching { call() }.exceptionOrNull()
            assertTrue("refus attendu : $failure", failure is IllegalArgumentException)
        }
        assertEquals(0, count("SELECT COUNT(*) FROM session"))
        assertEquals(0, count("SELECT COUNT(*) FROM session_segment"))
    }

    @Test
    fun `the repository refuses a transition with an intensity and a sport segment without mode`() = runTest {
        val incoherent = listOf(
            // Transitions : ni sport ni intensité.
            t1.copy(intensityMode = IntensityMode.RPE),
            t1.copy(intensityValue1 = 3.0),
            t1.copy(intensityValue2 = 1.0),
            t1.copy(intensityLevel = IntensityLevel.TEMPO),
            t1.copy(sport = Sport.RUNNING),
            // Segments sportifs : sport et mode obligatoires.
            bike.copy(intensityMode = null),
            bike.copy(sport = null)
        )
        incoherent.forEach { bad ->
            val others = segments.filter { it.position != bad.position }
            val failure = runCatching { sessions.createMultisport(triathlon, others + bad) }.exceptionOrNull()
            assertTrue("refus attendu pour $bad : $failure", failure is IllegalArgumentException)
            assertFalse(bad.isConsistent())
        }
        assertEquals(0, count("SELECT COUNT(*) FROM session"))
        assertEquals(0, count("SELECT COUNT(*) FROM session_segment"))
        assertTrue(segments.all { it.isConsistent() })
    }

    @Test
    fun `a simple session has no segment row, and its items and intakes no segment position`() = runTest {
        val id = sessions.create(
            TestData.session(),
            items = listOf(bottle.copy(segmentPosition = null)),
            intakes = listOf(PlannedIntake(0, TestData.intake(offsetSec = 1_200, carbsG = 20.0)))
        )

        val details = sessions.getDetails(id)!!
        assertEquals(SessionFormat.SINGLE, details.session.format)
        assertNull(details.items.single().segmentPosition)
        assertNull(details.intakes.single().segmentPosition)
        assertEquals(emptyList<SessionSegmentEntity>(), sessions.segments(id))
        assertEquals(0, count("SELECT COUNT(*) FROM session_segment"))
        assertEquals(1, count("SELECT COUNT(*) FROM session WHERE format = 'SINGLE'"))
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}

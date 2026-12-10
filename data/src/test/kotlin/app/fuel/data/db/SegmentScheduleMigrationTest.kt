package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 085-d3 (revue de l'architecte du 085-d § 6) : migration automatique v10 → v11, sur le schéma exporté `10.json`
 * (non modifié). Les segments d'un triathlon enregistré en v10 sont relus à l'identique, avec `intakeIntervalMin` et
 * `hydrationRhythmMin` à `null` (défaut du sport ou du profil) ; les colonnes s'écrivent ensuite par segment.
 */
@RunWith(RobolectricTestRunner::class)
class SegmentScheduleMigrationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = context.getDatabasePath(TEST_DB)

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = file,
        driver = AndroidSQLiteDriver(),
        databaseClass = FuelDatabase::class
    )

    private fun openV11() = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()

    private fun FuelDatabase.count(sql: String): Int = openHelper.readableDatabase.query(sql).use {
        it.moveToFirst()
        it.getInt(0)
    }

    /** Base v10 (schéma exporté) : un triathlon prévu avec ses cinq segments et une séance simple. */
    private fun createV10() {
        helper.createDatabase(10).use { c ->
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                    "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson, format) " +
                    "VALUES (1, 'CYCLING', 1700000000000, 165, 'LEVEL', 'NONE', 'PLANNED', 0, 'MANUAL', '{}', 10, " +
                    "'{}', 40.0, 110.0, 400.0, 300.0, '{}', 'MULTISPORT')"
            )
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                    "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson, intakeIntervalMin, " +
                    "hydrationRhythmMin) " +
                    "VALUES (2, 'RUNNING', 1700100000000, 90, 'RPE', 'NONE', 'PLANNED', 0, 'MANUAL', '{}', 10, '{}', " +
                    "40.0, 60.0, 500.0, 400.0, '{}', 25, 15)"
            )
            val rows = listOf(
                "(10, 1, 0, 'SPORT', 'SWIMMING', 32, 1.5, 'LEVEL', 'RACE')",
                "(11, 1, 1, 'TRANSITION', NULL, 4, NULL, NULL, NULL)",
                "(12, 1, 2, 'SPORT', 'CYCLING', 75, 40.0, 'LEVEL', 'RACE')",
                "(13, 1, 3, 'TRANSITION', NULL, 2, NULL, NULL, NULL)",
                "(14, 1, 4, 'SPORT', 'RUNNING', 52, 10.0, 'LEVEL', 'RACE')"
            )
            rows.forEach { values ->
                c.execSQL(
                    "INSERT INTO session_segment (id, sessionId, position, kind, sport, durationMin, distanceKm, " +
                        "intensityMode, intensityLevel) VALUES $values"
                )
            }
        }
    }

    @Test
    fun `v10 segments migrate to v11 unchanged, without interval nor rhythm`() = runTest {
        createV10()
        // Migration automatique 10 → 11, validée contre le schéma exporté 11.json.
        helper.runMigrationsAndValidate(11).close()

        val db = openV11()
        try {
            val dao = db.sessionDao()
            val segments = dao.getSegments(1)
            assertEquals(listOf(0, 1, 2, 3, 4), segments.map { it.position })
            assertEquals(
                listOf(SegmentKind.SPORT, SegmentKind.TRANSITION, SegmentKind.SPORT, SegmentKind.TRANSITION),
                segments.take(4).map { it.kind }
            )
            assertEquals(Sport.CYCLING, segments[2].sport)
            assertEquals(75, segments[2].durationMin)
            assertEquals(40.0, segments[2].distanceKm!!, 0.0)
            assertEquals(IntensityMode.LEVEL, segments[2].intensityMode)
            assertEquals(IntensityLevel.RACE, segments[2].intensityLevel)
            segments.forEach {
                assertNull(it.intakeIntervalMin)
                assertNull(it.hydrationRhythmMin)
            }
            assertEquals(SessionFormat.MULTISPORT, dao.getSession(1)!!.format)
            // La séance simple garde son intervalle et son rythme.
            assertEquals(25, dao.getSession(2)!!.intakeIntervalMin)
            assertEquals(15, dao.getSession(2)!!.hydrationRhythmMin)
            assertEquals(
                0,
                db.count(
                    "SELECT COUNT(*) FROM session_segment WHERE intakeIntervalMin IS NOT NULL " +
                        "OR hydrationRhythmMin IS NOT NULL"
                )
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun `after the migration a triathlon schedule writes its intervals per segment`() = runTest {
        createV10()
        helper.runMigrationsAndValidate(11).close()

        val db = openV11()
        try {
            val dao = db.sessionDao()
            val written = dao.replaceMultisportSchedule(
                1,
                emptyList(),
                emptyList(),
                mapOf(2 to SegmentSchedule(20, 15), 4 to SegmentSchedule(25, null))
            )
            assertEquals(true, written)
            val segments = dao.getSegments(1)
            assertEquals(20, segments[2].intakeIntervalMin)
            assertEquals(15, segments[2].hydrationRhythmMin)
            assertEquals(25, segments[4].intakeIntervalMin)
            assertNull(segments[4].hydrationRhythmMin)
            assertNull(segments[0].intakeIntervalMin)
            assertNull(dao.getSession(1)!!.intakeIntervalMin)
            assertNull(dao.getSession(1)!!.hydrationRhythmMin)
        } finally {
            db.close()
        }
    }

    @Test
    fun `a v1 database migrates through every version up to v11`() = runTest {
        helper.createDatabase(1).close()
        helper.runMigrationsAndValidate(11).close()
        val db = openV11()
        try {
            assertEquals(0, db.count("SELECT COUNT(*) FROM session_segment"))
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "segment-schedule-migration.db"
    }
}

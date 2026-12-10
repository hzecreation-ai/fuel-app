package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 084-d (CA1) : migration automatique v8 → v9. Les séances existantes sont relues à l'identique, les colonnes
 * d'eau (`waterVenue`, `waterTempC`, `wetsuit`, `feedSupport`) sont vides ; elles s'écrivent et se relisent ensuite, et
 * un lieu de nage inconnu (version plus récente) se relit `null` sans exception.
 */
@RunWith(RobolectricTestRunner::class)
class WaterMigrationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = context.getDatabasePath(TEST_DB)

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = file,
        driver = AndroidSQLiteDriver(),
        databaseClass = FuelDatabase::class
    )

    /** Séance v8 complète (toutes les colonnes renseignées), telle que relue après la migration. */
    private val doneRide = SessionEntity(
        id = 1,
        sport = Sport.CYCLING,
        plannedStartAt = 1_700_000_000_000L,
        durationMin = 120,
        distanceKm = 60.5,
        elevationGainM = 850.0,
        intensityMode = IntensityMode.IF,
        intensityValue1 = 0.72,
        intensityValue2 = 1.05,
        intensityLevel = null,
        tempC = 24.5,
        humidityPct = 60.0,
        weatherSource = WeatherSource.AUTO,
        status = SessionStatus.DONE,
        startedAt = 1_700_000_100_000L,
        pausedAt = null,
        endedAt = 1_700_007_300_000L,
        pausedTotalMs = 60_000L,
        origin = SessionOrigin.INTERVALS,
        originExternalId = "evt-42",
        originName = "Sortie longue",
        inputsJson = """{"sport":"CYCLING"}""",
        engineVersion = 7,
        paramsJson = """{"p":1}""",
        targetCarbsGph = 75.0,
        targetCarbsTotalG = 150.0,
        targetWaterMlph = 550.0,
        targetSodiumMgph = 450.0,
        calcDetailsJson = """{"d":1}""",
        intakeIntervalMin = 20,
        hydrationRhythmMin = 15,
        sipRemindersEnabled = true
    )

    private val plannedTrail = SessionEntity(
        id = 2,
        sport = Sport.TRAIL,
        plannedStartAt = 1_700_100_000_000L,
        durationMin = 180,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = SessionStatus.PLANNED,
        inputsJson = "{}",
        engineVersion = 8,
        paramsJson = "{}",
        targetCarbsGph = 60.0,
        targetCarbsTotalG = 180.0,
        targetWaterMlph = 500.0,
        targetSodiumMgph = 400.0,
        calcDetailsJson = "{}"
    )

    private fun openV9() = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()

    @Test
    fun `v8 sessions migrate to v9 unchanged, with empty water columns`() = runTest {
        helper.createDatabase(8).use { c ->
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, distanceKm, elevationGainM, " +
                    "intensityMode, intensityValue1, intensityValue2, intensityLevel, tempC, humidityPct, " +
                    "weatherSource, status, startedAt, pausedAt, endedAt, pausedTotalMs, origin, originExternalId, " +
                    "originName, inputsJson, engineVersion, paramsJson, targetCarbsGph, targetCarbsTotalG, " +
                    "targetWaterMlph, targetSodiumMgph, calcDetailsJson, intakeIntervalMin, hydrationRhythmMin, " +
                    "sipRemindersEnabled) VALUES (1, 'CYCLING', 1700000000000, 120, 60.5, 850.0, 'IF', 0.72, 1.05, " +
                    "NULL, 24.5, 60.0, 'AUTO', 'DONE', 1700000100000, NULL, 1700007300000, 60000, 'INTERVALS', " +
                    "'evt-42', 'Sortie longue', '{\"sport\":\"CYCLING\"}', 7, '{\"p\":1}', 75.0, 150.0, 550.0, " +
                    "450.0, '{\"d\":1}', 20, 15, 1)"
            )
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, intensityLevel, " +
                    "weatherSource, status, pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, " +
                    "targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson) VALUES " +
                    "(2, 'TRAIL', 1700100000000, 180, 'LEVEL', 'TEMPO', 'NONE', 'PLANNED', 0, 'MANUAL', '{}', 8, " +
                    "'{}', 60.0, 180.0, 500.0, 400.0, '{}')"
            )
        }
        // Migration automatique 8 → 9, validée contre le schéma exporté 9.json.
        helper.runMigrationsAndValidate(9).close()

        val db = openV9()
        try {
            val dao = db.sessionDao()
            assertEquals(doneRide, dao.getSession(1))
            assertEquals(plannedTrail, dao.getSession(2))
            for (id in listOf(1L, 2L)) {
                val session = dao.getSession(id)!!
                assertNull(session.waterVenue)
                assertNull(session.waterTempC)
                assertNull(session.wetsuit)
                assertNull(session.feedSupport)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `after the migration a swimming session writes and reads its water columns`() = runTest {
        helper.createDatabase(8).close()
        helper.runMigrationsAndValidate(9).close()

        val db = openV9()
        try {
            val dao = db.sessionDao()
            val swim = plannedTrail.copy(
                id = 0,
                sport = Sport.SWIMMING,
                waterVenue = WaterVenue.OPEN_WATER,
                waterTempC = 17.5,
                wetsuit = true,
                feedSupport = true
            )
            val id = dao.insertSession(swim)
            assertEquals(swim.copy(id = id), dao.getSession(id))
            db.openHelper.readableDatabase.query(
                "SELECT waterVenue, waterTempC, wetsuit, feedSupport FROM session WHERE id = ?",
                arrayOf<Any>(id)
            ).use {
                it.moveToFirst()
                assertEquals("OPEN_WATER", it.getString(0))
                assertEquals(17.5, it.getDouble(1), 0.0)
                assertEquals(1, it.getInt(2))
                assertEquals(1, it.getInt(3))
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `an unknown water venue name reads back as null instead of failing`() = runTest {
        helper.createDatabase(9).use { c ->
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                    "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson, waterVenue, waterTempC, " +
                    "wetsuit, feedSupport) VALUES (3, 'SWIMMING', 1000, 60, 'RPE', 'NONE', 'PLANNED', 0, 'MANUAL', " +
                    "'{}', 8, '{}', 0.0, 0.0, 0.0, 0.0, '{}', 'LAKE_FROM_THE_FUTURE', 20.0, 0, 0)"
            )
        }
        val db = openV9()
        try {
            val session = db.sessionDao().getSession(3)!!
            assertNull(session.waterVenue)
            assertEquals(20.0, session.waterTempC!!, 0.0)
            assertEquals(false, session.wetsuit)
        } finally {
            db.close()
        }
    }

    @Test
    fun `a v1 database migrates through every version up to v9`() = runTest {
        helper.createDatabase(1).close()
        helper.runMigrationsAndValidate(9).close()
        val db = openV9()
        try {
            assertEquals(emptyList<SessionEntity>(), db.sessionDao().getAllDetails().map { it.session })
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "water-migration.db"
    }
}

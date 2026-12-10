package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 085-b (ADR 014 § 1) : migration automatique v9 → v10, sur le schéma exporté `9.json`. Séances, produits
 * emportés et prises existants sont relus à l'identique, au format `SINGLE`, sans segment ni `segmentPosition` ; une
 * séance simple enregistrée après la migration n'a aucune ligne de segment.
 */
@RunWith(RobolectricTestRunner::class)
class MultisportMigrationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = context.getDatabasePath(TEST_DB)

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = file,
        driver = AndroidSQLiteDriver(),
        databaseClass = FuelDatabase::class
    )

    /** Séance v9 de vélo terminée, toutes colonnes renseignées (sauf l'eau), telle que relue après la migration. */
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
        engineVersion = 9,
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

    /** Séance v9 de natation prévue, avec ses colonnes d'eau (084-d). */
    private val plannedSwim = SessionEntity(
        id = 2,
        sport = Sport.SWIMMING,
        plannedStartAt = 1_700_100_000_000L,
        durationMin = 150,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = SessionStatus.PLANNED,
        inputsJson = "{}",
        engineVersion = 9,
        paramsJson = "{}",
        targetCarbsGph = 30.0,
        targetCarbsTotalG = 75.0,
        targetWaterMlph = 300.0,
        targetSodiumMgph = 300.0,
        calcDetailsJson = "{}",
        waterVenue = WaterVenue.OPEN_WATER,
        waterTempC = 18.0,
        wetsuit = true,
        feedSupport = true
    )

    private val gelItem = SessionItemEntity(
        id = 10,
        sessionId = 1,
        productId = 5,
        productSnapshotJson = """{"name":"Gel citron"}""",
        quantity = 3.0
    )

    private val takenIntake = ScheduledIntakeEntity(
        id = 20,
        sessionId = 1,
        sessionItemId = 10,
        plannedOffsetSec = 1_200,
        kind = IntakeKind.EAT,
        label = "Gel citron",
        carbsG = 22.0,
        waterMl = 0.0,
        sodiumMg = 50.0,
        status = IntakeStatus.TAKEN,
        firedAtElapsed = 123_456L,
        firedAtWall = 1_700_001_300_000L,
        actedAt = 1_700_001_310_000L,
        portionsJson = """[{"productId":5,"quantity":1.0,"deducted":1.0}]"""
    )

    private val waterIntake = ScheduledIntakeEntity(
        id = 21,
        sessionId = 1,
        sessionItemId = null,
        plannedOffsetSec = 2_400,
        kind = IntakeKind.DRINK,
        label = "Bois 150 mL",
        carbsG = 0.0,
        waterMl = 150.0,
        sodiumMg = 0.0
    )

    private fun openV10() = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()

    private fun FuelDatabase.count(sql: String): Int = openHelper.readableDatabase.query(sql).use {
        it.moveToFirst()
        it.getInt(0)
    }

    /** Base v9 (schéma exporté) avec un produit, deux séances, un produit emporté et deux prises. */
    private fun createV9() {
        helper.createDatabase(9).use { c ->
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, sodiumMg, isFavorite, isBuiltIn, stock) " +
                    "VALUES (5, 'Gel citron', 'GEL', 22.0, 50.0, 0, 0, 9.0)"
            )
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, distanceKm, elevationGainM, " +
                    "intensityMode, intensityValue1, intensityValue2, intensityLevel, tempC, humidityPct, " +
                    "weatherSource, status, startedAt, pausedAt, endedAt, pausedTotalMs, origin, originExternalId, " +
                    "originName, inputsJson, engineVersion, paramsJson, targetCarbsGph, targetCarbsTotalG, " +
                    "targetWaterMlph, targetSodiumMgph, calcDetailsJson, intakeIntervalMin, hydrationRhythmMin, " +
                    "sipRemindersEnabled) VALUES (1, 'CYCLING', 1700000000000, 120, 60.5, 850.0, 'IF', 0.72, 1.05, " +
                    "NULL, 24.5, 60.0, 'AUTO', 'DONE', 1700000100000, NULL, 1700007300000, 60000, 'INTERVALS', " +
                    "'evt-42', 'Sortie longue', '{\"sport\":\"CYCLING\"}', 9, '{\"p\":1}', 75.0, 150.0, 550.0, " +
                    "450.0, '{\"d\":1}', 20, 15, 1)"
            )
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, intensityLevel, " +
                    "weatherSource, status, pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, " +
                    "targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson, " +
                    "waterVenue, waterTempC, wetsuit, feedSupport) VALUES (2, 'SWIMMING', 1700100000000, 150, " +
                    "'LEVEL', 'TEMPO', 'NONE', 'PLANNED', 0, 'MANUAL', '{}', 9, '{}', 30.0, 75.0, 300.0, 300.0, " +
                    "'{}', 'OPEN_WATER', 18.0, 1, 1)"
            )
            c.execSQL(
                "INSERT INTO session_item (id, sessionId, productId, productSnapshotJson, quantity) " +
                    "VALUES (10, 1, 5, '{\"name\":\"Gel citron\"}', 3.0)"
            )
            c.execSQL(
                "INSERT INTO scheduled_intake (id, sessionId, sessionItemId, plannedOffsetSec, kind, label, carbsG, " +
                    "waterMl, sodiumMg, status, firedAtElapsed, firedAtWall, actedAt, portionsJson) VALUES (20, 1, " +
                    "10, 1200, 'EAT', 'Gel citron', 22.0, 0.0, 50.0, 'TAKEN', 123456, 1700001300000, " +
                    "1700001310000, '[{\"productId\":5,\"quantity\":1.0,\"deducted\":1.0}]')"
            )
            c.execSQL(
                "INSERT INTO scheduled_intake (id, sessionId, sessionItemId, plannedOffsetSec, kind, label, carbsG, " +
                    "waterMl, sodiumMg, status) VALUES (21, 1, NULL, 2400, 'DRINK', 'Bois 150 mL', 0.0, 150.0, 0.0, " +
                    "'PENDING')"
            )
        }
    }

    @Test
    fun `v9 sessions, items and intakes migrate to v10 unchanged, single, without segment`() = runTest {
        createV9()
        // Migration automatique 9 → 10, validée contre le schéma exporté 10.json.
        helper.runMigrationsAndValidate(10).close()

        val db = openV10()
        try {
            val dao = db.sessionDao()
            assertEquals(doneRide, dao.getSession(1))
            assertEquals(plannedSwim, dao.getSession(2))
            assertEquals(SessionFormat.SINGLE, dao.getSession(1)!!.format)
            assertEquals(SessionFormat.SINGLE, dao.getSession(2)!!.format)

            val details = dao.getDetails(1)!!
            assertEquals(listOf(gelItem), details.items)
            assertEquals(listOf(takenIntake, waterIntake), details.orderedIntakes())
            assertNull(details.items.single().segmentPosition)
            details.intakes.forEach { assertNull(it.segmentPosition) }

            assertEquals(emptyList<Any>(), dao.getSegments(1))
            assertEquals(emptyList<Any>(), dao.getSegments(2))
            assertEquals(0, db.count("SELECT COUNT(*) FROM session_segment"))
            // Valeur par défaut posée par la migration, en base, par son nom.
            assertEquals(2, db.count("SELECT COUNT(*) FROM session WHERE format = 'SINGLE'"))
            assertEquals(0, db.count("SELECT COUNT(*) FROM session_item WHERE segmentPosition IS NOT NULL"))
            assertEquals(0, db.count("SELECT COUNT(*) FROM scheduled_intake WHERE segmentPosition IS NOT NULL"))
            // Le produit et son stock ne bougent pas.
            assertEquals(9.0, db.productDao().getById(5)!!.stock!!, 0.0)
        } finally {
            db.close()
        }
    }

    @Test
    fun `a simple session saved after the migration has no segment row`() = runTest {
        createV9()
        helper.runMigrationsAndValidate(10).close()

        val db = openV10()
        try {
            val dao = db.sessionDao()
            val id = dao.insertSessionWithPlan(
                doneRide.copy(id = 0, status = SessionStatus.PLANNED),
                listOf(gelItem.copy(id = 0, productId = null)),
                listOf(0 to takenIntake.copy(id = 0, status = IntakeStatus.PENDING, portionsJson = null))
            )
            val saved = dao.getDetails(id)!!
            assertEquals(SessionFormat.SINGLE, saved.session.format)
            assertNull(saved.items.single().segmentPosition)
            assertNull(saved.intakes.single().segmentPosition)
            assertEquals(emptyList<Any>(), dao.getSegments(id))
            assertEquals(0, db.count("SELECT COUNT(*) FROM session_segment"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `deleting a migrated session still cascades to its items and intakes`() = runTest {
        createV9()
        helper.runMigrationsAndValidate(10).close()

        val db = openV10()
        try {
            db.sessionDao().deleteSession(1)
            assertNull(db.sessionDao().getSession(1))
            assertEquals(0, db.count("SELECT COUNT(*) FROM session_item"))
            assertEquals(0, db.count("SELECT COUNT(*) FROM scheduled_intake"))
            assertTrue(db.sessionDao().getSession(2) != null)
        } finally {
            db.close()
        }
    }

    @Test
    fun `a v1 database migrates through every version up to v10`() = runTest {
        helper.createDatabase(1).close()
        helper.runMigrationsAndValidate(10).close()
        val db = openV10()
        try {
            assertEquals(emptyList<SessionEntity>(), db.sessionDao().getAllDetails().map { it.session })
            assertEquals(0, db.count("SELECT COUNT(*) FROM session_segment"))
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "multisport-migration.db"
    }
}

package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Vérifie les schémas exportés `data/schemas/…/N.json` (versionnés) et les migrations : une base créée en v1
 * est migrée en v2 (ticket 012, `product.fructoseRatio`) sans perte, puis ouverte par Room telle quelle.
 */
@RunWith(RobolectricTestRunner::class)
class SchemaTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = context.getDatabasePath(TEST_DB)

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = file,
        driver = AndroidSQLiteDriver(),
        databaseClass = FuelDatabase::class
    )

    @Test
    fun `database created from exported schema v1 is migrated to v2 and opened by Room`() = runTest {
        // Base créée uniquement à partir du JSON exporté v1, avec une ligne écrite en SQL brut.
        helper.createDatabase(1).use { connection ->
            connection.execSQL(
                "INSERT INTO product (name, type, carbsG, isFavorite, isBuiltIn) VALUES ('Gel v1', 'GEL', 20.0, 1, 0)"
            )
        }
        // Migration automatique 1 → 2, validée contre le schéma exporté v2.
        helper.runMigrationsAndValidate(2).close()

        // Room valide l'empreinte du schéma (identityHash) à l'ouverture : échoue si les entités ont changé
        // sans nouvelle version.
        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val product = db.productDao().observeActive().first().single()
            assertEquals("Gel v1", product.name)
            assertEquals(20.0, product.carbsG, 0.0)
            assertEquals(true, product.isFavorite)
            assertNull(product.fructoseRatio)
        } finally {
            db.close()
        }
    }

    @Test
    fun `v2 session is migrated to v3 without loss, with no intake interval yet (BUG-027)`() = runTest {
        helper.createDatabase(2).use { connection ->
            connection.execSQL(
                "INSERT INTO session (sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                    "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson) VALUES ('CYCLING', 1000, " +
                    "120, 'RPE', 'NONE', 'PLANNED', 0, 'MANUAL', '{}', 1, '{}', 60.0, 120.0, 500.0, 300.0, '{}')"
            )
        }
        // Migration automatique 2 → 3 (colonne `session.intakeIntervalMin`), validée contre le schéma exporté v3.
        helper.runMigrationsAndValidate(3).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val details = db.sessionDao().getAllDetails().single()
            assertEquals(120, details.session.durationMin)
            assertEquals(60.0, details.session.targetCarbsGph, 0.0)
            assertNull(details.session.intakeIntervalMin)
            db.sessionDao().updateIntakeInterval(details.session.id, 30)
            assertEquals(30, db.sessionDao().getDetails(details.session.id)!!.session.intakeIntervalMin)
        } finally {
            db.close()
        }
    }

    @Test
    fun `v3 session is migrated to v4 without loss, with no hydration rhythm yet (ticket 028)`() = runTest {
        helper.createDatabase(3).use { connection ->
            connection.execSQL(
                "INSERT INTO session (sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                    "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson, intakeIntervalMin) " +
                    "VALUES ('RUNNING', 1000, 90, 'RPE', 'NONE', 'PLANNED', 0, 'MANUAL', '{}', 2, '{}', 45.0, " +
                    "67.5, 400.0, 300.0, '{}', 25)"
            )
        }
        // Migration automatique 3 → 4 (colonne `session.hydrationRhythmMin`), validée contre le schéma exporté v4.
        helper.runMigrationsAndValidate(4).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val session = db.sessionDao().getAllDetails().single().session
            assertEquals(90, session.durationMin)
            assertEquals(25, session.intakeIntervalMin)
            assertNull(session.hydrationRhythmMin)
            db.sessionDao().replaceSchedule(session.id, emptyList(), emptyList(), 20, 15)
            val saved = db.sessionDao().getDetails(session.id)!!.session
            assertEquals(20, saved.intakeIntervalMin)
            assertEquals(15, saved.hydrationRhythmMin)
        } finally {
            db.close()
        }
    }

    @Test
    fun `v5 session is migrated to v6 without loss, with no frozen sips option yet (ticket 015)`() = runTest {
        helper.createDatabase(5).use { connection ->
            connection.execSQL(
                "INSERT INTO session (sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                    "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson, intakeIntervalMin, " +
                    "hydrationRhythmMin) VALUES ('CYCLING', 1000, 120, 'RPE', 'NONE', 'RUNNING', 0, 'MANUAL', '{}', " +
                    "3, '{}', 60.0, 120.0, 500.0, 300.0, '{}', 20, 15)"
            )
        }
        // Migration automatique 5 → 6 (colonne `session.sipRemindersEnabled`), validée contre le schéma exporté v6.
        helper.runMigrationsAndValidate(6).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val session = db.sessionDao().getAllDetails().single().session
            assertEquals(20, session.intakeIntervalMin)
            assertEquals(15, session.hydrationRhythmMin)
            assertNull(session.sipRemindersEnabled)
            db.sessionDao().updateSession(session.copy(sipRemindersEnabled = true))
            assertEquals(true, db.sessionDao().getSession(session.id)!!.sipRemindersEnabled)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "schema-test.db"
    }
}

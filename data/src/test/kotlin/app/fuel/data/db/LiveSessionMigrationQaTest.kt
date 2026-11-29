package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA ticket 015 (Q-LS17) : migration v5 → v6 (`session.sipRemindersEnabled`) d'une base « réaliste » — séance en
 * cours avec prises dans tous les statuts et horodatages, séance en pause, séance terminée avec ressenti — puis chaîne
 * complète v1 → v6.
 */
@RunWith(RobolectricTestRunner::class)
class LiveSessionMigrationQaTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = context.getDatabasePath(TEST_DB)

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = file,
        driver = AndroidSQLiteDriver(),
        databaseClass = FuelDatabase::class
    )

    private fun sessionRow(id: Int, status: String, startedAt: String, pausedAt: String, paused: Long) =
        "($id, 'CYCLING', 1700000000000, 180, 'RPE', 'NONE', '$status', $startedAt, $pausedAt, $paused, 'MANUAL', " +
            "'{}', 3, '{}', 60.0, 180.0, 500.0, 400.0, '{}', 20, 15)"

    @Test
    fun `running, paused and finished sessions keep every field and intake through v5 to v6`() = runTest {
        helper.createDatabase(5).use { c ->
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "startedAt, pausedAt, pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, " +
                    "targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson, " +
                    "intakeIntervalMin, hydrationRhythmMin) VALUES " +
                    sessionRow(1, "RUNNING", "1700000000000", "NULL", 120000) + ", " +
                    sessionRow(2, "DONE", "1690000000000", "NULL", 0) + ", " +
                    sessionRow(3, "PLANNED", "NULL", "NULL", 0)
            )
            c.execSQL(
                "INSERT INTO scheduled_intake (sessionId, sessionItemId, plannedOffsetSec, kind, label, carbsG, " +
                    "waterMl, sodiumMg, status, firedAtElapsed, firedAtWall, actedAt) VALUES " +
                    "(1, NULL, 1200, 'EAT', 'Gel', 25.0, 0.0, 0.0, 'TAKEN', 123456, 1700001200000, 1700001210000), " +
                    "(1, NULL, 2400, 'EAT', 'Gel', 25.0, 0.0, 0.0, 'FIRED', 234567, 1700002400000, NULL), " +
                    "(1, NULL, 3600, 'EAT', 'Gel', 25.0, 0.0, 0.0, 'PENDING', NULL, NULL, NULL), " +
                    "(2, NULL, 1200, 'EAT', 'Barre', 40.0, 0.0, 0.0, 'MISSED', NULL, NULL, NULL)"
            )
            c.execSQL(
                "INSERT INTO feedback (sessionId, energy, digestiveComfort, symptoms, createdAt) " +
                    "VALUES (2, 3, 4, '', 1690009000000)"
            )
        }
        helper.runMigrationsAndValidate(6).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val dao = db.sessionDao()
            val running = dao.getDetails(1)!!
            assertEquals(SessionStatus.RUNNING, running.session.status)
            assertEquals(1_700_000_000_000L, running.session.startedAt)
            assertEquals(120_000L, running.session.pausedTotalMs)
            assertEquals(20, running.session.intakeIntervalMin)
            assertEquals(15, running.session.hydrationRhythmMin)
            assertNull(running.session.sipRemindersEnabled)
            assertEquals(
                listOf(IntakeStatus.TAKEN, IntakeStatus.FIRED, IntakeStatus.PENDING),
                running.orderedIntakes().map { it.status }
            )
            assertEquals(234_567L, running.orderedIntakes()[1].firedAtElapsed)
            assertEquals(1_700_001_210_000L, running.orderedIntakes()[0].actedAt)
            // Séance active retrouvée après la mise à jour (reprogrammation par MY_PACKAGE_REPLACED).
            assertEquals(1L, dao.getActiveSession()!!.id)
            assertNotNull(dao.getDetails(2)!!.feedback)
            assertNull(dao.getSession(3)!!.sipRemindersEnabled)
            // La nouvelle colonne s'écrit et se relit.
            dao.updateSession(running.session.copy(sipRemindersEnabled = false))
            assertEquals(false, dao.getSession(1)!!.sipRemindersEnabled)
        } finally {
            db.close()
        }
    }

    @Test
    fun `a v1 database migrates through every version up to v6`() = runTest {
        helper.createDatabase(1).use { c ->
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, volumeMl, isFavorite, isBuiltIn, builtInKey) VALUES " +
                    "(10, 'Boisson maison', 'DRINK', 40.0, 750.0, 1, 0, NULL)"
            )
        }
        helper.runMigrationsAndValidate(6).close()
        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            assertEquals(listOf(10L), db.productDao().getAll().map { it.id })
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "live-session-migration-qa.db"
    }
}

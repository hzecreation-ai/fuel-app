package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.Symptom
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 034 (CA6) : migration automatique v6 → v7 des ressentis. L'énergie 1–5 devient la forme (valeur pour
 * valeur), l'ancien confort digestif est gardé tel quel en lecture seule, l'effort et la nouvelle digestion restent
 * vides ; symptômes, note et date sont conservés ; la clé étrangère (suppression en cascade) est toujours là.
 */
@RunWith(RobolectricTestRunner::class)
class FeedbackMigrationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = context.getDatabasePath(TEST_DB)

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = file,
        driver = AndroidSQLiteDriver(),
        databaseClass = FuelDatabase::class
    )

    private fun sessionRow(id: Int) =
        "($id, 'CYCLING', 1700000000000, 120, 'RPE', 'NONE', 'DONE', 1700000000000, 1700007200000, 0, 'MANUAL', " +
            "'{}', 3, '{}', 60.0, 120.0, 500.0, 400.0, '{}')"

    @Test
    fun `v6 feedback migrates to v7 scales without loss`() = runTest {
        helper.createDatabase(6).use { c ->
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "startedAt, endedAt, pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, " +
                    "targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson) VALUES " +
                    sessionRow(1) + ", " + sessionRow(2) + ", " + sessionRow(3)
            )
            c.execSQL(
                "INSERT INTO feedback (sessionId, energy, digestiveComfort, symptoms, comment, createdAt) VALUES " +
                    "(1, 3, 4, 'BLOATING,NAUSEA', 'Gel trop sucré', 1700009000000), " +
                    "(2, 1, 1, '', NULL, 1700009100000), " +
                    "(3, 5, 5, 'CRAMPS', NULL, 1700009200000)"
            )
        }
        helper.runMigrationsAndValidate(7).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val dao = db.sessionDao()
            assertEquals(
                FeedbackEntity(
                    sessionId = 1,
                    effort = null,
                    form = 3,
                    digestion = null,
                    digestiveComfortLegacy = 4,
                    symptoms = setOf(Symptom.BLOATING, Symptom.NAUSEA),
                    comment = "Gel trop sucré",
                    createdAt = 1_700_009_000_000L
                ),
                dao.getDetails(1)!!.feedback
            )
            val low = dao.getDetails(2)!!.feedback!!
            assertEquals(1, low.form)
            assertEquals(1, low.digestiveComfortLegacy)
            assertNull(low.comment)
            val high = dao.getDetails(3)!!.feedback!!
            assertEquals(5, high.form)
            assertEquals(5, high.digestiveComfortLegacy)
            assertNull(high.effort)
            assertNull(high.digestion)

            // Nouveau ressenti écrit et relu dans les nouvelles colonnes, l'ancienne valeur remplacée.
            dao.upsertFeedback(high.copy(effort = 4, digestion = 2, digestiveComfortLegacy = null))
            val saved = dao.getDetails(3)!!.feedback!!
            assertEquals(4, saved.effort)
            assertEquals(2, saved.digestion)
            assertNull(saved.digestiveComfortLegacy)

            // Clé étrangère conservée par la recréation de la table : suppression en cascade.
            dao.deleteSession(1)
            assertNull(dao.getDetails(1))
            assertEquals(2, db.backupDao().readAll().feedbacks.size)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "feedback-migration.db"
    }
}

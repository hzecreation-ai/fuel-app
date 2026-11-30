package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.model.Symptom
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA ticket 034 (CA6) : migration v6 → v7 d'une base v6 « réaliste ». Les 25 combinaisons énergie × confort,
 * tous les symptômes, une note longue avec guillemets et apostrophes, une note vide, des séances sans ressenti,
 * des articles et des prises : aucune perte, `energy` → `form` valeur pour valeur, `digestiveComfort` →
 * `digestiveComfortLegacy`, effort et digestion vides, les autres tables intactes, la cascade toujours active.
 */
@RunWith(RobolectricTestRunner::class)
class FeedbackMigrationQaTest {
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
        "($id, 'CYCLING', ${1_700_000_000_000L + id}, 120, 'RPE', 'NONE', 'DONE', 1700000000000, 1700007200000, 0, " +
            "'MANUAL', '{}', 3, '{}', 60.0, 120.0, 500.0, 400.0, '{}')"

    private val longComment = "J'ai pris un gel \"maison\" ; ".repeat(18).take(500)

    @Test
    fun `realistic v6 database keeps every feedback, maps energy to form and keeps other tables`() = runTest {
        // Séances 1..25 : une par combinaison (énergie, confort) ; 26..28 : sans ressenti.
        val combos = (1..5).flatMap { e -> (1..5).map { c -> e to c } }
        helper.createDatabase(6).use { c ->
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "startedAt, endedAt, pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, " +
                    "targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson) VALUES " +
                    (1..28).joinToString(", ") { sessionRow(it) }
            )
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, isFavorite, isBuiltIn) VALUES " +
                    "(10, 'Gel perso', 'GEL', 22.0, 0, 0)"
            )
            c.execSQL(
                "INSERT INTO session_item (id, sessionId, productId, productSnapshotJson, quantity) VALUES " +
                    "(1, 1, 10, '{\"name\":\"Gel perso\",\"type\":\"GEL\",\"carbsG\":22.0,\"formatVersion\":1}', 2.0)"
            )
            c.execSQL(
                "INSERT INTO scheduled_intake (sessionId, sessionItemId, plannedOffsetSec, kind, label, carbsG, " +
                    "waterMl, sodiumMg, status) VALUES (1, 1, 1200, 'EAT', 'Gel perso', 22.0, 0.0, 50.0, 'TAKEN')"
            )
            val allSymptoms = Symptom.entries.joinToString(",") { it.name }
            combos.forEachIndexed { i, (energy, comfort) ->
                val id = i + 1
                val symptoms = when (id % 3) {
                    0 -> allSymptoms
                    1 -> ""
                    else -> "NAUSEA"
                }
                val comment = when (id) {
                    1 -> "'${longComment.replace("'", "''")}'"
                    2 -> "''"
                    else -> "NULL"
                }
                c.execSQL(
                    "INSERT INTO feedback (sessionId, energy, digestiveComfort, symptoms, comment, createdAt) VALUES " +
                        "($id, $energy, $comfort, '$symptoms', $comment, ${1_700_100_000_000L + id})"
                )
            }
        }
        helper.runMigrationsAndValidate(7).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val before = db.backupDao().readAll()
            assertEquals(28, before.sessions.size)
            assertEquals(1, before.sessionItems.size)
            assertEquals(1, before.intakes.size)
            assertEquals(25, before.feedbacks.size)
            before.feedbacks.sortedBy { it.sessionId }.forEachIndexed { i, f ->
                val (energy, comfort) = combos[i]
                assertEquals("forme ${f.sessionId}", energy, f.form)
                assertEquals("ancien confort ${f.sessionId}", comfort, f.digestiveComfortLegacy)
                assertNull("effort jamais inventé", f.effort)
                assertNull("digestion jamais convertie", f.digestion)
                assertEquals(1_700_100_000_000L + f.sessionId, f.createdAt)
                assertTrue(f.isWithinScales)
                val expectedSymptoms = when (f.sessionId.toInt() % 3) {
                    0 -> Symptom.entries.toSet()
                    1 -> emptySet()
                    else -> setOf(Symptom.NAUSEA)
                }
                assertEquals(expectedSymptoms, f.symptoms)
            }
            assertEquals(longComment, before.feedbacks.first { it.sessionId == 1L }.comment)
            assertEquals("", before.feedbacks.first { it.sessionId == 2L }.comment)
            assertNull(before.feedbacks.first { it.sessionId == 3L }.comment)

            // Cascade : la suppression d'une séance emporte son ressenti, articles et prises.
            db.sessionDao().deleteSession(1)
            val after = db.backupDao().readAll()
            assertEquals(24, after.feedbacks.size)
            assertEquals(0, after.sessionItems.size)
            assertEquals(0, after.intakes.size)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "feedback-migration-qa.db"
    }
}

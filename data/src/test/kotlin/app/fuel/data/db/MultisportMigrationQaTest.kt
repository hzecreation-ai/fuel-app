package app.fuel.data.db

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA ticket 085-b : migration 9 → 10 d'une base v9 « réaliste », telle qu'elle peut se trouver sur le téléphone du
 * porteur au moment de la mise à jour : bibliothèque (générique, produit de l'utilisateur au stock suivi, produit
 * supprimé logiquement), modèle de plan, séance de natation terminée avec ses colonnes d'eau et son ressenti, séance
 * de vélo **en cours, en pause** avec produits emportés et prises dans tous les états, ressenti ancien (échelle
 * héritée) et note libre longue accentuée.
 *
 * Contrôle générique « aucune perte » : chaque ligne de chaque table v9 est relue **colonne par colonne** après la
 * migration (même valeur, même type SQLite) ; les nouvelles colonnes valent leur défaut (`SINGLE`, `NULL`) ; aucune
 * ligne de segment ; la cascade de suppression atteint toujours le ressenti.
 */
@RunWith(RobolectricTestRunner::class)
class MultisportMigrationQaTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = context.getDatabasePath(TEST_DB)

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = file,
        driver = AndroidSQLiteDriver(),
        databaseClass = FuelDatabase::class
    )

    private val longComment = "Crampes à 1 h 30, « dur » dans la côte ; eau à 17 °C, combi OK. ".repeat(40)

    private fun createRealisticV9() {
        helper.createDatabase(9).use { c ->
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, sodiumMg, volumeMl, caffeineMg, isFavorite, " +
                    "isBuiltIn, builtInKey, deletedAt, fructoseRatio, icon, accent, stock, stockAlertThreshold) " +
                    "VALUES " +
                    "(1, 'Gel 25 g', 'GEL', 25.0, NULL, NULL, NULL, 1, 1, '${BuiltInProducts.KEY_GEL_25G}', NULL, " +
                    "NULL, NULL, NULL, NULL, NULL), " +
                    "(7, 'Boisson maison', 'DRINK', 40.0, 350.5, 500.0, NULL, 1, 0, NULL, NULL, 0.8, NULL, NULL, " +
                    "4.5, 2.0), " +
                    "(8, 'Gel caféiné', 'GEL', 22.0, 50.0, NULL, 100.0, 0, 0, NULL, 1700000000000, NULL, NULL, " +
                    "NULL, 0.0, NULL)"
            )
            c.execSQL(
                "INSERT INTO plan_template (id, name, sport, durationMin, createdAt) " +
                    "VALUES (3, 'Sortie 3 h', 'CYCLING', 180, 1690000000000)"
            )
            c.execSQL(
                "INSERT INTO plan_template_item (templateId, productId, quantity) VALUES (3, 7, 2.0), (3, 1, 4.0)"
            )
            // Natation en eau libre terminée, avec ressenti.
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, distanceKm, intensityMode, " +
                    "intensityLevel, weatherSource, status, startedAt, endedAt, pausedTotalMs, origin, inputsJson, " +
                    "engineVersion, paramsJson, targetCarbsGph, targetCarbsTotalG, targetWaterMlph, " +
                    "targetSodiumMgph, calcDetailsJson, waterVenue, waterTempC, wetsuit, feedSupport) VALUES " +
                    "(11, 'SWIMMING', 1700200000000, 150, 4.2, 'LEVEL', 'TEMPO', 'NONE', 'DONE', 1700200060000, " +
                    "1700209060000, 0, 'MANUAL', '{\"sport\":\"SWIMMING\"}', 9, '{}', 30.0, 75.0, 300.0, 300.0, " +
                    "'{}', 'OPEN_WATER', 17.5, 1, 0)"
            )
            // Vélo en cours, en pause (mise à jour de l'appli pendant une séance).
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, distanceKm, elevationGainM, " +
                    "intensityMode, intensityValue1, intensityValue2, tempC, humidityPct, weatherSource, status, " +
                    "startedAt, pausedAt, pausedTotalMs, origin, originExternalId, originName, inputsJson, " +
                    "engineVersion, paramsJson, targetCarbsGph, targetCarbsTotalG, targetWaterMlph, " +
                    "targetSodiumMgph, calcDetailsJson, intakeIntervalMin, hydrationRhythmMin, " +
                    "sipRemindersEnabled) VALUES (12, 'CYCLING', 1700300000000, 240, 110.0, 1800.0, 'POWER_VI', " +
                    "210.0, 1.08, 31.0, 70.0, 'MANUAL', 'PAUSED', 1700300010000, 1700305000000, 120000, " +
                    "'INTERVALS', 'evt-9', 'Cyclo', '{}', 9, '{}', 90.0, 360.0, 800.0, 700.0, '{}', 20, 10, 1)"
            )
            // Ancien ressenti (échelle héritée) sur une séance de course terminée.
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, intensityValue1, " +
                    "weatherSource, status, pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, " +
                    "targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson) " +
                    "VALUES (13, 'RUNNING', 1600000000000, 90, 'RPE', 6.0, 'NONE', 'DONE', 0, 'MANUAL', '{}', 2, " +
                    "'{}', 45.0, 67.5, 500.0, 400.0, '{}')"
            )
            c.execSQL(
                "INSERT INTO session_item (id, sessionId, productId, productSnapshotJson, quantity) VALUES " +
                    "(30, 12, 7, '{\"name\":\"Boisson maison\"}', 2.0), " +
                    "(31, 12, 8, '{\"name\":\"Gel caféiné\"}', 3.0), " +
                    "(32, 12, NULL, '{\"name\":\"Gel maison\"}', 1.5)"
            )
            c.execSQL(
                "INSERT INTO scheduled_intake (id, sessionId, sessionItemId, plannedOffsetSec, kind, label, carbsG, " +
                    "waterMl, sodiumMg, status, firedAtElapsed, firedAtWall, actedAt, portionsJson) VALUES " +
                    "(40, 12, 31, 1200, 'EAT', 'Gel caféiné', 22.0, 0.0, 50.0, 'TAKEN', 1000, 1700301210000, " +
                    "1700301215000, '[{\"productId\":8,\"quantity\":1.0,\"deducted\":1.0}]'), " +
                    "(41, 12, 30, 2400, 'DRINK', 'Bidon', 40.0, 500.0, 350.5, 'SKIPPED', 2000, 1700302410000, " +
                    "1700302420000, NULL), " +
                    "(42, 12, NULL, 3000, 'BOTH', 'Gel + eau', 25.0, 150.0, 0.0, 'MISSED', 3000, 1700303010000, " +
                    "NULL, NULL), " +
                    "(43, 12, 31, 3600, 'EAT', 'Gel caféiné', 22.0, 0.0, 50.0, 'FIRED', 4000, 1700304990000, NULL, " +
                    "NULL), " +
                    "(44, 12, 32, 6000, 'EAT', 'Gel maison', 30.0, 0.0, 0.0, 'PENDING', NULL, NULL, NULL, NULL)"
            )
            c.execSQL(
                "INSERT INTO feedback (sessionId, effort, form, digestion, digestiveComfortLegacy, symptoms, " +
                    "comment, createdAt) VALUES " +
                    "(11, 4, 3, 2, NULL, 'BLOATING,CRAMPS', '${longComment.replace("'", "''")}', 1700209100000), " +
                    "(13, NULL, 2, NULL, 3, '', NULL, 1600009000000)"
            )
        }
    }

    private fun Cursor.rows(): List<Map<String, Any?>> = use {
        buildList {
            while (it.moveToNext()) {
                add(
                    (0 until it.columnCount).associate { i ->
                        it.getColumnName(i) to when (it.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> null
                            Cursor.FIELD_TYPE_INTEGER -> it.getLong(i)
                            Cursor.FIELD_TYPE_FLOAT -> it.getDouble(i)
                            else -> it.getString(i)
                        }
                    }
                )
            }
        }
    }

    private fun dump(query: (String) -> Cursor): Map<String, List<Map<String, Any?>>> = TABLES.associateWith { t ->
        query("SELECT * FROM $t ORDER BY rowid").rows()
    }

    private fun FuelDatabase.count(sql: String): Int = openHelper.readableDatabase.query(sql).use {
        it.moveToFirst()
        it.getInt(0)
    }

    @Test
    fun `a realistic v9 database loses nothing in the 9 to 10 migration`() = runTest {
        createRealisticV9()
        val before = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            dump { sql -> raw.rawQuery(sql, null) }
        }
        assertEquals(listOf(3, 1, 2, 3, 3, 5, 2), TABLES.map { before.getValue(it).size })

        helper.runMigrationsAndValidate(10).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val after = dump { sql -> db.openHelper.readableDatabase.query(sql) }
            TABLES.forEach { table ->
                val old = before.getValue(table)
                val new = after.getValue(table)
                assertEquals("lignes de $table", old.size, new.size)
                old.zip(new).forEach { (o, n) ->
                    // Chaque colonne v9 relue à l'identique (valeur et type SQLite).
                    assertEquals("ligne de $table", o, n.filterKeys { it in o.keys })
                    val added = n.keys - o.keys
                    val expectedAdded = when (table) {
                        "session" -> setOf("format")
                        "session_item", "scheduled_intake" -> setOf("segmentPosition")
                        else -> emptySet()
                    }
                    assertEquals("colonnes ajoutées à $table", expectedAdded, added)
                    if (table == "session") assertEquals("SINGLE", n["format"])
                    if ("segmentPosition" in added) assertNull(n["segmentPosition"])
                }
            }
            assertEquals(0, db.count("SELECT COUNT(*) FROM session_segment"))

            val dao = db.sessionDao()
            // Séance en cours toujours retrouvée comme active, au format simple.
            val active = dao.getActiveSession()!!
            assertEquals(12L, active.id)
            assertEquals(SessionStatus.PAUSED, active.status)
            assertEquals(SessionFormat.SINGLE, active.format)
            // Ressentis relus par l'entité.
            assertEquals(
                FeedbackEntity(
                    sessionId = 11,
                    effort = 4,
                    form = 3,
                    digestion = 2,
                    symptoms = setOf(Symptom.BLOATING, Symptom.CRAMPS),
                    comment = longComment,
                    createdAt = 1_700_209_100_000L
                ),
                dao.getDetails(11)!!.feedback
            )
            assertEquals(3, dao.getDetails(13)!!.feedback!!.digestiveComfortLegacy)

            // La cascade v9 (ressenti) tient toujours après la migration.
            dao.deleteSession(11)
            assertNull(dao.getDetails(11))
            assertEquals(1, db.count("SELECT COUNT(*) FROM feedback"))
            assertEquals(0, db.count("SELECT COUNT(*) FROM session_item WHERE sessionId = 11"))
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "multisport-migration-qa.db"
        val TABLES = listOf(
            "product",
            "plan_template",
            "plan_template_item",
            "session",
            "session_item",
            "scheduled_intake",
            "feedback"
        )
    }
}

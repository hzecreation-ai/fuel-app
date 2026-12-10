package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 049 (CA5) : migration automatique v7 → v8. Produits et prises gardent toutes leurs valeurs ; le stock et le
 * seuil sont vides (non suivis), les prises existantes n'ont pas de parts (jamais décomptées) ; les nouvelles
 * colonnes s'écrivent et se relisent.
 */
@RunWith(RobolectricTestRunner::class)
class StockMigrationTest {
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
    fun `v7 products and intakes migrate to v8 without loss, with no stock tracked`() = runTest {
        helper.createDatabase(7).use { c ->
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, sodiumMg, isFavorite, isBuiltIn, icon, accent) " +
                    "VALUES (10, 'Gel citron', 'GEL', 25.0, 50.0, 1, 0, 'FLASK', 'TEAL')"
            )
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "startedAt, endedAt, pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, " +
                    "targetCarbsGph, targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson) VALUES " +
                    "(1, 'CYCLING', 1700000000000, 120, 'RPE', 'NONE', 'DONE', 1700000000000, 1700007200000, 0, " +
                    "'MANUAL', '{}', 3, '{}', 60.0, 120.0, 500.0, 400.0, '{}')"
            )
            c.execSQL(
                "INSERT INTO scheduled_intake (id, sessionId, plannedOffsetSec, kind, label, carbsG, waterMl, " +
                    "sodiumMg, status, actedAt) VALUES " +
                    "(5, 1, 1200, 'EAT', 'Gel citron', 25.0, 0.0, 50.0, 'TAKEN', 1700001200000), " +
                    "(6, 1, 2400, 'EAT', 'Gel citron', 25.0, 0.0, 50.0, 'MISSED', NULL)"
            )
        }
        helper.runMigrationsAndValidate(8).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val gel = db.productDao().getById(10)!!
            assertEquals("Gel citron", gel.name)
            assertEquals(50.0, gel.sodiumMg!!, 0.0)
            assertEquals(ProductIcon.FLASK, gel.icon)
            assertEquals(ProductAccent.TEAL, gel.accent)
            assertNull(gel.stock)
            assertNull(gel.stockAlertThreshold)

            val dao = db.sessionDao()
            val intakes = dao.getIntakes(1)
            assertEquals(listOf(IntakeStatus.TAKEN, IntakeStatus.MISSED), intakes.map { it.status })
            assertEquals(listOf<String?>(null, null), intakes.map { it.portionsJson })
            // Une prise d'avant la v8 se corrige sans toucher à un stock suivi depuis.
            assertEquals(1, db.productDao().setStock(10, 12.0))
            dao.correctIntake(1, 6, IntakeStatus.TAKEN, 1700002400000)
            dao.correctIntake(1, 5, IntakeStatus.SKIPPED, 1700002400000)
            assertEquals(12.0, db.productDao().getById(10)!!.stock!!, 0.0)
        } finally {
            db.close()
        }
    }

    @Test
    fun `a v1 database migrates through every version up to v8`() = runTest {
        helper.createDatabase(1).use { c ->
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, isFavorite, isBuiltIn) VALUES " +
                    "(3, 'Barre', 'BAR', 40.0, 0, 0)"
            )
        }
        helper.runMigrationsAndValidate(8).close()
        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            assertNull(db.productDao().getById(3)!!.stock)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "stock-migration.db"
    }
}

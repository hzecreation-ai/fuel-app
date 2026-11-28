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

    private companion object {
        const val TEST_DB = "schema-test.db"
    }
}

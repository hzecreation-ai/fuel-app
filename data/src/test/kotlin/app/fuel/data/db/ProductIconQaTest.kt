package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.repository.ProductRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA ticket 032 : migration d'une base v4 « réaliste » (génériques, produits de l'utilisateur dont un supprimé
 * logiquement, séance avec prises et ressenti, modèle de plan) vers v5, puis chaîne complète v1 → v5 ; noms d'icône
 * et d'accent inconnus écrits directement en base (version plus récente, import) relus sans planter.
 */
@RunWith(RobolectricTestRunner::class)
class ProductIconQaTest {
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
    fun `realistic v4 database keeps sessions, intakes, templates and deleted products after migration to v5`() =
        runTest {
            val snapshot = """{"name":"Gel perso","type":"GEL","carbsG":22.0,"sodiumMg":50.0,"formatVersion":1}"""
            helper.createDatabase(4).use { c ->
                c.execSQL(
                    "INSERT INTO product (id, name, type, carbsG, sodiumMg, volumeMl, isFavorite, isBuiltIn, " +
                        "builtInKey, deletedAt, fructoseRatio) VALUES " +
                        "(1, 'Gel 25 g', 'GEL', 25.0, NULL, NULL, 0, 1, '${BuiltInProducts.KEY_GEL_25G}', NULL, " +
                        "NULL), " +
                        "(2, 'Pastille de sel 200 mg', 'SALT_TABLET', 0.0, 200.0, NULL, 0, 1, " +
                        "'${BuiltInProducts.KEY_SALT_TABLET_200MG}', NULL, NULL), " +
                        "(10, 'Gel perso', 'GEL', 22.0, 50.0, NULL, 0, 0, NULL, 1700000000000, 0.8), " +
                        "(11, 'Banane', 'FOOD', 27.0, NULL, NULL, 1, 0, NULL, NULL, NULL), " +
                        "(12, 'Truc', 'OTHER', 15.0, NULL, NULL, 0, 0, NULL, NULL, NULL)"
                )
                c.execSQL(
                    "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, " +
                        "status, pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                        "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson, intakeIntervalMin, " +
                        "hydrationRhythmMin) " +
                        "VALUES (1, 'TRAIL', 1700000000000, 180, 'RPE', 'NONE', 'DONE', 0, 'MANUAL', '{}', 2, '{}', " +
                        "60.0, 180.0, 500.0, 400.0, '{}', 25, 15)"
                )
                c.execSQL(
                    "INSERT INTO session_item (id, sessionId, productId, productSnapshotJson, quantity) VALUES " +
                        "(1, 1, 10, '$snapshot', 3.0)"
                )
                c.execSQL(
                    "INSERT INTO scheduled_intake (sessionId, sessionItemId, plannedOffsetSec, kind, label, carbsG, " +
                        "waterMl, sodiumMg, status) VALUES (1, 1, 1500, 'EAT', 'Gel perso', 22.0, 0.0, 50.0, 'TAKEN')"
                )
                c.execSQL(
                    "INSERT INTO feedback (sessionId, energy, digestiveComfort, symptoms, createdAt) " +
                        "VALUES (1, 4, 5, '', 1700000100000)"
                )
                c.execSQL(
                    "INSERT INTO plan_template (id, name, sport, durationMin, createdAt) " +
                        "VALUES (1, 'Trail 3 h', 'TRAIL', 180, 1)"
                )
                c.execSQL(
                    "INSERT INTO plan_template_item (templateId, productId, quantity) VALUES (1, 10, 2.0), (1, 2, 3.0)"
                )
            }
            helper.runMigrationsAndValidate(5).close()

            val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
            try {
                val all = db.productDao().getAll()
                assertEquals(listOf(1L, 2L, 10L, 11L, 12L), all.map { it.id })
                assertTrue(all.all { it.icon == null && it.accent == null })
                assertEquals(
                    listOf(ProductIcon.GEL, ProductIcon.TABLET, ProductIcon.GEL, ProductIcon.BANANA, ProductIcon.BAG),
                    all.map { it.displayIcon }
                )
                // Génériques non dupliqués, produit supprimé conservé hors des listes.
                assertEquals(2, all.count { it.isBuiltIn })
                assertEquals(1_700_000_000_000L, all.single { it.id == 10L }.deletedAt)
                assertEquals(
                    setOf(1L, 2L, 11L, 12L),
                    db.productDao().observeActive().first().map { it.id }.toSet()
                )

                val details = db.sessionDao().getDetails(1)
                assertNotNull(details)
                details!!
                assertEquals(25, details.session.intakeIntervalMin)
                // Colonne de la v4 (ticket 028) conservée par la migration 4 → 5.
                assertEquals(15, details.session.hydrationRhythmMin)
                assertEquals(1, details.intakes.size)
                assertNotNull(details.feedback)
                val item = ProductSnapshot.fromJson(details.items.single().productSnapshotJson)
                assertNull(item.icon)
                assertEquals(ProductIcon.GEL, item.displayIcon)

                val template = db.planTemplateDao().getAll().single()
                assertEquals(setOf(10L, 2L), template.items.map { it.productId }.toSet())

                // Un générique reste non modifiable, icône comprise (ticket 029, CA1).
                val repository = ProductRepository(db.productDao())
                val builtIn = all.single { it.id == 1L }
                assertEquals(false, repository.update(builtIn.copy(icon = ProductIcon.CAFFEINE)))
                assertNull(repository.get(1)!!.icon)
                // Un produit supprimé non plus.
                assertEquals(false, repository.update(all.single { it.id == 10L }.copy(icon = ProductIcon.FLASK)))
                assertNull(repository.get(10)!!.icon)
            } finally {
                db.close()
            }
        }

    @Test
    fun `a v1 database migrates through every version up to v5`() = runTest {
        helper.createDatabase(1).use { c ->
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, volumeMl, isFavorite, isBuiltIn, builtInKey) VALUES " +
                    "(1, 'Gel 25 g', 'GEL', 25.0, NULL, 0, 1, '${BuiltInProducts.KEY_GEL_25G}'), " +
                    "(10, 'Boisson maison', 'DRINK', 40.0, 750.0, 1, 0, NULL)"
            )
        }
        helper.runMigrationsAndValidate(5).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val all = db.productDao().getAll()
            assertEquals(listOf(1L, 10L), all.map { it.id })
            assertEquals(listOf(ProductIcon.GEL, ProductIcon.BOTTLE), all.map { it.displayIcon })
            assertTrue(all.single { it.id == 10L }.isFavorite)
        } finally {
            db.close()
        }
    }

    @Test
    fun `unknown icon and accent names stored in the database are read as the type icon, not a crash`() = runTest {
        val db = FuelDatabase.createInMemory(context)
        try {
            val repository = ProductRepository(db.productDao())
            val id = repository.add(
                ProductEntity(
                    name = "Gel futur",
                    type = ProductType.GEL,
                    carbsG = 25.0,
                    icon = ProductIcon.FLASK,
                    accent = ProductAccent.PLUM
                )
            )
            db.openHelper.writableDatabase.execSQL(
                "UPDATE product SET icon = 'ROCKET', accent = 'PINK' WHERE id = ?",
                arrayOf(id)
            )
            db.openHelper.writableDatabase.execSQL(
                "UPDATE product SET icon = '', accent = 'green' WHERE builtInKey = ?",
                arrayOf(BuiltInProducts.KEY_GEL_25G)
            )

            // Lecture par la liste observée (écran Produits) et par identifiant (éditeur).
            val listed = repository.products.first()
            val future = listed.single { it.id == id }
            assertNull(future.icon)
            assertNull(future.accent)
            assertEquals(ProductIcon.GEL, future.displayIcon)
            val builtIn = listed.single { it.builtInKey == BuiltInProducts.KEY_GEL_25G }
            assertNull(builtIn.icon)
            assertNull(builtIn.accent)
            assertEquals(ProductIcon.GEL, repository.get(id)!!.displayIcon)

            // L'instantané d'un tel produit n'a pas d'icône ; choisir à nouveau une icône la remplace.
            assertNull(ProductSnapshot.of(future).icon)
            assertTrue(repository.update(future.copy(icon = ProductIcon.CAFFEINE, accent = ProductAccent.SLATE)))
            repository.get(id)!!.let {
                assertEquals(ProductIcon.CAFFEINE, it.icon)
                assertEquals(ProductAccent.SLATE, it.accent)
            }
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "product-icon-qa-test.db"
    }
}

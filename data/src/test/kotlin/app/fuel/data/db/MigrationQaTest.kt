package app.fuel.data.db

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.model.ProductSnapshot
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
 * QA ticket 012 : migration 1 → 2 d'une base v1 « réaliste » (génériques, produit de l'utilisateur, produit
 * supprimé logiquement référencé par une séance et un modèle, prises, ressenti). Rien ne doit être perdu ni
 * supprimé en cascade ; les génériques ne sont pas dupliqués ; le nouveau ratio vaut `null` partout.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationQaTest {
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
    fun `v1 database with sessions, templates and soft-deleted product keeps everything after migration`() = runTest {
        val snapshotV1 = """{"name":"Gel perso","type":"GEL","carbsG":22.0,"sodiumMg":50.0,"formatVersion":1}"""
        helper.createDatabase(1).use { c ->
            // Génériques tels que créés par le pré-remplissage v1 (sans colonne fructoseRatio).
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, volumeMl, isFavorite, isBuiltIn, builtInKey) " +
                    "VALUES " +
                    "(1, 'Gel 25 g', 'GEL', 25.0, NULL, 1, 1, '${BuiltInProducts.KEY_GEL_25G}'), " +
                    "(2, 'Barre 40 g', 'BAR', 40.0, NULL, 0, 1, '${BuiltInProducts.KEY_BAR_40G}'), " +
                    "(3, 'Bidon 500 mL', 'DRINK', 30.0, 500.0, 0, 1, '${BuiltInProducts.KEY_DRINK_500ML_60GPL}')"
            )
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, sodiumMg, isFavorite, isBuiltIn, deletedAt) VALUES " +
                    "(10, 'Gel perso', 'GEL', 22.0, 50.0, 0, 0, 1700000000000), " +
                    "(11, 'Boisson maison', 'DRINK', 40.0, 350.5, 1, 0, NULL)"
            )
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, " +
                    "status, " +
                    "pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                    "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson) VALUES " +
                    "(1, 'CYCLING', 1700000000000, 120, 'IF', 'NONE', 'DONE', 0, 'MANUAL', '{}', 1, '{}', " +
                    "60.0, 120.0, 500.0, 400.0, '{}')"
            )
            c.execSQL(
                "INSERT INTO session_item (id, sessionId, productId, productSnapshotJson, quantity) VALUES " +
                    "(1, 1, 10, '$snapshotV1', 3.0)"
            )
            c.execSQL(
                "INSERT INTO scheduled_intake (sessionId, sessionItemId, plannedOffsetSec, kind, label, carbsG, " +
                    "waterMl, sodiumMg, status) VALUES (1, 1, 1200, 'EAT', 'Gel perso', 22.0, 0.0, 50.0, 'TAKEN')"
            )
            c.execSQL(
                "INSERT INTO feedback (sessionId, energy, digestiveComfort, symptoms, createdAt) " +
                    "VALUES (1, 4, 5, '', 1700000100000)"
            )
            c.execSQL(
                "INSERT INTO plan_template (id, name, sport, durationMin, createdAt) " +
                    "VALUES (1, 'Sortie 2 h', 'CYCLING', 120, 1)"
            )
            c.execSQL(
                "INSERT INTO plan_template_item (templateId, productId, quantity) VALUES (1, 10, 2.0), (1, 3, 1.0)"
            )
        }
        helper.runMigrationsAndValidate(2).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val all = db.productDao().getAll()
            assertEquals(listOf(1L, 2L, 3L, 10L, 11L), all.map { it.id })
            assertTrue(all.all { it.fructoseRatio == null })
            // Les génériques ne sont pas ré-insérés (le pré-remplissage ne tourne qu'à la création).
            assertEquals(3, all.count { it.isBuiltIn })
            // Le produit supprimé reste en base, hors des listes.
            val deleted = all.single { it.id == 10L }
            assertEquals(1_700_000_000_000L, deleted.deletedAt)
            val active = db.productDao().observeActive().first().map { it.id }.toSet()
            assertEquals(setOf(1L, 2L, 3L, 11L), active)
            assertEquals(350.5, all.single { it.id == 11L }.sodiumMg!!, 0.0)

            val details = db.sessionDao().getDetails(1)
            assertNotNull(details)
            details!!
            val item = details.items.single()
            assertEquals(10L, item.productId)
            assertEquals(3.0, item.quantity, 0.0)
            val snapshot = ProductSnapshot.fromJson(item.productSnapshotJson)
            assertEquals("Gel perso", snapshot.name)
            assertNull(snapshot.fructoseRatio)
            assertEquals(1, details.intakes.size)
            assertNotNull(details.feedback)

            val template = db.planTemplateDao().getAll().single()
            assertEquals(setOf(10L, 3L), template.items.map { it.productId }.toSet())

            // Après migration, le dépôt modifie le ratio d'un produit v1.
            val repository = ProductRepository(db.productDao())
            val drink = repository.get(11)!!
            assertTrue(repository.update(drink.copy(fructoseRatio = 0.8)))
            assertEquals(0.8, repository.get(11)!!.fructoseRatio!!, 0.0)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val TEST_DB = "migration-qa.db"
    }
}

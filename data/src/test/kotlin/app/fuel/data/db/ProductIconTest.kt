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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 032 : icône et accent d'un produit. Migration 4 → 5 (colonnes nullables, aucune perte), stockage et
 * modification par le dépôt, instantané `ProductSnapshot` (anciens JSON relisibles, noms inconnus tolérés), icône par
 * défaut du type.
 */
@RunWith(RobolectricTestRunner::class)
class ProductIconTest {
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
    fun `v4 products are migrated to v5 without loss, with no icon nor accent yet`() = runTest {
        val snapshotV4 = """{"name":"Gel perso","type":"GEL","carbsG":22.0,"formatVersion":1,"fructoseRatio":0.8}"""
        helper.createDatabase(4).use { c ->
            c.execSQL(
                "INSERT INTO product (id, name, type, carbsG, sodiumMg, volumeMl, isFavorite, isBuiltIn, builtInKey, " +
                    "fructoseRatio) VALUES " +
                    "(1, 'Gel 25 g', 'GEL', 25.0, NULL, NULL, 0, 1, '${BuiltInProducts.KEY_GEL_25G}', NULL), " +
                    "(10, 'Gel perso', 'GEL', 22.0, 50.0, NULL, 1, 0, NULL, 0.8), " +
                    "(11, 'Boisson maison', 'DRINK', 40.0, 350.0, 750.0, 0, 0, NULL, NULL)"
            )
            c.execSQL(
                "INSERT INTO session (id, sport, plannedStartAt, durationMin, intensityMode, weatherSource, status, " +
                    "pausedTotalMs, origin, inputsJson, engineVersion, paramsJson, targetCarbsGph, " +
                    "targetCarbsTotalG, targetWaterMlph, targetSodiumMgph, calcDetailsJson) VALUES (1, 'CYCLING', " +
                    "1000, 120, 'RPE', 'NONE', 'DONE', 0, 'MANUAL', '{}', 2, '{}', 60.0, 120.0, 500.0, 300.0, '{}')"
            )
            c.execSQL(
                "INSERT INTO session_item (id, sessionId, productId, productSnapshotJson, quantity) VALUES " +
                    "(1, 1, 10, '$snapshotV4', 2.0)"
            )
        }
        // Migration automatique 4 → 5, validée contre le schéma exporté v5.
        helper.runMigrationsAndValidate(5).close()

        val db = Room.databaseBuilder(context, FuelDatabase::class.java, file.absolutePath).build()
        try {
            val all = db.productDao().getAll()
            assertEquals(listOf(1L, 10L, 11L), all.map { it.id })
            assertTrue(all.all { it.icon == null && it.accent == null })
            // Sans choix, chaque produit garde l'icône de son type (CA2).
            assertEquals(
                listOf(ProductIcon.GEL, ProductIcon.GEL, ProductIcon.BOTTLE),
                all.map { it.displayIcon }
            )
            val gel = all.single { it.id == 10L }
            assertEquals(0.8, gel.fructoseRatio!!, 0.0)
            assertTrue(gel.isFavorite)

            // L'instantané écrit avant le ticket 032 se relit, sans icône (icône du type).
            val snapshot = ProductSnapshot.fromJson(db.sessionDao().getDetails(1)!!.items.single().productSnapshotJson)
            assertEquals("Gel perso", snapshot.name)
            assertNull(snapshot.icon)
            assertNull(snapshot.accent)
            assertEquals(ProductIcon.GEL, snapshot.displayIcon)

            // Après migration, le dépôt enregistre une icône et un accent sur un produit v4.
            val repository = ProductRepository(db.productDao())
            assertTrue(repository.update(gel.copy(icon = ProductIcon.FLASK, accent = ProductAccent.PLUM)))
            repository.get(10)!!.let {
                assertEquals(ProductIcon.FLASK, it.icon)
                assertEquals(ProductAccent.PLUM, it.accent)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `icon and accent are stored, updated, cleared and copied into the snapshot`() = runTest {
        val db = FuelDatabase.createInMemory(context)
        try {
            val repository = ProductRepository(db.productDao())
            // Les modèles génériques n'ont pas d'icône enregistrée : ils affichent celle de leur type (CA2).
            val models = repository.products.first().filter { it.isBuiltIn }
            assertTrue(models.all { it.icon == null })
            assertEquals(
                setOf(ProductIcon.GEL, ProductIcon.BAR, ProductIcon.BOTTLE, ProductIcon.TABLET),
                models.map { it.displayIcon }.toSet()
            )

            val id = repository.add(
                ProductEntity(
                    name = "Gaufre miel",
                    type = ProductType.BAR,
                    carbsG = 22.0,
                    icon = ProductIcon.WAFFLE,
                    accent = ProductAccent.TEAL
                )
            )
            val saved = repository.get(id)!!
            assertEquals(ProductIcon.WAFFLE, saved.displayIcon)
            assertEquals(ProductAccent.TEAL, saved.accent)

            val snapshot = ProductSnapshot.of(saved)
            assertEquals(ProductIcon.WAFFLE, snapshot.icon)
            assertEquals(ProductAccent.TEAL, snapshot.accent)
            assertEquals(snapshot, ProductSnapshot.fromJson(snapshot.toJson()))

            assertTrue(repository.update(saved.copy(icon = null, accent = null)))
            repository.get(id)!!.let {
                assertNull(it.icon)
                assertNull(it.accent)
                assertEquals(ProductIcon.BAR, it.displayIcon)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `snapshot JSON writes the icon by name and tolerates unknown names`() {
        val json = ProductSnapshot(
            "Gel",
            ProductType.GEL,
            carbsG = 25.0,
            iconName = ProductIcon.CAFFEINE.name,
            accentName = ProductAccent.SLATE.name
        ).toJson()
        assertTrue(json, json.contains("\"icon\":\"CAFFEINE\""))
        assertTrue(json, json.contains("\"accent\":\"SLATE\""))

        // Icône ajoutée par une version plus récente : relue sans erreur, icône du type.
        val newer = """{"name":"Gel","type":"GEL","carbsG":25.0,"formatVersion":1,"icon":"ROCKET","accent":"PINK"}"""
        val snapshot = ProductSnapshot.fromJson(newer)
        assertNull(snapshot.icon)
        assertNull(snapshot.accent)
        assertEquals(ProductIcon.GEL, snapshot.displayIcon)
    }

    @Test
    fun `database converters tolerate unknown icon and accent names`() {
        val converters = Converters()
        assertEquals("BANANA", converters.iconToString(ProductIcon.BANANA))
        assertEquals(ProductIcon.BANANA, converters.stringToIcon("BANANA"))
        assertNull(converters.stringToIcon("ROCKET"))
        assertNull(converters.stringToIcon(null))
        assertNull(converters.iconToString(null))
        assertEquals(ProductAccent.PLUM, converters.stringToAccent(converters.accentToString(ProductAccent.PLUM)))
        assertNull(converters.stringToAccent("PINK"))
    }

    @Test
    fun `every product type has a default icon`() {
        assertEquals(ProductIcon.GEL, ProductIcon.defaultFor(ProductType.GEL))
        assertEquals(ProductIcon.GEL, ProductIcon.defaultFor(ProductType.HOMEMADE_GEL))
        assertEquals(ProductIcon.BAR, ProductIcon.defaultFor(ProductType.BAR))
        assertEquals(ProductIcon.BOTTLE, ProductIcon.defaultFor(ProductType.DRINK))
        assertEquals(ProductIcon.TABLET, ProductIcon.defaultFor(ProductType.SALT_TABLET))
        assertEquals(ProductIcon.BANANA, ProductIcon.defaultFor(ProductType.FOOD))
        assertEquals(ProductIcon.BAG, ProductIcon.defaultFor(ProductType.OTHER))
    }

    private companion object {
        const val TEST_DB = "product-icon-test.db"
    }
}

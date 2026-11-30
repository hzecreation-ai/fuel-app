package app.fuel.data.db

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import app.fuel.data.TestData
import app.fuel.data.backup.BackupCheck
import app.fuel.data.backup.BackupCodec
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProductRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 035 : `OCHRE` et `RED` deviennent `TEAL` (bleu canard) et `PLUM` (prune). Les anciens noms, déjà écrits en
 * base, dans les instantanés JSON et dans les exports 017, restent lus sans migration ; seuls les nouveaux sont écrits.
 */
@RunWith(RobolectricTestRunner::class)
class ProductAccentLegacyTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun `old names are read as the new accents, new names are written`() {
        assertEquals(ProductAccent.TEAL, ProductAccent.fromName("OCHRE"))
        assertEquals(ProductAccent.PLUM, ProductAccent.fromName("RED"))
        ProductAccent.entries.forEach { assertEquals(it, ProductAccent.fromName(it.name)) }
        assertNull(ProductAccent.fromName("PINK"))
        assertNull(ProductAccent.fromName(null))
        assertFalse(ProductAccent.entries.any { it.name in ProductAccent.LEGACY_NAMES })

        val converters = Converters()
        assertEquals(ProductAccent.TEAL, converters.stringToAccent("OCHRE"))
        assertEquals(ProductAccent.PLUM, converters.stringToAccent("RED"))
        assertEquals("TEAL", converters.accentToString(ProductAccent.TEAL))
        assertEquals("PLUM", converters.accentToString(ProductAccent.PLUM))
    }

    @Test
    fun `old names stored in the database are read without migration`() = runTest {
        val db = FuelDatabase.createInMemory(context)
        try {
            val repository = ProductRepository(db.productDao())
            val ochre = repository.add(ProductEntity(name = "Barre", type = ProductType.BAR, carbsG = 30.0))
            val red = repository.add(ProductEntity(name = "Gel caféine", type = ProductType.GEL, carbsG = 25.0))
            val sql = db.openHelper.writableDatabase
            sql.execSQL("UPDATE product SET accent = 'OCHRE' WHERE id = ?", arrayOf(ochre))
            sql.execSQL("UPDATE product SET accent = 'RED' WHERE id = ?", arrayOf(red))

            assertEquals(ProductAccent.TEAL, repository.get(ochre)!!.accent)
            assertEquals(ProductAccent.PLUM, repository.get(red)!!.accent)
            // Un nouvel instantané (ou un nouvel enregistrement) écrit le nouveau nom.
            assertEquals("PLUM", ProductSnapshot.of(repository.get(red)!!).accentName)
        } finally {
            db.close()
        }
    }

    @Test
    fun `old snapshots keep their stored name and display the new accent`() {
        val old = """{"name":"Gel","type":"GEL","carbsG":25.0,"formatVersion":1,"icon":"GEL","accent":"RED"}"""
        val snapshot = ProductSnapshot.fromJson(old)
        assertEquals(ProductAccent.PLUM, snapshot.accent)
        // Aucune réécriture destructive : le JSON relu garde l'ancien nom.
        assertEquals("RED", snapshot.accentName)
        assertEquals(snapshot, ProductSnapshot.fromJson(snapshot.toJson()))
    }

    @Test
    fun `a 017 export written with the old names is imported with the new accents`() {
        val product =
            ProductEntity(id = 10, name = "Gel", type = ProductType.GEL, carbsG = 25.0, accent = ProductAccent.PLUM)
        val snapshot = ProductSnapshot.of(product).copy(accentName = "OCHRE").toJson()
        val content = DatabaseContent(
            products = listOf(product),
            templates = emptyList(),
            templateItems = emptyList(),
            sessions = listOf(TestData.session().copy(id = 3)),
            sessionItems = listOf(SessionItemEntity(7, 3, 10, snapshot, 1.0)),
            intakes = emptyList(),
            feedbacks = emptyList()
        )
        val schema = FuelDatabase.SCHEMA_VERSION
        val profile = UserProfile(mainSport = Sport.CYCLING, sports = setOf(Sport.CYCLING))
        // Fichier d'avant le ticket 035 : accent du produit écrit « RED », celui de l'instantané « OCHRE ».
        val text = BackupCodec.encode(profile, content, schema, 1L)
            .replace("\"accent\": \"PLUM\"", "\"accent\": \"RED\"")
        assertTrue(text, text.contains("\"accent\": \"OCHRE\""))
        assertTrue(text, text.contains("\"accent\": \"RED\""))

        val check = BackupCodec.decode(text, schema)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
        val parsed = (check as BackupCheck.Valid).backup.content
        assertEquals(ProductAccent.PLUM, parsed.products.single().accent)
        assertEquals(
            ProductAccent.TEAL,
            ProductSnapshot.fromJson(parsed.sessionItems.single().productSnapshotJson).accent
        )
    }
}

package app.fuel.feature.products

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Icône et accent dans la saisie d'un produit (ticket 032, CA1 et CA2). */
class ProductFormIconTest {
    private val gel = ProductForm(name = "Gel", type = ProductType.GEL, carbsText = "25")

    @Test
    fun `without a choice, the icon is the one of the type and follows a type change`() {
        assertNull(gel.icon)
        assertEquals(ProductIcon.GEL, gel.displayIcon)
        assertEquals(ProductIcon.BOTTLE, gel.withType(ProductType.DRINK).displayIcon)
        assertEquals(ProductIcon.TABLET, gel.withType(ProductType.SALT_TABLET).displayIcon)
        assertEquals(ProductIcon.BAG, gel.withType(ProductType.OTHER).displayIcon)
        assertNull(gel.toEntity().icon)
        assertNull(gel.toEntity().accent)
    }

    @Test
    fun `a chosen icon and accent are kept across a type change and saved`() {
        val chosen = gel.copy(icon = ProductIcon.CAFFEINE, accent = ProductAccent.OCHRE)
        assertEquals(ProductIcon.CAFFEINE, chosen.withType(ProductType.BAR).displayIcon)

        val entity = chosen.toEntity(id = 7)
        assertEquals(ProductIcon.CAFFEINE, entity.icon)
        assertEquals(ProductAccent.OCHRE, entity.accent)
    }

    @Test
    fun `a saved product reopens with its icon and accent, a copy keeps them`() {
        val product = ProductEntity(
            id = 3,
            name = "Gaufre",
            type = ProductType.BAR,
            carbsG = 22.0,
            icon = ProductIcon.WAFFLE,
            accent = ProductAccent.RED
        )
        val form = ProductForm.from(product)
        assertEquals(ProductIcon.WAFFLE, form.icon)
        assertEquals(ProductAccent.RED, form.accent)
        assertEquals(product.copy(id = 0), form.toEntity())

        // Un ancien produit sans icône s'ouvre avec l'icône de son type.
        assertEquals(ProductIcon.BAR, ProductForm.from(product.copy(icon = null)).displayIcon)
    }

    @Test
    fun `the form kept in the saved state keeps the icon, an older saved form has none`() {
        val chosen = gel.copy(icon = ProductIcon.FLASK, accent = ProductAccent.SLATE)
        val json = PersistenceJson.encodeToString(ProductForm.serializer(), chosen)
        assertEquals(chosen, PersistenceJson.decodeFromString(ProductForm.serializer(), json))

        val older = """{"name":"Gel","type":"GEL","carbsText":"25"}"""
        val restored = PersistenceJson.decodeFromString(ProductForm.serializer(), older)
        assertNull(restored.icon)
        assertEquals(ProductIcon.GEL, restored.displayIcon)
    }
}

package app.fuel.feature.home

import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** QA ticket 031, CA1 : cas limites de la conversion plan → rangée d'icônes (bornes 5 / 6 / 12, regroupements). */
class PlanPreviewQaTest {
    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0)
    private val drink = ProductSnapshot("Boisson iso", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)

    private fun item(id: Long, productId: Long?, snapshot: ProductSnapshot, quantity: Double) =
        SessionItemEntity(id, sessionId = 1, productId, snapshot.toJson(), quantity)

    private fun products(count: Int) = (1..count).map { i ->
        item(i.toLong(), productId = 100L + i, gel.copy(name = "Gel $i"), 1.0)
    }

    // Ticket 089 : les bornes 5 / 6 / 12 de l'ancienne `PlanPreviews.preview` (jamais appelée par l'écran) sont
    // couvertes par `fittingCount` (PlanPreviewTest, BUG-035) ; reste ici la conversion, qui garde tout et dans l'ordre.
    @Test
    fun `every product is kept, in order, whatever the count`() {
        listOf(5, 6, 12).forEach { count ->
            val items = PlanPreviews.itemsOf(products(count))

            assertEquals((1..count).map { "Gel $it" }, items.map { it.snapshot.name })
        }
    }

    @Test
    fun `the same product on several lines counts once, quantities added, before the plus N threshold`() {
        // 6 lignes mais 5 produits : pas de « +N ».
        val lines = products(4) + item(5, productId = 101, gel.copy(name = "Gel 1"), 2.0) +
            item(6, productId = 200, gel.copy(name = "Gel 5"), 1.0)
        val items = PlanPreviews.itemsOf(lines)

        assertEquals(5, items.size)
        assertEquals(3.0, items.first().quantity, 1e-9)
        assertEquals(PlanQuantity.Units(3.0), items.first().badge)
    }

    @Test
    fun `a drink added on several lines shows the summed volume in mL (BUG-032)`() {
        val items = PlanPreviews.itemsOf(
            listOf(item(1, 7, drink, 1.0), item(2, 8, gel, 2.0), item(3, 7, drink, 1.5))
        )

        assertEquals(listOf("p7", "p8"), items.map { it.key })
        assertEquals(PlanQuantity.Millilitres(1250), items.first().badge)
    }

    @Test
    fun `drink badge stays in mL for one container and falls back to units without a usable volume`() {
        assertEquals(PlanQuantity.Millilitres(500), PlanPreviewItem("d", drink, 1.0).badge)
        assertEquals(PlanQuantity.Millilitres(250), PlanPreviewItem("d", drink, 0.5).badge)
        assertEquals(PlanQuantity.Units(2.0), PlanPreviewItem("d", drink.copy(volumeMl = 0.0), 2.0).badge)
        assertEquals(PlanQuantity.Units(1.0), PlanPreviewItem("d", drink.copy(volumeMl = Double.NaN), 1.0).badge)
        // Volume renseigné sur un produit qui n'est pas une boisson : compté en unités.
        assertEquals(PlanQuantity.Units(2.0), PlanPreviewItem("g", gel.copy(volumeMl = 60.0), 2.0).badge)
    }

    @Test
    fun `the snapshot decides the icon, even for a product deleted or changed after the plan`() {
        // Suppression logique : la ligne garde productId et l'instantané (icône choisie au 032).
        val chosen = gel.copy(name = "Gel supprimé", iconName = "CAFFEINE")
        val items = PlanPreviews.itemsOf(listOf(item(1, 42, chosen, 2.0)))

        assertEquals(ProductIcon.CAFFEINE, items.single().snapshot.displayIcon)
        assertEquals("Gel supprimé", items.single().snapshot.name)
        // Icône inconnue (version plus récente) : icône du type.
        val unknown = PlanPreviews.itemsOf(listOf(item(1, 42, gel.copy(iconName = "ROCKET"), 1.0)))
        assertEquals(ProductIcon.GEL, unknown.single().snapshot.displayIcon)
    }

    @Test
    fun `an empty plan or a plan made only of empty lines gives no icon`() {
        assertTrue(PlanPreviews.itemsOf(emptyList()).isEmpty())
        assertTrue(
            PlanPreviews.itemsOf(listOf(item(1, 1, gel, 0.0), item(2, 2, drink, Double.POSITIVE_INFINITY))).isEmpty()
        )
    }
}

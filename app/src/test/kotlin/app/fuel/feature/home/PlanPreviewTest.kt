package app.fuel.feature.home

import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 031, CA1 : plan enregistré → rangée d'icônes de l'accueil (regroupement, badges, « +N »). */
class PlanPreviewTest {
    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")
    private val drink = ProductSnapshot("Boisson 500", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)
    private val tablet = ProductSnapshot("Pastille sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 250.0)

    private fun item(id: Long, productId: Long?, snapshot: ProductSnapshot, quantity: Double) =
        SessionItemEntity(id, sessionId = 1, productId, snapshot.toJson(), quantity)

    private fun preview(count: Int) = (1..count).map { i ->
        PlanPreviewItem("p$i", gel.copy(name = "Gel $i"), 1.0)
    }

    @Test
    fun `items keep the order of addition and merge the same product`() {
        val items = PlanPreviews.itemsOf(
            listOf(
                item(3, 12, tablet, 1.0),
                item(1, 10, gel, 2.0),
                item(2, 11, drink, 1.5),
                item(4, 10, gel, 1.0)
            )
        )

        assertEquals(listOf("p10", "p11", "p12"), items.map { it.key })
        assertEquals(listOf(3.0, 1.5, 1.0), items.map { it.quantity })
        assertEquals("FLASK", items.first().snapshot.iconName)
    }

    @Test
    fun `orphan items are kept apart, unreadable or empty ones ignored`() {
        val items = PlanPreviews.itemsOf(
            listOf(
                item(1, null, gel, 1.0),
                item(2, null, gel, 1.0),
                SessionItemEntity(3, sessionId = 1, productId = 13, productSnapshotJson = "{oops", quantity = 2.0),
                item(4, 14, tablet, 0.0),
                item(5, 15, tablet, Double.NaN),
                item(6, 16, tablet, -1.0)
            )
        )

        assertEquals(listOf("s1", "s2"), items.map { it.key })
        assertTrue(PlanPreviews.itemsOf(emptyList()).isEmpty())
    }

    @Test
    fun `043 badge always tells the quantity, x1 included, drinks in mL`() {
        assertEquals(PlanQuantity.Units(1.0), PlanPreviewItem("a", gel, 1.0).badge)
        assertEquals(PlanQuantity.Units(3.0), PlanPreviewItem("a", gel, 3.0).badge)
        assertEquals(PlanQuantity.Units(0.5), PlanPreviewItem("a", gel, 0.5).badge)
        // Ticket 028 : une boisson se lit toujours en mL, même pour un seul contenant.
        assertEquals(PlanQuantity.Millilitres(750), PlanPreviewItem("b", drink, 1.5).badge)
        assertEquals(PlanQuantity.Millilitres(500), PlanPreviewItem("b", drink, 1.0).badge)
        // Boisson sans volume : comptée en unités.
        assertEquals(PlanQuantity.Units(2.0), PlanPreviewItem("c", drink.copy(volumeMl = null), 2.0).badge)
    }

    @Test
    fun `at most five icons, then plus N`() {
        assertEquals(PlanPreview(preview(5), hidden = 0), PlanPreviews.preview(preview(5)))
        assertEquals(PlanPreview(emptyList(), hidden = 0), PlanPreviews.preview(emptyList()))

        val seven = PlanPreviews.preview(preview(7))
        assertEquals(listOf("p1", "p2", "p3", "p4", "p5"), seven.shown.map { it.key })
        assertEquals(2, seven.hidden)
        assertEquals(1, PlanPreviews.preview(preview(6)).hidden)
    }

    @Test
    fun `quantities are summed and rounded like the composition screen`() {
        val items = PlanPreviews.itemsOf(
            listOf(item(1, 10, gel, 0.1), item(2, 10, gel, 0.2), item(3, 11, drink, 1.0 / 3), item(4, 11, drink, 0.2))
        )

        // 0,1 + 0,2 = 0,3 (pas 0,30000000000000004) ; boisson arrondie au mL : 166,67 + 100 = 267 mL.
        assertEquals(0.3, items[0].quantity, 0.0)
        assertEquals(PlanQuantity.Millilitres(267), items[1].badge)
    }

    @Test
    fun `081 chip figures are French, to the hundredth, thousands never broken`() {
        assertEquals("4", PlanPreviews.unitsFigure(4.0))
        assertEquals("0,5", PlanPreviews.unitsFigure(0.5))
        assertEquals("1,25", PlanPreviews.unitsFigure(1.25))
        assertEquals("0,33", PlanPreviews.unitsFigure(1.0 / 3))
        assertEquals("750", PlanPreviews.millilitresFigure(750))
        // Milliers séparés par une espace insécable normale (U+00A0), pas l'espace fine du format français.
        assertEquals("1 500", PlanPreviews.millilitresFigure(1_500))
    }

    /** Icônes de 40 dp sauf indication, espaces de 8 dp, « +N » de 40 dp. */
    private fun fit(widths: List<Int>, total: Int, maxWidth: Int) =
        PlanPreviews.fittingCount(widths, total, spacing = 8, moreWidth = 40, maxWidth = maxWidth)

    @Test
    fun `BUG-035 the row keeps plus N on the line, with fewer icons if needed`() {
        // 360 dp : 296 dp utiles ; 5 icônes + « +1 » = 280 dp.
        assertEquals(5, fit(List(5) { 40 }, total = 6, maxWidth = 296))
        // Badges larges (« 1 500 mL ») : une icône de moins, « +N » reste sur la ligne.
        assertEquals(4, fit(listOf(70, 70) + List(3) { 40 }, total = 7, maxWidth = 296))
        // Sans produit caché, pas de place réservée pour « +N » : 5 icônes = 232 dp.
        assertEquals(5, fit(List(5) { 40 }, total = 5, maxWidth = 232))
        // Un dp de moins : 4 icônes obligeraient « +1 » (232 dp), donc 3 icônes et « +2 ».
        assertEquals(3, fit(List(5) { 40 }, total = 5, maxWidth = 231))
        // Jamais plus de 5 icônes, toujours au moins une, aucune sans produit.
        assertEquals(5, fit(List(9) { 40 }, total = 9, maxWidth = 2000))
        assertEquals(1, fit(listOf(40, 40), total = 2, maxWidth = 10))
        assertEquals(0, fit(emptyList(), total = 0, maxWidth = 296))
    }
}

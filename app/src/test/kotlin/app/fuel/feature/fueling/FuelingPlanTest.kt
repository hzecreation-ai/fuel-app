package app.fuel.feature.fueling

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Opérations pures sur le plan en cours (ticket 013). */
class FuelingPlanTest {
    private val gel = ProductEntity(id = 1, name = "Gel", type = ProductType.GEL, carbsG = 25.0)
    private val drink = ProductEntity(id = 2, name = "Bidon", type = ProductType.DRINK, carbsG = 30.0, volumeMl = 500.0)

    @Test
    fun `plan lines follow the current library values, homemade and missing products keep their snapshot (BUG-031)`() {
        val gel = ProductEntity(id = 7, name = "Gel", type = ProductType.GEL, carbsG = 25.0, sodiumMg = 100.0)
        val homemade = PlanItem("h1", null, ProductSnapshot("Maison", ProductType.HOMEMADE_GEL, 30.0), 2.0)
        val orphan = PlanItem("p9", 9, ProductSnapshot("Disparu", ProductType.BAR, 40.0), 1.0)
        val lines = listOf(PlanItem.of(gel, 2.0), homemade, orphan)

        assertTrue(FuelingPlanOps.withCurrentProducts(lines, listOf(gel)) === lines)
        val updated = FuelingPlanOps.withCurrentProducts(lines, listOf(gel.copy(sodiumMg = 300.0)))
        assertEquals(300.0, updated[0].snapshot.sodiumMg!!, 0.0)
        assertEquals(2.0, updated[0].quantity, 0.0)
        assertEquals(lines.drop(1), updated.drop(1))
    }

    /** Ticket 029, CA4 : les lignes rattachées à un modèle sont repérées (avertissement), les autres non. */
    @Test
    fun `lines using a model are flagged`() {
        val model = ProductEntity(id = 3, name = "Gel 25 g", type = ProductType.GEL, carbsG = 25.0, isBuiltIn = true)
        val lines =
            listOf(
                PlanItem.of(gel, 1.0),
                PlanItem.of(model, 2.0),
                PlanItem("s4", null, ProductSnapshot("X", ProductType.BAR, 40.0), 1.0)
            )
        assertEquals(setOf("p3"), FuelingPlanOps.modelLineKeys(lines, listOf(gel, model)))
        assertEquals(emptySet<String>(), FuelingPlanOps.modelLineKeys(lines, listOf(gel)))
    }

    @Test
    fun `adding, increasing and decreasing keep one line per product`() {
        var lines = FuelingPlanOps.adjust(emptyList(), "p1", 1.0, PlanItem.of(gel, 0.0))
        lines = FuelingPlanOps.adjust(lines, "p1", 1.0)
        assertEquals(listOf(2.0), lines.map { it.quantity })
        lines = FuelingPlanOps.adjust(lines, "p1", -1.0)
        lines = FuelingPlanOps.adjust(lines, "p1", -1.0)
        assertTrue(lines.isEmpty())
        // Retirer d'une ligne absente : rien.
        assertTrue(FuelingPlanOps.adjust(emptyList(), "p1", -1.0, PlanItem.of(gel, 0.0)).isEmpty())
    }

    @Test
    fun `a drink moves by half bottles without floating drift`() {
        val item = PlanItem.of(drink, 0.0)
        assertEquals(0.5, item.step, 0.0)
        assertEquals(1.0, PlanItem.of(gel, 0.0).step, 0.0)
        var lines = emptyList<PlanItem>()
        repeat(3) { lines = FuelingPlanOps.adjust(lines, item.key, item.step, item) }
        assertEquals(1.5, lines.single().quantity, 0.0)
        assertEquals(500.0, lines.single().fuelItem.waterMl, 0.0)
    }

    @Test
    fun `session items are grouped by product and orphans keep their snapshot`() {
        val snapshot = ProductSnapshot.of(gel).toJson()
        val orphan = ProductSnapshot(name = "Gel maison 25 g", type = ProductType.HOMEMADE_GEL, carbsG = 25.0).toJson()
        val lines = FuelingPlanOps.fromSession(
            listOf(
                SessionItemEntity(
                    id = 10,
                    sessionId = 1,
                    productId = 1,
                    productSnapshotJson = snapshot,
                    quantity = 2.0
                ),
                SessionItemEntity(
                    id = 11,
                    sessionId = 1,
                    productId = 1,
                    productSnapshotJson = snapshot,
                    quantity = 1.0
                ),
                SessionItemEntity(
                    id = 12,
                    sessionId = 1,
                    productId = null,
                    productSnapshotJson = orphan,
                    quantity = 4.0
                )
            )
        )
        assertEquals(listOf("p1" to 3.0, "s12" to 4.0), lines.map { it.key to it.quantity })
        assertNull(lines[1].productId)
    }

    @Test
    fun `a legacy homemade gel stays a planned item without product (ticket 029)`() {
        val line = PlanItem(
            "h1",
            null,
            ProductSnapshot(name = "Gel maison", type = ProductType.HOMEMADE_GEL, carbsG = 25.0),
            3.0
        )
        val planned = line.toPlannedItem()
        assertNull(planned.productId)
        assertEquals(3.0, planned.quantity, 0.0)
        assertEquals("Gel maison", planned.snapshot.name)
    }

    /** Ticket 050 : seul le stock suivi limite la proposition ; boisson et stock vide sont sans limite. */
    @Test
    fun `stock limits come from tracked stock only`() {
        val soldOut = ProductEntity(id = 3, name = "Barre", type = ProductType.BAR, carbsG = 40.0, stock = 0.0)
        val tablet = ProductEntity(id = 4, name = "Pastille", type = ProductType.SALT_TABLET, carbsG = 0.0, stock = 2.5)
        val untracked = gel.copy(stock = null)
        // Une ancienne donnée pourrait porter un stock sur une boisson : il est ignoré (Stock.tracks).
        val drinkWithStock = drink.copy(stock = 1.0)
        val limits = FuelingPlanOps.stockLimits(listOf(soldOut, tablet, untracked, drinkWithStock))
        assertEquals(mapOf("p3" to 0.0, "p4" to 2.5), limits)
    }

    @Test
    fun `product names are joined in French`() {
        val and = { head: String, last: String -> "$head et $last" }
        assertEquals("", joinNames(emptyList(), and))
        assertEquals("Gel", joinNames(listOf("Gel"), and))
        assertEquals("Gel et Barre", joinNames(listOf("Gel", "Barre"), and))
        assertEquals("Gel, Barre et Pastille", joinNames(listOf("Gel", "Barre", "Pastille"), and))
    }
}

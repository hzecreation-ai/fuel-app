package app.fuel.feature.fueling

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.engine.EngineResult
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.HomemadeGelCalculator
import app.fuel.engine.composition.HomemadeGelInput
import app.fuel.engine.composition.PlanComposer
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
    fun `two homemade gel recipes get distinct ids and the engine accepts both (note M5)`() {
        val calculator = HomemadeGelCalculator()
        fun recipe(carbs: Double) = (
            calculator.calculate(
                HomemadeGelInput(gelCount = 4, carbsPerGelGrams = carbs, fructoseRatio = 0.8)
            ) as EngineResult.Success
            )
            .value.recipe
        var lines = emptyList<PlanItem>()
        lines = lines + PlanItem.homemade(recipe(25.0), 4, "Gel maison 25 g", FuelingPlanOps.nextHomemadeIndex(lines))
        lines = lines + PlanItem.homemade(recipe(30.0), 2, "Gel maison 30 g", FuelingPlanOps.nextHomemadeIndex(lines))
        assertEquals(listOf("h1", "h2"), lines.map { it.key })
        assertEquals(0.8, lines.first().snapshot.fructoseRatio!!, 1e-9)
        assertEquals(ProductType.HOMEMADE_GEL, lines.first().snapshot.type)

        val result = PlanComposer().evaluate(lines.map { it.line }, CompositionTargets(2.0, 60.0))
        assertTrue(result.toString(), result is EngineResult.Success)
        assertEquals(160.0, (result as EngineResult.Success).value.totals.carbsGrams, 1e-6)
    }

    @Test
    fun `a homemade gel becomes a planned item without product`() {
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
}

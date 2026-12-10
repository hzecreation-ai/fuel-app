package app.fuel.feature.fueling

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.domain.FuelingPlanOps
import app.fuel.domain.PlanItem
import app.fuel.domain.isShortSession
import app.fuel.engine.EngineParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 028, CA1 : boissons par pas de 250 mL, affichées en mL. */
class DrinkMlTest {
    private val gel = ProductEntity(id = 1, name = "Gel", type = ProductType.GEL, carbsG = 25.0)
    private val bottle500 =
        ProductEntity(id = 2, name = "Bidon", type = ProductType.DRINK, carbsG = 30.0, volumeMl = 500.0)
    private val bottle750 =
        ProductEntity(id = 3, name = "Grand", type = ProductType.DRINK, carbsG = 45.0, volumeMl = 750.0)

    private fun ml(lines: List<PlanItem>, key: String) = lines.single { it.key == key }.drinkMl

    @Test
    fun `a 750 mL bottle moves by 250 mL`() {
        val item = PlanItem.of(bottle750, 0.0)
        var lines = FuelingPlanOps.adjust(emptyList(), item.key, item.step, item)
        assertEquals(250L, ml(lines, item.key))
        repeat(4) { lines = FuelingPlanOps.adjust(lines, item.key, item.step) }
        assertEquals(1_250L, ml(lines, item.key))
        assertEquals(1_250.0 / 750.0, lines.single().quantity, 1e-12)
        repeat(5) { lines = FuelingPlanOps.adjust(lines, item.key, -item.step) }
        assertTrue(lines.isEmpty())
    }

    @Test
    fun `a 500 mL bottle still moves by half bottles`() {
        val item = PlanItem.of(bottle500, 0.0)
        assertEquals(0.5, item.step, 0.0)
        var lines = FuelingPlanOps.adjust(emptyList(), item.key, item.step, item)
        lines = FuelingPlanOps.adjust(lines, item.key, item.step)
        assertEquals(1.0, lines.single().quantity, 0.0)
        assertEquals(500L, lines.single().drinkMl)
    }

    /** Un ancien plan à 375 mL (½ bidon de 750) retombe sur la grille de 250 mL. */
    @Test
    fun `off grid volumes snap to the next multiple of 250 mL`() {
        val old = PlanItem.of(bottle750, 0.5)
        assertEquals(375L, old.drinkMl)
        assertEquals(500L, ml(FuelingPlanOps.adjust(listOf(old), old.key, old.step), old.key))
        assertEquals(250L, ml(FuelingPlanOps.adjust(listOf(old), old.key, -old.step), old.key))
    }

    @Test
    fun `solids and drinks without volume keep unit steps and no mL`() {
        assertEquals(1.0, PlanItem.of(gel, 0.0).step, 0.0)
        assertNull(PlanItem.of(gel, 2.0).drinkMl)
        val noVolume = PlanItem("s1", null, ProductSnapshot("Boisson", ProductType.DRINK, 20.0), 1.0)
        assertNull(noVolume.drinkMl)
        assertEquals(1.0, noVolume.step, 0.0)
    }

    @Test
    fun `saved drink quantities are rounded to the mL, not to the hundredth`() {
        val item = PlanItem.of(bottle750, 0.0)
        assertEquals(1.0 / 3.0, FuelingPlanOps.roundFor(item, 0.333333333), 1e-12)
        assertEquals(250L, item.copy(quantity = FuelingPlanOps.roundFor(item, 0.333333333)).drinkMl)
        val snapshot = ProductSnapshot.of(bottle750).toJson()
        val rows = listOf(1L, 2L).map {
            SessionItemEntity(
                id = it,
                sessionId = 1,
                productId = 3,
                productSnapshotJson = snapshot,
                quantity =
                    1.0 / 3.0
            )
        }
        assertEquals(500L, FuelingPlanOps.fromSession(rows).single().drinkMl)
        assertEquals(2.33, FuelingPlanOps.roundFor(PlanItem.of(gel, 0.0), 2.333), 0.0)
    }

    /** CA5 (paramètres de la version 5) : sortie courte sous 60 min ; depuis BUG-082 (version 6), plus de seuil. */
    @Test
    fun `short session threshold`() {
        val v5 = EngineParameters.DEFAULT.composition.copy(minDrinkPlanMinutes = 60.0)
        assertTrue(isShortSession(0.75, v5))
        assertFalse(isShortSession(1.0, v5))
        assertFalse(isShortSession(0.75, EngineParameters.DEFAULT.composition))
    }
}

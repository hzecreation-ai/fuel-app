package app.fuel.domain

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.engine.multisport.MultisportLeg
import org.junit.Assert.assertEquals
import org.junit.Test

/** Ticket 085-d2 : opérations du plan d'un triathlon (stock réservé par l'autre segment, lignes par segment). */
class TriathlonPlanOpsTest {
    private val gel = ProductEntity(id = 1, name = "Gel", type = ProductType.GEL, carbsG = 25.0, stock = 5.0)
    private val bar = ProductEntity(id = 2, name = "Barre", type = ProductType.BAR, carbsG = 40.0, stock = 1.0)
    private val chews = ProductEntity(id = 3, name = "Pâtes de fruits", type = ProductType.GEL, carbsG = 20.0)

    @Test
    fun `stock limits are reduced by the quantities already planned elsewhere, never below zero`() {
        val reserved = listOf(PlanItem.of(gel, 3.0), PlanItem.of(bar, 2.0), PlanItem.of(chews, 4.0))
        val limits = FuelingPlanOps.stockLimits(listOf(gel, bar, chews), reserved)

        assertEquals(mapOf("p1" to 2.0, "p2" to 0.0), limits)
        // Sans réservation : le stock du moment (ticket 050).
        assertEquals(mapOf("p1" to 5.0, "p2" to 1.0), FuelingPlanOps.stockLimits(listOf(gel, bar, chews), emptyList()))
    }

    @Test
    fun `saved items are split by segment position, the same product may be in both`() {
        fun item(id: Long, product: ProductEntity, quantity: Double, position: Int?) = SessionItemEntity(
            id = id,
            sessionId = 1,
            productId = product.id,
            productSnapshotJson = ProductSnapshot.of(product).toJson(),
            quantity = quantity,
            segmentPosition = position
        )
        val items = listOf(
            item(1, gel, 2.0, MultisportLeg.BIKE.position),
            item(2, gel, 1.0, MultisportLeg.RUN.position),
            item(3, bar, 1.0, MultisportLeg.BIKE.position),
            // Sans segment (ne devrait pas exister) : rangé avec le vélo.
            item(4, gel, 1.0, null)
        )
        val byLeg = FuelingPlanOps.fromSessionByLeg(
            items,
            listOf(MultisportLeg.BIKE, MultisportLeg.RUN),
            MultisportLeg.BIKE
        )

        assertEquals(listOf("p1" to 3.0, "p2" to 1.0), byLeg.getValue(MultisportLeg.BIKE).map { it.key to it.quantity })
        assertEquals(listOf("p1" to 1.0), byLeg.getValue(MultisportLeg.RUN).map { it.key to it.quantity })
    }
}

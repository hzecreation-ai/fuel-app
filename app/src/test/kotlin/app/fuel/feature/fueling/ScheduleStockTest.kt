package app.fuel.feature.fueling

import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakePortion
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.Stock
import app.fuel.domain.PlanItem
import app.fuel.engine.EngineResult
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.schedule.ScheduledIntake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Ticket 049 : chaque prise enregistrée garde la part de chaque produit de la bibliothèque (prises mixtes comprises),
 * y compris après relecture et nouvel enregistrement des horaires ; c'est elle que décompte le stock.
 */
class ScheduleStockTest {
    private val gel = PlanItem("p1", 1L, ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0), 4.0)
    private val bar = PlanItem("p2", 2L, ProductSnapshot("Barre", ProductType.BAR, carbsG = 40.0), 1.0)
    private val tablet = PlanItem(
        "p5",
        5L,
        ProductSnapshot("Pastille", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 200.0),
        2.0
    )

    /** Gel maison calculé par l'outil : pas de produit en bibliothèque, jamais décompté. */
    private val homemade = PlanItem("s9", null, ProductSnapshot("Gel maison", ProductType.GEL, carbsG = 30.0), 1.0)

    private fun intake(vararg portions: Pair<PlanItem, Double>) = ScheduledIntake(
        index = 1,
        atMinutes = 20.0,
        portions = portions.map { (item, quantity) -> PlanLine(item.fuelItem, quantity) },
        label = "Prise",
        carbsGrams = portions.sumOf { (item, quantity) -> item.snapshot.carbsG * quantity },
        waterMl = 0.0,
        sodiumMg = 0.0
    )

    private fun scheduleOf(vararg intakes: ScheduledIntake) = IntakeSchedule(
        durationMinutes = 120.0,
        intervalMinutes = 20.0,
        intakes = intakes.toList(),
        unplaced = emptyList(),
        carbsGrams = intakes.sumOf { it.carbsGrams },
        waterMl = 0.0,
        sodiumMg = 0.0,
        warnings = emptyList(),
        names = emptyMap(),
        engineVersion = 3,
        parameters = ScheduleParameters()
    )

    private val lines = listOf(gel, bar, tablet, homemade)

    @Test
    fun `a mixed intake records each product of the library, not the homemade gel`() {
        val planned = ScheduleMapping.toPlannedIntakes(
            scheduleOf(intake(gel to 1.0, bar to 0.5, tablet to 2.0, homemade to 1.0)),
            lines
        ).single()

        assertEquals(
            listOf(IntakePortion(1, 1.0), IntakePortion(2, 0.5), IntakePortion(5, 2.0)),
            Stock.decode(planned.intake.portionsJson)
        )
    }

    @Test
    fun `an intake without library product has no portions`() {
        val planned = ScheduleMapping.toPlannedIntakes(scheduleOf(intake(homemade to 1.0)), lines).single()
        assertNull(planned.intake.portionsJson)
    }

    @Test
    fun `portions survive reading the saved schedule back and saving it again`() {
        val schedule =
            (IntakeScheduler().schedule(listOf(gel.line, bar.line), 120.0, emptyMap(), 20.0) as EngineResult.Success)
                .value
        val items = listOf(
            SessionItemEntity(11, 1, 1, gel.snapshot.toJson(), gel.quantity),
            SessionItemEntity(12, 1, 2, bar.snapshot.toJson(), bar.quantity)
        )
        val first = ScheduleMapping.toPlannedIntakes(schedule, lines)
        val rows = first.mapIndexed { i, p ->
            p.intake.copy(id = i + 1L, sessionId = 1, sessionItemId = p.itemIndex?.let { items[it].id })
        }
        val (read, restored) = ScheduleMapping.fromSaved(rows, items, 120.0, 20.0, emptyMap(), ScheduleParameters())

        val again = ScheduleMapping.toPlannedIntakes(read, lines, restored)

        assertEquals(first.map { it.intake.portionsJson }, again.map { it.intake.portionsJson })
        // Tous les gels et la barre du plan sont répartis dans les prises.
        val total = again.flatMap { Stock.decode(it.intake.portionsJson) }.groupBy { it.productId }
            .mapValues { (_, parts) -> parts.sumOf { it.quantity } }
        assertEquals(mapOf(1L to 4.0, 2L to 1.0), total)
    }

    @Test
    fun `a restored intake split or merged by the engine keeps its products, in proportion`() {
        val restored = mapOf(
            "r1" to RestoredIntake(
                key = "p1",
                kind = IntakeKind.BOTH,
                label = "Gel + Barre",
                portions = listOf(StoredPortion(1, 1.0), StoredPortion(2, 0.5))
            )
        )
        val read = PlanItem("r1", null, ProductSnapshot("Gel + Barre", ProductType.OTHER, carbsG = 45.0), 1.0)
        val planned = ScheduleMapping.toPlannedIntakes(
            scheduleOf(intake(read to 0.5, gel to 1.0)),
            lines,
            restored
        ).single()

        assertEquals(
            listOf(IntakePortion(1, 1.5), IntakePortion(2, 0.25)),
            Stock.decode(planned.intake.portionsJson)
        )
    }
}

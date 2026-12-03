package app.fuel.feature.fueling

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.domain.PlanItem
import app.fuel.engine.EngineResult
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.WarningCode
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Conversions de l'échéancier (ticket 014) : état sauvegardé, prises enregistrées, formats d'heure. */
class ScheduleModelTest {
    private val gel = PlanItem("p1", 1L, ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0), 4.0)
    private val drink = PlanItem(
        "p3",
        3L,
        ProductSnapshot("Bidon 500 mL", ProductType.DRINK, carbsG = 30.0, sodiumMg = 200.0, volumeMl = 500.0),
        2.0
    )
    private val lines = listOf(gel, drink)
    private val names = lines.associate { it.key to it.snapshot.name }

    private fun schedule(interval: Double = 20.0): IntakeSchedule =
        (IntakeScheduler().schedule(lines.map { it.line }, 120.0, names, interval) as EngineResult.Success).value

    @Test
    fun `relative and real times`() {
        assertEquals("0:20", ScheduleFormat.relative(20.0))
        assertEquals("1:05", ScheduleFormat.relative(65.0))
        assertEquals("10:00", ScheduleFormat.relative(600.0))
        // Départ 08:30 UTC + 1 h 20.
        val start = 8L * 3_600_000 + 30 * 60_000
        assertEquals("09:50", ScheduleFormat.clock(start, 80.0, ZoneOffset.UTC))
    }

    @Test
    fun `typed times are parsed as minutes from the start`() {
        assertEquals(80, ScheduleFormat.parseMinutes("1:20"))
        assertEquals(80, ScheduleFormat.parseMinutes(" 1h20 "))
        assertEquals(80, ScheduleFormat.parseMinutes("80"))
        assertEquals(5, ScheduleFormat.parseMinutes("0:05"))
        assertNull(ScheduleFormat.parseMinutes("1:75"))
        assertNull(ScheduleFormat.parseMinutes("abc"))
        assertNull(ScheduleFormat.parseMinutes(""))
        assertNull(ScheduleFormat.parseMinutes("-5"))
    }

    @Test
    fun `stored copy round-trips the engine schedule`() {
        val original = IntakeScheduler().move(schedule(), 1, 5.0).let { (it as EngineResult.Success).value }
        assertTrue(WarningCode.INTAKE_IN_NO_CARB_WINDOW in original.warnings)
        assertEquals(original, ScheduleMapping.fromStored(ScheduleMapping.toStored(original)))
    }

    @Test
    fun `planned intakes keep minutes, totals, label, kind and main product`() {
        val schedule = schedule()
        val planned = ScheduleMapping.toPlannedIntakes(schedule, lines)
        assertEquals(schedule.intakes.size, planned.size)
        planned.zip(schedule.intakes).forEach { (p, intake) ->
            assertEquals((intake.atMinutes * 60).toInt(), p.intake.plannedOffsetSec)
            assertEquals(IntakeStatus.PENDING, p.intake.status)
            assertEquals(intake.label, p.intake.label)
            assertTrue(p.intake.label.length <= ScheduledIntakeEntity.LABEL_MAX_LENGTH)
            assertEquals(intake.carbsGrams, p.intake.carbsG, 1e-9)
            assertEquals(intake.waterMl, p.intake.waterMl, 1e-9)
            assertEquals(intake.sodiumMg, p.intake.sodiumMg, 1e-9)
        }
        // Gel + boisson à la même minute : prise mixte rattachée au produit le plus glucidique de la prise.
        val mixed = schedule.intakes.first { it.portions.size == 2 }
        val mixedPlanned = planned[schedule.intakes.indexOf(mixed)]
        assertEquals(IntakeKind.BOTH, mixedPlanned.intake.kind)
        val main = mixed.portions.maxBy { it.item.carbsGrams * it.quantity }.item.id
        assertEquals(lines.indexOfFirst { it.key == main }, mixedPlanned.itemIndex)
        val drinkOnly = schedule.intakes.firstOrNull { it.portions.all { p -> p.item.isDrink } }
        drinkOnly?.let { assertEquals(IntakeKind.DRINK, ScheduleMapping.kindOf(it)) }
    }

    @Test
    fun `saved intakes are read back with their labels and engine warnings`() {
        val schedule = schedule()
        val items = listOf(
            SessionItemEntity(
                id = 11,
                sessionId = 1,
                productId = 1,
                productSnapshotJson = gel.snapshot.toJson(),
                quantity = 4.0
            ),
            SessionItemEntity(
                id = 12,
                sessionId = 1,
                productId = 3,
                productSnapshotJson = drink.snapshot.toJson(),
                quantity = 2.0
            )
        )
        val rows = ScheduleMapping.toPlannedIntakes(schedule, lines).mapIndexed { i, p ->
            p.intake.copy(id = i + 1L, sessionId = 1, sessionItemId = p.itemIndex?.let { items[it].id })
        }
        val (read, restored) =
            ScheduleMapping.fromSaved(rows.reversed(), items, 120.0, 20.0, names, ScheduleParameters())
        assertEquals(schedule.intakes.map { it.atMinutes }, read.intakes.map { it.atMinutes })
        assertEquals(schedule.intakes.map { it.label }, read.intakes.map { it.label })
        assertEquals(schedule.carbsGrams, read.carbsGrams, 1e-9)
        assertEquals(schedule.waterMl, read.waterMl, 1e-9)
        // Le moteur recalcule fusion et totaux ; les libellés enregistrés sont rétablis (pas de « 250 mL » en double).
        val rebuilt = (IntakeScheduler().remove(read, 1) as EngineResult.Success).value
        val fixed = ScheduleMapping.restoreLabels(rebuilt, restored)
        assertEquals(schedule.intakes.drop(1).map { it.label }, fixed.intakes.map { it.label })
        // Les prises rechargées gardent leur produit principal et leur nature à l'enregistrement suivant.
        val again = ScheduleMapping.toPlannedIntakes(read, lines, restored)
        assertEquals(
            ScheduleMapping.toPlannedIntakes(schedule, lines).map { it.itemIndex to it.intake.kind },
            again.map { it.itemIndex to it.intake.kind }
        )
    }

    @Test
    fun `interval of a saved schedule is inferred from its minutes`() {
        fun row(sec: Int, status: IntakeStatus = IntakeStatus.PENDING) = ScheduledIntakeEntity(
            sessionId = 1,
            plannedOffsetSec = sec,
            kind = IntakeKind.EAT,
            label = "Gel",
            carbsG = 25.0,
            waterMl = 0.0,
            sodiumMg = 0.0,
            status = status
        )
        val p = ScheduleParameters()
        assertEquals(20, ScheduleMapping.inferInterval(listOf(row(1200), row(2400), row(3600)), p))
        assertEquals(30, ScheduleMapping.inferInterval(listOf(row(1800), row(5400)), p))
        // Une prise déplacée à la main (0:05) ne change pas l’intervalle retrouvé.
        assertEquals(20, ScheduleMapping.inferInterval(listOf(row(300), row(3600), row(4800), row(6000)), p))
        // Aucun intervalle de 5 min ou plus ne divise la majorité des prises.
        assertNull(ScheduleMapping.inferInterval(listOf(row(1200), row(1380)), p))
        assertNull(ScheduleMapping.inferInterval(emptyList(), p))
        assertNull(ScheduleMapping.inferInterval(listOf(row(1200, IntakeStatus.TAKEN)), p))
    }
}

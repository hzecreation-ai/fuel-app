package app.fuel.feature.fueling

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.UserProfile
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.PlanItem
import app.fuel.domain.SessionForm
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonPreset
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.engine.multisport.MultisportResult
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 085-d3 (revue de l'architecte du 085-d § 6, maquette 085 § 4) : règles pures des horaires d'un triathlon —
 * place des segments, bornes lues dans les réglages **du segment** rendus par le moteur (jamais `scheduleFor(CYCLING)`),
 * prises décalées du début du segment avec `segmentPosition`, frise de toute la séance et bandes.
 */
class TriathlonScheduleModelTest {
    private val host = SessionForm(sport = Sport.CYCLING, startTimeText = "08:00")

    private fun result(preset: TriathlonPreset = TriathlonPreset.STANDARD): MultisportResult {
        val request = TriathlonForm().withFormat(preset, hasFtp = false).toRequest(host, UserProfile())!!
        return (MultisportCalculator().calculate(request) as MultisportOutcome.Success).calculation.result
    }

    private fun gel(id: Long) = PlanItem(
        key = "p$id",
        productId = id,
        snapshot = ProductSnapshot(name = "Gel $id", type = ProductType.GEL, carbsG = 25.0),
        quantity = 2.0
    )

    private fun scheduled(span: LegSpan, parameters: ScheduleParameters, lines: List<PlanItem>): LegScheduleState {
        val schedule = IntakeScheduler(parameters).schedule(
            lines = lines.map { it.line },
            durationMinutes = span.durationMinutes,
            names = lines.associate { it.key to it.snapshot.name },
            intervalMinutes = 20.0
        ) as EngineResult.Success<IntakeSchedule>
        return LegScheduleState(span = span, scheduleParameters = parameters, lines = lines, schedule = schedule.value)
    }

    @Test
    fun `segments follow each other, transitions included, up to the total duration`() {
        val result = result()
        val spans = TriathlonScheduleModel.spans(result)

        assertEquals(MultisportLeg.entries, spans.map { it.leg })
        assertEquals(0.0, spans.first().startMinutes, 0.0)
        spans.zipWithNext().forEach { (a, b) -> assertEquals(a.endMinutes, b.startMinutes, 1e-9) }
        assertEquals(result.t1Minutes, spans[1].durationMinutes, 0.0)
        assertEquals(result.bike.result.durationMinutes, spans[2].durationMinutes, 0.0)
        assertEquals(result.totalDurationMinutes, spans.last().endMinutes, 1e-9)
    }

    @Test
    fun `bike bounds come from the bike segment settings, not from scheduleFor(CYCLING)`() {
        val result = result()
        val bike = TriathlonScheduleModel.spans(result)[2]
        val bounds = TriathlonScheduleModel.bounds(bike, result.bike.schedule)

        // Vélo du triathlon : premiers glucides à 15 min, une prise possible jusqu'à la fin du vélo.
        assertEquals(bike.startMinutes + 15.0, bounds.start, 1e-9)
        assertEquals(bike.endMinutes, bounds.endInclusive, 1e-9)
        // Le vélo seul (10 / 15) donnerait d'autres bornes : l'écran ne doit jamais les lire.
        val single = TriathlonScheduleModel.bounds(bike, EngineParameters.DEFAULT.scheduleFor(Sport.CYCLING))
        assertNotEquals(bounds, single)
        assertEquals(bike.startMinutes + 10.0, single.start, 1e-9)
    }

    @Test
    fun `run bounds - nothing in the first 10 nor the last 15 minutes of the run`() {
        val result = result()
        val run = TriathlonScheduleModel.spans(result)[4]
        val bounds = TriathlonScheduleModel.bounds(run, result.run.schedule)
        assertEquals(run.startMinutes + 10.0, bounds.start, 1e-9)
        assertEquals(run.endMinutes - 15.0, bounds.endInclusive, 1e-9)

        val leg = LegScheduleState(span = run, scheduleParameters = result.run.schedule)
        assertTrue(TriathlonScheduleModel.inBounds(run.startMinutes + 10.0, leg))
        assertFalse(TriathlonScheduleModel.inBounds(run.startMinutes + 9.0, leg))
        assertFalse(TriathlonScheduleModel.inBounds(run.endMinutes - 14.0, leg))
        // Un segment « rien pendant » n'accepte aucune prise.
        assertFalse(TriathlonScheduleModel.inBounds(run.startMinutes + 20.0, LegScheduleState(span = run)))
    }

    @Test
    fun `intakes are shifted from the segment start, with their segment and their product`() {
        val result = result()
        val spans = TriathlonScheduleModel.spans(result)
        val bike = scheduled(spans[2], result.bike.schedule, listOf(gel(1)))
        val run = scheduled(spans[4], result.run.schedule, listOf(gel(2)))

        val (items, intakes) = TriathlonScheduleModel.toPlanned(listOf(bike, run))

        assertEquals(listOf(2, 4), items.map { it.segmentPosition })
        val bikeIntakes = intakes.filter { it.intake.segmentPosition == 2 }
        val runIntakes = intakes.filter { it.intake.segmentPosition == 4 }
        assertEquals(bike.schedule!!.intakes.size, bikeIntakes.size)
        assertEquals(run.schedule!!.intakes.size, runIntakes.size)
        assertEquals(
            bike.schedule!!.intakes.map { ((spans[2].startMinutes + it.atMinutes) * 60).toInt() },
            bikeIntakes.map { it.intake.plannedOffsetSec }
        )
        assertEquals(
            run.schedule!!.intakes.map { ((spans[4].startMinutes + it.atMinutes) * 60).toInt() },
            runIntakes.map { it.intake.plannedOffsetSec }
        )
        // Lien vers le produit : index dans la liste de tous les produits (vélo puis course).
        assertTrue(bikeIntakes.all { it.itemIndex == 0 })
        assertTrue(runIntakes.all { it.itemIndex == 1 })
        // Toutes les prises dans les bornes de leur segment.
        bikeIntakes.forEach { assertTrue(TriathlonScheduleModel.inBounds(it.intake.plannedOffsetSec / 60.0, bike)) }
        runIntakes.forEach { assertTrue(TriathlonScheduleModel.inBounds(it.intake.plannedOffsetSec / 60.0, run)) }
    }

    @Test
    fun `the whole session schedule sums the segments, in time order, and maps back to its segment`() {
        val result = result()
        val spans = TriathlonScheduleModel.spans(result)
        val bike = scheduled(spans[2], result.bike.schedule, listOf(gel(1)))
        val run = scheduled(spans[4], result.run.schedule, listOf(gel(1)))
        val legs = listOf(LegScheduleState(span = spans[0]), bike, run)

        val combined = TriathlonScheduleModel.combined(legs, spans.last().endMinutes)!!

        val count = bike.schedule!!.intakes.size + run.schedule!!.intakes.size
        assertEquals(count, combined.schedule.intakes.size)
        assertEquals((1..count).toList(), combined.schedule.intakes.map { it.index })
        val times = combined.schedule.intakes.map { it.atMinutes }
        assertEquals(times.sorted(), times)
        assertEquals(spans.last().endMinutes, combined.schedule.durationMinutes, 0.0)
        val first = combined.origin.getValue(1)
        assertEquals(MultisportLeg.BIKE to bike.schedule!!.intakes.first().index, first)
        val last = combined.origin.getValue(count)
        assertEquals(MultisportLeg.RUN, last.first)
        // Même produit sur les deux segments : clés distinctes dans la frise.
        val keys = combined.schedule.intakes.flatMap { intake -> intake.portions.map { it.item.id } }.toSet()
        assertEquals(setOf("BIKE:p1", "RUN:p1"), keys)
        assertNull(TriathlonScheduleModel.combined(listOf(LegScheduleState(span = spans[0])), 60.0))
    }

    @Test
    fun `bands carry their short name only from 40 dp`() {
        val spans = TriathlonScheduleModel.spans(result())
        // 1 dp par minute : T1 (4 min) et T2 (2 min) trop étroites, les autres étiquetées.
        val bands = TriathlonScheduleModel.bands(spans, setOf(MultisportLeg.SWIM, MultisportLeg.T1, MultisportLeg.T2)) {
            it.toFloat()
        }
        assertEquals(5, bands.size)
        bands.forEach { band ->
            assertEquals(band.endXDp - band.startXDp >= TriathlonScheduleModel.BAND_LABEL_MIN_DP, band.labeled)
        }
        assertFalse(bands[1].labeled)
        assertFalse(bands[3].labeled)
        assertTrue(bands[2].labeled)
        assertTrue(bands[0].nothingDuring)
        assertFalse(bands[2].nothingDuring)
    }

    @Test
    fun `saved intakes are read back in segment time, by segment`() {
        val spans = TriathlonScheduleModel.spans(result())
        val bike = spans[2]
        val run = spans[4]
        fun row(id: Long, minutes: Double, position: Int?) = ScheduledIntakeEntity(
            id = id,
            sessionId = 1,
            plannedOffsetSec = (minutes * 60).toInt(),
            kind = IntakeKind.EAT,
            label = "Gel",
            carbsG = 25.0,
            waterMl = 0.0,
            sodiumMg = 0.0,
            segmentPosition = position
        )
        val rows = listOf(
            row(1, bike.startMinutes + 20.0, 2),
            row(2, run.startMinutes + 20.0, 4),
            // Sans segment (ne devrait pas exister) : rangée d'après son heure.
            row(3, run.startMinutes + 30.0, null)
        )

        val bikeRows = TriathlonScheduleModel.rowsOf(rows, bike, spans)
        val runRows = TriathlonScheduleModel.rowsOf(rows, run, spans)

        assertEquals(listOf(1L), bikeRows.map { it.id })
        assertEquals(20 * 60, bikeRows.single().plannedOffsetSec)
        assertEquals(listOf(2L, 3L), runRows.map { it.id })
        assertEquals(listOf(20 * 60, 30 * 60), runRows.map { it.plannedOffsetSec })
    }
}

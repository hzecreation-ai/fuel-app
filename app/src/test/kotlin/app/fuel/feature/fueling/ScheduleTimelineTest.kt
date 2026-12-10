package app.fuel.feature.fueling

import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.ScheduledIntake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Placement et regroupement des prises sur la frise (ticket 030) : fonction pure, sans Compose. */
class ScheduleTimelineTest {
    private val geometry = TimelineGeometry()
    private val minSpacing = geometry.pointDp + geometry.pointGapDp

    private fun every(interval: Int, from: Int, to: Int): List<TimelineIntake> =
        (from..to step interval).mapIndexed { i, m -> TimelineIntake(i + 1, m.toDouble()) }

    /** Dans chaque rangée, deux points successifs ne se chevauchent pas. */
    private fun assertNoOverlap(layout: TimelineLayout) {
        layout.points.groupBy { it.lane }.values.forEach { lane ->
            lane.zipWithNext().forEach { (a, b) -> assertTrue("$a / $b", b.xDp - a.xDp >= minSpacing - 1e-3f) }
        }
    }

    @Test
    fun `a 3 h ride with intakes every 20 min is scrollable and keeps one point per intake`() {
        val intakes = every(20, 20, 160)
        val layout = ScheduleTimeline.layout(180.0, intakes, availableWidthDp = 379f)

        // 3,2 dp/min au moins : 180 min ⇒ 576 dp + marges, plus large que l'écran ⇒ défilement.
        assertEquals(3.2f, layout.dpPerMinute, 1e-4f)
        assertEquals(geometry.edgeDp + geometry.endDp + 576f, layout.widthDp, 1e-3f)
        assertTrue(layout.widthDp > 379f)
        assertEquals(intakes.size, layout.points.size)
        assertTrue(layout.points.all { !it.grouped && it.lane == 0 })
        // Position proportionnelle au temps.
        layout.points.zip(intakes).forEach { (point, intake) ->
            assertEquals(geometry.edgeDp + intake.atMinutes.toFloat() * 3.2f, point.xDp, 1e-3f)
        }
        assertNoOverlap(layout)
    }

    @Test
    fun `a short session fills the available width`() {
        val layout = ScheduleTimeline.layout(60.0, every(20, 20, 40), availableWidthDp = 400f)
        assertEquals(400f, layout.widthDp, 1e-3f)
        assertTrue(layout.dpPerMinute > geometry.minDpPerMinute)
    }

    @Test
    fun `intakes at 0 00 and at the end stay whole inside the timeline`() {
        val layout = ScheduleTimeline.layout(
            120.0,
            listOf(TimelineIntake(1, 0.0), TimelineIntake(2, 60.0), TimelineIntake(3, 120.0)),
            availableWidthDp = 379f
        )
        val first = layout.points.first()
        val last = layout.points.last()
        assertEquals(geometry.edgeDp, first.xDp, 1e-3f)
        assertTrue(first.xDp - geometry.pointDp / 2 >= 0f)
        // À droite, place aussi pour la pastille « +N » du dernier point (revue 030).
        assertTrue(last.xDp + geometry.pointDp / 2 + geometry.chipRoomDp <= layout.widthDp)
        assertEquals(120.0, last.atMinutes, 1e-9)
        // Graduations : 0:00 et l'arrivée sont toujours présentes.
        assertEquals(0.0, layout.ticks.first().minutes, 1e-9)
        assertTrue(layout.ticks.last().end)
        assertEquals(120.0, layout.ticks.last().minutes, 1e-9)
    }

    @Test
    fun `an intake moved outside the session is clamped to its bounds`() {
        val layout = ScheduleTimeline.layout(
            90.0,
            listOf(TimelineIntake(1, -5.0), TimelineIntake(2, 200.0), TimelineIntake(3, Double.NaN)),
            379f
        )
        assertEquals(listOf(0.0, 90.0), layout.points.map { it.atMinutes })
        assertEquals(layout.xOf(90.0, geometry.edgeDp), layout.points.last().xDp, 1e-3f)
    }

    @Test
    fun `close intakes are staggered on the second lane, then grouped`() {
        // 0:40, 0:41 et 0:42 : à 3,2 dp/min, 3 dp d'écart seulement.
        val intakes = listOf(
            TimelineIntake(1, 40.0),
            TimelineIntake(2, 41.0),
            TimelineIntake(3, 42.0),
            TimelineIntake(4, 80.0)
        )
        val layout = ScheduleTimeline.layout(180.0, intakes, 379f)

        assertEquals(3, layout.points.size)
        val (a, b, c) = layout.points
        assertEquals(listOf(1), a.intakeIndices)
        assertEquals(0, a.lane)
        // 0:41 décalée sur la 2e rangée ; 0:42 n'a plus de rangée libre : regroupée avec le point le plus proche.
        assertEquals(listOf(2, 3), b.intakeIndices)
        assertTrue(b.grouped)
        assertEquals(1, b.lane)
        assertEquals(listOf(4), c.intakeIndices)
        assertEquals(0, c.lane)
        // Chaque prise est dans exactement un point.
        assertEquals(intakes.map { it.index }.sorted(), layout.points.flatMap { it.intakeIndices }.sorted())
        assertNoOverlap(layout)
    }

    @Test
    fun `intakes are placed in time order whatever their input order`() {
        val layout = ScheduleTimeline.layout(
            120.0,
            listOf(TimelineIntake(2, 80.0), TimelineIntake(1, 20.0)),
            379f
        )
        assertEquals(listOf(listOf(1), listOf(2)), layout.points.map { it.intakeIndices })
    }

    @Test
    fun `a very long session is compressed to the maximum width without losing nor overlapping intakes`() {
        val intakes = every(20, 20, 2_860) // 48 h, prises toutes les 20 min
        val layout = ScheduleTimeline.layout(2_880.0, intakes, 379f)

        assertEquals(geometry.maxWidthDp, layout.widthDp, 1e-2f)
        assertTrue(layout.dpPerMinute < geometry.minDpPerMinute)
        assertEquals(intakes.map { it.index }, layout.points.flatMap { it.intakeIndices }.sorted())
        // 20 min ≈ 33 dp < 52 dp : les prises alternent entre les deux rangées, sans regroupement.
        assertTrue(layout.points.none { it.grouped })
        assertTrue(layout.points.any { it.lane == 1 })
        assertNoOverlap(layout)
        // Graduations espacées d'au moins 64 dp.
        layout.ticks.zipWithNext().forEach { (a, b) -> assertTrue(b.xDp - a.xDp >= geometry.minTickSpacingDp - 1e-3f) }
    }

    @Test
    fun `tick step is the finest one leaving room for the labels`() {
        // 3,2 dp/min : 20 min = 64 dp.
        assertEquals(20, ScheduleTimeline.layout(180.0, emptyList(), 379f).tickStepMinutes)
        // Séance d'une heure étalée sur 400 dp : ~ 5,7 dp/min ⇒ 10 min = 57 dp, trop serré ; 15 min = 86 dp.
        assertEquals(15, ScheduleTimeline.layout(60.0, emptyList(), 400f).tickStepMinutes)
    }

    @Test
    fun `a tick too close to the end is dropped, the end is kept`() {
        // 2 h 10 à 3,2 dp/min, pas de 20 min : 2:00 n'est qu'à 32 dp de l'arrivée.
        val layout = ScheduleTimeline.layout(130.0, emptyList(), 379f)
        val minutes = layout.ticks.map { it.minutes }
        assertEquals(listOf(0.0, 20.0, 40.0, 60.0, 80.0, 100.0, 130.0), minutes)
        assertEquals(listOf(130.0), layout.ticks.filter { it.end }.map { it.minutes })
    }

    @Test
    fun `a session shorter than one tick step keeps 0 00 and the end`() {
        val layout = ScheduleTimeline.layout(10.0, emptyList(), 100f)
        assertEquals(listOf(0.0, 10.0), layout.ticks.map { it.minutes })
    }

    @Test
    fun `hydration markers are placed in time and attached to nearby intakes`() {
        val intakes = every(20, 20, 160)
        val layout = ScheduleTimeline.layout(180.0, intakes, 379f, markers = listOf(61.5, 120.0, 180.0))
        assertEquals(listOf(0, 1, 2), layout.markers.map { it.index })
        assertEquals(layout.xOf(61.5, geometry.edgeDp), layout.markers[0].xDp, 1e-3f)

        val at60 = layout.points.first { 3 in it.intakeIndices }
        val at80 = layout.points.first { 4 in it.intakeIndices }
        assertEquals(listOf(0), ScheduleTimeline.markersNear(at60, intakes, layout.markers, 3.0).map { it.index })
        assertTrue(ScheduleTimeline.markersNear(at80, intakes, layout.markers, 3.0).isEmpty())
    }

    @Test
    fun `invalid duration does not break the layout`() {
        val layout = ScheduleTimeline.layout(Double.NaN, listOf(TimelineIntake(1, 0.0)), 379f)
        assertEquals(1, layout.points.size)
        assertTrue(layout.widthDp.isFinite())
    }

    private fun line(id: String, carbs: Double, quantity: Double, water: Double = 0.0) =
        PlanLine(FuelItem(id, carbs, 0.0, water), quantity)

    @Test
    fun `intake products put the main product first and sum quantities`() {
        val intake = ScheduledIntake(
            1,
            40.0,
            listOf(line("p2", 10.0, 1.0), line("p1", 25.0, 2.0), line("p2", 10.0, 1.0)),
            "",
            70.0,
            0.0,
            0.0
        )
        assertEquals(
            listOf(IntakeProduct("p1", 2.0), IntakeProduct("p2", 2.0)),
            intakeProducts(intake, emptyMap())
        )
    }

    @Test
    fun `a restored intake is attached to its saved main product, quantity unknown`() {
        val intake = ScheduledIntake(1, 40.0, listOf(line("r1", 25.0, 1.0)), "Gel", 25.0, 0.0, 0.0)
        assertEquals(listOf(IntakeProduct("p7", null)), intakeProducts(intake, mapOf("r1" to "p7")))
        // Produit principal inconnu (supprimé du plan) : aucune icône de produit.
        assertTrue(intakeProducts(intake, mapOf("r1" to null)).isEmpty())
    }

    @Test
    fun `the timeline is offered up to 130 percent font scale, the list replaces it beyond (ticket 070, CA4)`() {
        listOf(0.85f, 1f, 1.15f, 1.3f).forEach { scale ->
            assertTrue("$scale", ScheduleViewRules.timelineAvailable(scale))
            assertEquals(ScheduleView.TIMELINE, ScheduleViewRules.shownView(ScheduleView.TIMELINE, scale))
        }
        listOf(1.31f, 1.5f, 2f).forEach { scale ->
            assertFalse("$scale", ScheduleViewRules.timelineAvailable(scale))
            assertEquals(ScheduleView.LIST, ScheduleViewRules.shownView(ScheduleView.TIMELINE, scale))
        }
        // La liste choisie reste la liste, quelle que soit la police.
        listOf(1f, 2f).forEach { assertEquals(ScheduleView.LIST, ScheduleViewRules.shownView(ScheduleView.LIST, it)) }
    }

    @Test
    fun `only plain water drinks are told as water (BUG-131)`() {
        fun drink(carbs: Double, sodium: Double, ml: Double = 500.0) = PlanLine(FuelItem("d", carbs, sodium, ml), 2.0)
        // Eau plate : 0 g, sodium ≤ 50 mg/L (eau minérale peu salée comprise).
        assertTrue(ScheduleTimeline.drinkIsPlainWater(listOf(drink(0.0, 0.0))))
        assertTrue(ScheduleTimeline.drinkIsPlainWater(listOf(drink(0.0, 25.0))))
        // Boisson sucrée, eau salée, ou mélange eau + boisson : pas « Eau ».
        assertFalse(ScheduleTimeline.drinkIsPlainWater(listOf(drink(30.0, 250.0))))
        assertFalse(ScheduleTimeline.drinkIsPlainWater(listOf(drink(0.0, 26.0))))
        assertFalse(ScheduleTimeline.drinkIsPlainWater(listOf(drink(0.0, 0.0), drink(30.0, 0.0))))
        assertFalse(ScheduleTimeline.drinkIsPlainWater(emptyList()))
    }
}

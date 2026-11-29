package app.fuel.feature.fueling

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recette QA du ticket 030 : cas limites du placement de la frise (fonction pure). */
class ScheduleTimelineLayoutQaTest {
    private val geometry = TimelineGeometry()
    private val minSpacing = geometry.pointDp + geometry.pointGapDp
    private val half = geometry.pointDp / 2f

    /** Chaque prise est dans exactement un point ; rangées sans chevauchement ; points entiers dans la frise. */
    private fun assertConsistent(layout: TimelineLayout, intakes: List<TimelineIntake>) {
        val all = layout.points.flatMap { it.intakeIndices }
        assertEquals(intakes.map { it.index }.sorted(), all.sorted())
        layout.points.groupBy { it.lane }.values.forEach { lane ->
            lane.zipWithNext().forEach { (a, b) -> assertTrue("$a / $b", b.xDp - a.xDp >= minSpacing - 1e-3f) }
        }
        layout.points.forEach { p ->
            assertTrue("$p", p.xDp - half >= 0f && p.xDp + half <= layout.widthDp + 1e-3f)
            assertTrue(p.lane in 0 until geometry.lanes)
        }
    }

    @Test
    fun `a 6 h 30 ride with intakes every 20 min plus close salt tablets scrolls without overlap`() {
        val regular = (20..380 step 20).map { it.toDouble() }
        val salts = listOf(61.0, 122.0, 183.0, 244.0) // 1 à 3 min après une prise : 3,2 à 9,6 dp
        val intakes = (regular + salts).sorted().mapIndexed { i, m -> TimelineIntake(i + 1, m) }
        val layout = ScheduleTimeline.layout(390.0, intakes, availableWidthDp = 379f)

        assertEquals(3.2f, layout.dpPerMinute, 1e-4f)
        assertTrue("défilante : ${layout.widthDp}", layout.widthDp > 1_200f)
        assertConsistent(layout, intakes)
        // Les pastilles rapprochées passent sur la rangée du haut, sans regroupement.
        assertEquals(intakes.size, layout.points.size)
        assertEquals(salts.size, layout.points.count { it.lane == 1 })
        // Graduation de l'arrivée 6:30, pas de 20 min (64 dp).
        assertEquals(20, layout.tickStepMinutes)
        assertTrue(layout.ticks.last().end && layout.ticks.last().minutes == 390.0)
    }

    @Test
    fun `a 10 h session with an intake every 5 min groups intakes but loses none`() {
        val intakes = (0..600 step 5).mapIndexed { i, m -> TimelineIntake(i + 1, m.toDouble()) }
        val layout = ScheduleTimeline.layout(600.0, intakes, availableWidthDp = 379f)
        assertConsistent(layout, intakes)
        assertTrue(layout.points.any { it.grouped })
        // Points dans l'ordre du temps, chaque point commençant par sa prise la plus tôt.
        layout.points.forEach { p ->
            val times = p.intakeIndices.map { i -> intakes.first { it.index == i }.atMinutes }
            assertEquals(times.first(), p.atMinutes, 1e-9)
            assertEquals(times.sorted(), times)
        }
    }

    @Test
    fun `intakes at 0 00 and at the finish, each with a close neighbour, stay whole`() {
        val intakes = listOf(0.0, 1.0, 179.0, 180.0).mapIndexed { i, m -> TimelineIntake(i + 1, m) }
        val layout = ScheduleTimeline.layout(180.0, intakes, availableWidthDp = 379f)
        assertConsistent(layout, intakes)
        assertEquals(geometry.edgeDp, layout.points.first().xDp, 1e-3f)
        // Marge droite = point entier + place de la pastille « +N » (revue 030, point 4).
        assertEquals(layout.widthDp - geometry.endDp, layout.points.maxOf { it.xDp }, 1e-3f)
        assertTrue(layout.ticks.first().minutes == 0.0 && layout.ticks.last().end)
    }

    @Test
    fun `real clock wraps past midnight for a 23 30 departure`() {
        val zone = ZoneId.of("Europe/Paris")
        val start = LocalDateTime.of(2026, 11, 30, 23, 30).atZone(zone).toInstant().toEpochMilli()
        assertEquals("23:30", ScheduleFormat.clock(start, 0.0, zone))
        assertEquals("00:10", ScheduleFormat.clock(start, 40.0, zone))
        assertEquals("02:30", ScheduleFormat.clock(start, 180.0, zone))
        assertEquals("05:30", ScheduleFormat.clock(start, 360.0, zone))
    }

    @Test
    fun `no intake and no marker yields an empty but valid timeline`() {
        val layout = ScheduleTimeline.layout(60.0, emptyList(), availableWidthDp = 379f)
        assertTrue(layout.points.isEmpty() && layout.markers.isEmpty())
        assertTrue(layout.ticks.size >= 2)
        val nan = ScheduleTimeline.layout(60.0, listOf(TimelineIntake(1, Double.NaN)), availableWidthDp = 379f)
        assertTrue(nan.points.isEmpty())
    }
}

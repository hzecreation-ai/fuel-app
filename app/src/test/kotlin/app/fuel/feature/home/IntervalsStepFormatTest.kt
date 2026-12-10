package app.fuel.feature.home

import app.fuel.network.intervals.StepKind
import app.fuel.network.intervals.StepTarget
import app.fuel.network.intervals.TargetKind
import app.fuel.network.intervals.WorkoutStep
import org.junit.Assert.assertEquals
import org.junit.Test

/** Ticket 082 : textes des étapes du détail d'une séance Intervals.icu (espace insécable entre nombre et unité). */
class IntervalsStepFormatTest {
    private fun nb(text: String) = text.replace(' ', ' ')

    @Test
    fun `durations in seconds, minutes and hours`() {
        assertEquals(nb("15 s"), IntervalsStepFormat.duration(15.0))
        assertEquals(nb("3 min"), IntervalsStepFormat.duration(180.0))
        assertEquals(nb("3 min 45 s"), IntervalsStepFormat.duration(225.0))
        assertEquals(nb("1 h"), IntervalsStepFormat.duration(3600.0))
        assertEquals(nb("1 h 05"), IntervalsStepFormat.duration(3900.0))
    }

    @Test
    fun `distances in metres then kilometres`() {
        assertEquals(nb("400 m"), IntervalsStepFormat.distance(400.0))
        assertEquals(nb("1,5 km"), IntervalsStepFormat.distance(1500.0))
    }

    @Test
    fun `targets keep the unit written in Intervals_icu`() {
        fun t(units: String, start: Double, end: Double = start) =
            IntervalsStepFormat.target(StepTarget(TargetKind.POWER, start, end, units))
        assertEquals(nb("106 %"), t("%ftp", 106.0))
        assertEquals("50 → 75 %", t("%ftp", 50.0, 75.0))
        assertEquals(nb("250 W"), t("w", 250.0))
        assertEquals("Z2", t("power_zone", 2.0))
        assertEquals("Z2 → Z3", t("power_zone", 2.0, 3.0))
        assertEquals("85 % FC seuil", t("%lthr", 85.0))
        assertEquals("85 % FC max", t("%hr", 85.0))
        assertEquals("Z2 FC", t("hr_zone", 2.0))
        assertEquals("90 % allure", t("%pace", 90.0))
        assertEquals("Z3 allure", t("pace_zone", 3.0))
        assertEquals("72,5 %", t("%ftp", 72.5))
    }

    @Test
    fun `step value joins amount and intensity`() {
        val ramp = WorkoutStep.Single(
            null,
            StepKind.WARMUP,
            900.0,
            null,
            StepTarget(TargetKind.POWER, 50.0, 75.0, "%ftp"),
            ramp = true,
            freeride = false,
            percent = 62.5
        )
        assertEquals("15 min · 50 → 75 %", IntervalsStepFormat.value(ramp))
        val free = ramp.copy(durationSec = 300.0, target = null, freeride = true)
        assertEquals("5 min · libre", IntervalsStepFormat.value(free))
        val distance = ramp.copy(durationSec = null, distanceMeters = 400.0, target = null)
        assertEquals(nb("400 m"), IntervalsStepFormat.value(distance))
    }
}

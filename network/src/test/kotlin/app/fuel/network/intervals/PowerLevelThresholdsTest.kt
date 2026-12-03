package app.fuel.network.intervals

import app.fuel.engine.HydrationParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Ticket 098 : seuils IF → niveau ressenti d'une séance importée d'Intervals.icu. Sport à puissance (vélo) : < 0,60
 * très facile, < 0,75 facile, < 0,85 tempo, < 0,95 seuil, sinon course (décision du porteur du 03/12/2026). Autres
 * sports et sport inconnu : seuils inchangés (< 0,65 / 0,80 / 0,90 / 1,00).
 */
class PowerLevelThresholdsTest {
    private val powerSports = Sport.entries.filter { it.supportsPower }
    private val otherSports = Sport.entries.filterNot { it.supportsPower }

    @Test
    fun `power sport thresholds at the bounds (CA1)`() {
        val expected = listOf(
            0.59 to IntensityLevel.VERY_EASY,
            0.60 to IntensityLevel.EASY,
            0.74 to IntensityLevel.EASY,
            0.75 to IntensityLevel.TEMPO,
            0.84 to IntensityLevel.TEMPO,
            0.85 to IntensityLevel.THRESHOLD,
            0.94 to IntensityLevel.THRESHOLD,
            0.95 to IntensityLevel.RACE,
            1.05 to IntensityLevel.RACE
        )
        assertEquals(listOf(Sport.CYCLING), powerSports)
        for (sport in powerSports) {
            for ((intensityFactor, level) in expected) {
                assertEquals("$sport IF $intensityFactor", level, PlannedWorkoutMapper.levelOf(intensityFactor, sport))
            }
        }
    }

    @Test
    fun `other sports and unknown sport keep their thresholds (CA2)`() {
        val expected = listOf(
            0.64 to IntensityLevel.VERY_EASY,
            0.65 to IntensityLevel.EASY,
            0.76 to IntensityLevel.EASY,
            0.79 to IntensityLevel.EASY,
            0.80 to IntensityLevel.TEMPO,
            0.85 to IntensityLevel.TEMPO,
            0.90 to IntensityLevel.THRESHOLD,
            0.99 to IntensityLevel.THRESHOLD,
            1.00 to IntensityLevel.RACE
        )
        for (sport in otherSports + listOf<Sport?>(null)) {
            for ((intensityFactor, level) in expected) {
                assertEquals("$sport IF $intensityFactor", level, PlannedWorkoutMapper.levelOf(intensityFactor, sport))
            }
        }
    }

    @Test
    fun `power thresholds are the midpoints of the hydration intensity table`() {
        // Milieux entre les points d'ancrage IF 0,50 / 0,70 / 0,80 / 0,90 / 1,00 de DEFAULT_INDEX_BY_IF (indices
        // 2 / 3 / 5 / 7 / 8) : si la table de l'eau change, ces seuils sont à revoir (ticket 098).
        val anchors = HydrationParameters.DEFAULT_INDEX_BY_IF.points.map { it.x }.filter { it <= 1.0 }
        val midpoints = anchors.zipWithNext { a, b -> (a + b) / 2 }
        val thresholds = PlannedWorkoutMapper.POWER_LEVEL_THRESHOLDS.map { it.first }
        assertEquals(midpoints.size, thresholds.size)
        midpoints.zip(thresholds).forEach { (midpoint, threshold) -> assertEquals(midpoint, threshold, 1e-9) }
    }

    @Test
    fun `mapped events use the sport thresholds (cycling IF 0,76 is tempo, running IF 0,76 is easy)`() {
        fun level(type: String, percent: Double) = PlannedWorkoutMapper.map(
            EventDto(id = 1, category = "WORKOUT", type = type, movingTime = 3600.0, icuIntensity = percent)
        ).level

        assertEquals(IntensityLevel.TEMPO, level("Ride", 76.0))
        assertEquals(IntensityLevel.TEMPO, level("VirtualRide", 76.0))
        assertEquals(IntensityLevel.EASY, level("Run", 76.0))
        assertEquals(IntensityLevel.TEMPO, level("Run", 85.0))
        assertEquals(IntensityLevel.EASY, level("Ride", 60.0))
        assertEquals(IntensityLevel.VERY_EASY, level("Run", 60.0))
        // IF déduit de la charge (TSS 72 en 1 h ⇒ IF ≈ 0,849) : vélo en tempo, juste sous le seuil 0,85 ; TSS 81 ⇒ IF 0,90, seuil.
        val fromLoad = PlannedWorkoutMapper.map(
            EventDto(id = 2, category = "WORKOUT", type = "Ride", movingTime = 3600.0, icuTrainingLoad = 72.0)
        )
        assertEquals(IntensityLevel.TEMPO, fromLoad.level)
        val fromLoadHigh = PlannedWorkoutMapper.map(
            EventDto(id = 3, category = "WORKOUT", type = "Ride", movingTime = 3600.0, icuTrainingLoad = 81.0)
        )
        assertEquals(IntensityLevel.THRESHOLD, fromLoadHigh.level)
    }
}

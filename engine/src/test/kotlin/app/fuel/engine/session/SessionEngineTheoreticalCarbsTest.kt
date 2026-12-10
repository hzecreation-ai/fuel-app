package app.fuel.engine.session

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Besoin théorique de glucides avant mise à zéro (ticket 085-c, ADR 014 § 2) : `SessionResult.theoreticalCarbs`, simple
 * ajout ; aucune autre sortie ne change (corpus v9 rejoué, voir `GoldenCorpusV9Test` et `GoldenCorpusV10Test`).
 */
class SessionEngineTheoreticalCarbsTest {
    private val engine = SessionEngine(EngineParameters.DEFAULT)

    private fun calc(input: SessionInput): SessionResult = (engine.calculate(input) as EngineResult.Success).value

    private fun swim(minutes: Double, venue: WaterVenue, feedSupport: Boolean, level: IntensityLevel) = SessionInput(
        Sport.SWIMMING,
        SessionIntensity.Perceived.Level(level),
        minutes,
        water = WaterConditions(venue),
        feedSupport = feedSupport
    )

    @Test
    fun `intakes allowed give no theoretical need`() {
        val bike = SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(0.75, ftpWatts = 230.0), 120.0)
        assertNull(calc(bike).theoreticalCarbs)
        assertNull(calc(swim(120.0, WaterVenue.OPEN_WATER, true, IntensityLevel.TEMPO)).theoreticalCarbs)
    }

    @Test
    fun `without intakes the theoretical need is the one of the same swim with intakes, before the per-intake cap`() {
        // 4 h Tempo avec ravitaillement : le plafond par prise ne limite pas (aucun CARBS_LIMITED_BY_INTAKE_SIZE).
        val fed = calc(swim(240.0, WaterVenue.OPEN_WATER, true, IntensityLevel.TEMPO))
        assertFalse(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE in fed.carbs.warnings)
        for (input in listOf(
            swim(240.0, WaterVenue.OPEN_WATER, false, IntensityLevel.TEMPO),
            swim(240.0, WaterVenue.POOL, false, IntensityLevel.TEMPO)
        )) {
            val result = calc(input)
            assertTrue(result.intakesDuring is IntakesDuringEffort.None)
            assertEquals(0.0, result.carbs.values.targetGramsPerHour)
            assertEquals(fed.carbs.values, result.theoreticalCarbs)
        }
    }

    @Test
    fun `the theoretical need keeps the swimming cap and the duration rule`() {
        val race = calc(swim(80.0, WaterVenue.OPEN_WATER, false, IntensityLevel.RACE))
        val theoretical = checkNotNull(race.theoreticalCarbs)
        assertTrue(theoretical.targetGramsPerHour in 0.0..60.0)
        assertEquals(theoretical.targetGramsPerHour * 80.0 / 60.0, theoretical.totalGrams, 1e-9)
        // ≤ 90 min avec ravitaillement : aucune prise (durée), besoin théorique tout de même.
        val short = calc(swim(80.0, WaterVenue.OPEN_WATER, true, IntensityLevel.RACE))
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.DURATION), short.intakesDuring)
        assertEquals(theoretical, short.theoreticalCarbs)
    }
}

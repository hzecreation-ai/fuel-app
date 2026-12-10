package app.fuel.feature.settings

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Ticket 019 : les valeurs citées par « Comment c'est calculé » sont celles du moteur (INF-2 CA1). Ces tests
 * fixent les valeurs par défaut de la version 7 : s'ils cassent, le moteur a changé et la page suit d'elle-même,
 * mais la fiche et les textes doivent être relus.
 */
class MethodFactsTest {
    private val facts = MethodFacts.from()

    @Test
    fun `engine version is the current one`() {
        assertEquals(ENGINE_VERSION, facts.engineVersion)
        assertEquals(10, facts.engineVersion)
    }

    @Test
    fun `cycling facts come from the cycling parameters`() = with(facts.cycling) {
        assertEquals(1.0, kcalPerKj, 0.0)
        assertEquals(4.0, kcalPerGramCarb, 0.0)
        assertEquals(0.50, lowIntensityFactor, 1e-9)
        assertEquals(0.40, lowCarbShare, 1e-9)
        assertEquals(1.05, highIntensityFactor, 1e-9)
        assertEquals(0.88, highCarbShare, 1e-9)
        assertEquals(0.30, replacementAt1h, 1e-9)
        assertEquals(0.60, replacementAt2h, 1e-9)
        assertEquals(0.85, replacementAt4h, 1e-9)
        assertEquals(120.0, softCapGramsPerHour, 0.0)
        // Ticket 097 : plafond selon la durée.
        assertEquals(60.0, shortCapGramsPerHour, 0.0)
        assertEquals(75.0, shortCapUpToMinutes, 1e-9)
        assertEquals(90.0, longCapGramsPerHour, 0.0)
        assertEquals(150.0, longCapFromMinutes, 1e-9)
        assertEquals(120.0, trainedGutCapGramsPerHour, 0.0)
    }

    @Test
    fun `cycling example is computed by the engine and matches the reference case`() {
        val example = requireNotNull(facts.cycling.example)
        assertEquals(210.0, example.ftpWatts, 0.0)
        assertEquals(85.0, example.durationMinutes, 0.0)
        assertEquals(0.70, example.intensityFactor, 0.0)
        // CAL-1 CA2 : ≈ 35 g/h (± 2) et ≈ 50 g (± 3).
        assertEquals(35.0, example.gramsPerHour, 2.0)
        assertEquals(50.0, example.totalGrams, 3.0)
        assertEquals(example.gramsPerHour * 85.0 / 60.0, example.totalGrams, 1e-6)
    }

    @Test
    fun `perceived effort facts are read in the matrix`() = with(facts.perceived) {
        assertEquals(30.0, noIntakeUpToMinutes, 1e-9)
        assertEquals(45.0, tempoAt2hGramsPerHour, 1e-9)
        assertEquals(85.0, raceAt4hGramsPerHour, 1e-9)
        assertEquals(90.0, softCapGramsPerHour, 0.0)
        assertEquals(100.0, elevationMetersPerEffortKm, 0.0)
        assertEquals(8.0, defaultEffortSpeedKmPerHour, 0.0)
    }

    @Test
    fun `hydration facts come from the hydration parameters`() = with(facts.hydration) {
        assertEquals(500.0, lightSweatMlPerHour, 0.0)
        assertEquals(800.0, mediumSweatMlPerHour, 0.0)
        assertEquals(1_200.0, heavySweatMlPerHour, 0.0)
        assertEquals(20.0, referenceTemperatureCelsius, 0.0)
        assertEquals(50.0, referenceHumidityPercent, 0.0)
        assertEquals(20.0, defaultTemperatureCelsius, 0.0)
        assertEquals(50.0, defaultHumidityPercent, 0.0)
        assertEquals(0.02, allowedBodyMassLoss, 0.0)
        assertEquals(0.8, maxReplacementOfSweat, 0.0)
        assertEquals(300.0, minWaterMlPerHour, 0.0)
        assertEquals(1_200.0, maxWaterMlPerHour, 0.0)
        assertEquals(850.0, sweatSodiumMgPerLiter, 0.0)
        assertEquals(200.0, minSodiumMgPerHour, 0.0)
        assertEquals(1_500.0, maxSodiumMgPerHour, 0.0)
    }

    @Test
    fun `proposal facts reflect tickets 028, BUG-042 and BUG-082`() = with(facts.proposal) {
        assertEquals(250.0, drinkStepMl, 0.0)
        assertEquals(60.0, singleTransporterGlucoseLimitGramsPerHour, 0.0)
        assertEquals(2.0, maxSolidsPerHourForDrinkSwap, 0.0)
        assertEquals(120.0, carbsCapGramsPerHour, 0.0)
        assertEquals(1_500.0, sodiumCapMgPerHour, 0.0)
        assertEquals(0.10, inRangeTolerance, 0.0)
        assertEquals(0.20, sodiumLowerTolerance, 0.0)
    }

    @Test
    fun `schedule and recovery facts come from their parameters`() {
        with(facts.schedule) {
            assertEquals(20.0, intervalMinutes, 0.0)
            assertEquals(10.0, noCarbFirstMinutes, 0.0)
            assertEquals(15.0, noCarbLastMinutes, 0.0)
            assertEquals(listOf(10.0, 15.0, 20.0), hydrationRhythmChoicesMinutes)
            assertEquals(10.0, defaultHydrationRhythmMinutes, 0.0)
        }
        with(facts.recovery) {
            assertEquals(24.0, minCarbGrams, 0.0)
            assertEquals(30.0, maxCarbGrams, 0.0)
            assertEquals(15.0, withinMinutes, 0.0)
        }
    }

    @Test
    fun `facts follow other parameters`() {
        val defaults = EngineParameters.DEFAULT
        val custom = defaults.copy(
            cycling = defaults.cycling.copy(softCapGramsPerHour = 100.0),
            composition = defaults.composition.copy(drinkStepMl = 200.0, maxSolidsPerHourForDrinkSwap = 3.0),
            schedule = defaults.schedule.copy(
                defaultIntervalMinutes = 15.0,
                hydrationRhythmChoicesMinutes = listOf(20.0, 10.0),
                defaultHydrationRhythmMinutes = 20.0
            ),
            hydration = defaults.hydration.copy(maxSodiumMgPerHour = 1_200.0),
            recovery = defaults.recovery.copy(maxCarbGrams = 40.0)
        )
        val other = MethodFacts.from(custom, engineVersion = 7)
        assertEquals(7, other.engineVersion)
        assertEquals(100.0, other.cycling.softCapGramsPerHour, 0.0)
        assertEquals(200.0, other.proposal.drinkStepMl, 0.0)
        assertEquals(3.0, other.proposal.maxSolidsPerHourForDrinkSwap, 0.0)
        assertEquals(1_200.0, other.proposal.sodiumCapMgPerHour, 0.0)
        assertEquals(15.0, other.schedule.intervalMinutes, 0.0)
        assertEquals(listOf(10.0, 20.0), other.schedule.hydrationRhythmChoicesMinutes)
        assertEquals(20.0, other.schedule.defaultHydrationRhythmMinutes, 0.0)
        assertEquals(40.0, other.recovery.maxCarbGrams, 0.0)
    }

    @Test
    fun `no cycling example when the parameters refuse the reference session`() {
        val defaults = EngineParameters.DEFAULT
        val strict = defaults.copy(cycling = defaults.cycling.copy(minFtpWatts = 250.0))
        assertNull(MethodFacts.from(strict).cycling.example)
    }

    @Test
    fun `fractions are shown as percentages and choices are joined with or`() {
        assertEquals("80", methodPercent(0.8))
        assertEquals("2", methodPercent(0.02))
        assertEquals("10", methodPercent(0.10))
        assertEquals("", methodChoiceList(emptyList(), "ou"))
        assertEquals("10", methodChoiceList(listOf("10"), "ou"))
        assertEquals("10 ou 20", methodChoiceList(listOf("10", "20"), "ou"))
        assertEquals("10, 15 ou 20", methodChoiceList(listOf("10", "15", "20"), "ou"))
    }
}

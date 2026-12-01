package app.fuel.engine.composition

import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.HydrationResult
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * ENF-9 (ticket 020) : le recalcul des jauges reste sous 100 ms.
 *
 * Cas défavorable : séance de 8 h à 90 g/h avec hydratation (3 jauges), plan de 40 lignes (bien plus qu'un plan réel,
 * qui en compte moins de 10). On mesure après échauffement de la JVM et on garde la **médiane** et le **95e centile**
 * (le pire essai, sensible aux pauses du ramasse-miettes d'un runner chargé, est seulement affiché). Le budget de la
 * médiane est 10 fois plus serré que l'exigence (10 ms), pour couvrir un téléphone plus lent qu'un poste de
 * développement ou qu'un runner de CI.
 */
class GaugeRecalculationPerformanceTest {
    private val composer = PlanComposer()

    private val hydration: HydrationResult = (
        HydrationCalculator().calculate(
            HydrationInput(
                480.0,
                HydrationIntensity.Level(IntensityLevel.TEMPO),
                32.0,
                60.0,
                SweatProfile.HEAVY,
                SweatSaltiness.HIGH,
                75.0
            )
        ) as EngineResult.Success
        ).value

    private val targets = CompositionTargets(durationHours = 8.0, carbsGramsPerHour = 90.0, hydration = hydration)

    /** 40 produits différents : gels, barres, boissons, pastilles de sel. */
    private val items: List<FuelItem> = (0 until 40).map { i ->
        when (i % 4) {
            0 -> FuelItem("gel$i", carbsGrams = 20.0 + i, sodiumMg = 50.0, fructoseRatio = 0.8)
            1 -> FuelItem("bar$i", carbsGrams = 30.0 + i, sodiumMg = 120.0)
            2 -> FuelItem("drink$i", carbsGrams = 30.0, sodiumMg = 300.0, waterMl = 500.0, fructoseRatio = 0.5)
            else -> FuelItem("caps$i", carbsGrams = 0.0, sodiumMg = 200.0 + i)
        }
    }

    private class Timings(val median: Double, val p95: Double, val worst: Double) {
        override fun toString() = "médiane %.3f ms, p95 %.3f ms, pire %.3f ms".format(median, p95, worst)
    }

    private fun measure(runs: Int, block: (Int) -> Unit): Timings {
        repeat(WARMUP_RUNS) { block(it) }
        val times = (0 until runs).map { run ->
            val start = System.nanoTime()
            block(run)
            (System.nanoTime() - start) / NANOS_PER_MILLI
        }.sorted()
        return Timings(times[times.size / 2], times[minOf(times.size * 95 / 100, times.lastIndex)], times.last())
    }

    @Test
    fun `gauge recalculation of a 40-line plan takes far less than 100 ms`() {
        // Un « + » sur une ligne différente à chaque essai, comme l'utilisateur sur l'écran Ravito.
        val timings = measure(MEASURED_RUNS) { run ->
            val lines = items.mapIndexed { i, item -> PlanLine(item, if (i == run % items.size) 2.0 else 1.0) }
            val result = composer.evaluate(lines, targets)
            check(result is EngineResult.Success && result.value.gauges.size == 3)
        }
        println("ENF-9 recalcul des jauges (40 lignes) : $timings")
        assertTrue(timings.median <= BUDGET_MS, "médiane ${timings.median} ms > $BUDGET_MS ms")
        assertTrue(timings.p95 <= REQUIREMENT_MS, "95e centile ${timings.p95} ms > $REQUIREMENT_MS ms (ENF-9)")
    }

    @Test
    fun `proposing a plan from 40 favorites stays under 100 ms`() {
        // « Proposer un plan » recalcule aussi les jauges : c'est l'opération la plus lourde de l'écran Ravito.
        val timings = measure(PROPOSAL_RUNS) {
            val result = composer.proposePlan(items, targets)
            check(result is EngineResult.Success)
        }
        println("ENF-9 proposition de plan (40 favoris) : $timings")
        assertTrue(timings.median <= REQUIREMENT_MS, "médiane ${timings.median} ms > $REQUIREMENT_MS ms (ENF-9)")
    }

    private companion object {
        const val WARMUP_RUNS = 50
        const val MEASURED_RUNS = 200
        const val PROPOSAL_RUNS = 30
        const val REQUIREMENT_MS = 100.0
        const val BUDGET_MS = 10.0
        const val NANOS_PER_MILLI = 1_000_000.0
    }
}

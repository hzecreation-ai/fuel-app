package app.fuel.feature.fueling

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.engine.EngineResult
import app.fuel.engine.WarningCode
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.GaugeStatus
import app.fuel.engine.composition.Nutrient
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanProposal
import app.fuel.engine.composition.ProposalIssue
import app.fuel.feature.products.toFuelItem
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BUG-030 : « Proposer un plan » sur des séances réalistes (cibles du calculateur), favoris gel 25 g, barre 40 g,
 * bidon 500 mL à 30 g et pastille de sel 215 mg. Corrections validées par le porteur le 28/11/2026.
 */
class ProposalRealisticCasesTest {
    private val favorites = listOf(
        ProductEntity(id = 1, name = "Gel 25 g", type = ProductType.GEL, carbsG = 25.0),
        ProductEntity(id = 2, name = "Barre 40 g", type = ProductType.BAR, carbsG = 40.0),
        ProductEntity(id = 3, name = "Bidon", type = ProductType.DRINK, carbsG = 30.0, volumeMl = 500.0),
        ProductEntity(id = 4, name = "Sel", type = ProductType.OTHER, carbsG = 0.0, sodiumMg = 215.0)
    )

    private fun propose(request: SessionRequest): Pair<CompositionTargets, PlanProposal> {
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val targets = CompositionTargets(
            calculation.durationMinutes / 60.0,
            calculation.carbs.values.targetGramsPerHour,
            calculation.hydration
        )
        val result = PlanComposer().proposePlan(favorites.map { it.toFuelItem() }, targets)
        return targets to (result as EngineResult.Success).value
    }

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun PlanProposal.status(nutrient: Nutrient) = evaluation.gauge(nutrient)!!.status

    /** Plafonds de sécurité jamais dépassés (R5) : aucun avertissement `PLANNED_*_ABOVE_*`. */
    private fun PlanProposal.assertSafe() =
        assertTrue(evaluation.warnings.none { it.name.startsWith("PLANNED_") && "_ABOVE_" in it.name })

    @Test
    fun `cycling 1 h 30 - one bottle and two gels instead of no water and one bar`() {
        val (_, p) = propose(SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 90.0, rpe = 5))
        // Avant : 1 barre + 1 sel, 0 mL. Bidon entier (500 mL pour 450) plus proche que rien, sous le plafond conseillé.
        assertEquals(mapOf("1" to 1.0, "3" to 1.0, "4" to 1.0), p.quantities())
        assertEquals(55.0, p.evaluation.totals.carbsGrams, 1e-9)
        assertEquals(500.0, p.evaluation.totals.waterMl, 1e-9)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        p.assertSafe()
    }

    @Test
    fun `cycling 3 h - half bottle brings water into range`() {
        val (_, p) = propose(SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 180.0, rpe = 6))
        // Avant : 2 bidons (1 000 mL pour 1 240). Désormais 2,5 bidons.
        assertEquals(2.5, p.quantities().getValue("3"), 1e-9)
        assertEquals(1250.0, p.evaluation.totals.waterMl, 1e-9)
        assertTrue(Nutrient.entries.all { p.status(it) == GaugeStatus.IN_RANGE })
        assertEquals(emptyList<ProposalIssue>(), p.issues)
        p.assertSafe()
    }

    @Test
    fun `running 2 h - carbs in range, water below with its reason`() {
        val (_, p) = propose(SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 6))
        assertEquals(mapOf("1" to 1.0, "2" to 1.0, "3" to 1.0, "4" to 2.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        // BUG-042 : sodium 430 mg pour 510 (84 %), dans la zone sodium élargie à − 20 % (décision du porteur du
        // 30/11/2026) ⇒ plus de raison sodium.
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.SODIUM))
        assertEquals(listOf(ProposalIssue.WATER_TARGET_NOT_REACHED), p.issues)
        p.assertSafe()
    }

    @Test
    fun `hot conditions - all three targets reached under the caps`() {
        val hotRide = SessionRequest(
            Sport.CYCLING,
            IntensityMode.RPE,
            durationMinutes = 180.0,
            rpe = 6,
            temperatureCelsius = 32.0,
            relativeHumidityPercent = 50.0
        )
        val hotRun = SessionRequest(
            Sport.RUNNING,
            IntensityMode.RPE,
            durationMinutes = 120.0,
            rpe = 7,
            temperatureCelsius = 30.0
        )
        val (_, ride) = propose(hotRide)
        assertEquals(mapOf("2" to 2.0, "3" to 4.0, "4" to 8.0), ride.quantities())
        // Ratio des génériques inconnu : compté comme du glucose (avertissement attendu, pas un plafond).
        assertTrue(WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT in ride.evaluation.warnings)
        val (_, run) = propose(hotRun)
        assertEquals(mapOf("2" to 1.0, "3" to 2.0, "4" to 4.0), run.quantities())
        listOf(ride, run).forEach { p ->
            assertTrue(Nutrient.entries.all { p.status(it) == GaugeStatus.IN_RANGE })
            assertEquals(emptyList<ProposalIssue>(), p.issues)
            p.assertSafe()
        }
    }
}

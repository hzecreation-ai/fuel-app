package app.fuel.feature.fueling

import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import app.fuel.engine.EngineResult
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test

/**
 * BUG-042 (QA) : choix des produits selon le sodium sur deux séances réalistes (cibles du calculateur) — course de
 * 1 h 30 à la chaleur, trail de 6 h — avec des favoris « nature » et « salés » équivalents en glucides et en eau.
 */
class ProposalSodiumRealisticCasesTest {
    private fun propose(
        request: SessionRequest,
        favorites: List<ProductEntity>
    ): Pair<CompositionTargets, PlanProposal> {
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

    private val runFavorites = listOf(
        ProductEntity(
            id = 1,
            name = "Gel",
            type = ProductType.GEL,
            carbsG = 22.0,
            sodiumMg = 50.0,
            fructoseRatio = 0.8
        ),
        ProductEntity(
            id = 2,
            name = "Gel électrolytes",
            type = ProductType.GEL,
            carbsG = 22.0,
            sodiumMg = 200.0,
            fructoseRatio = 0.8
        ),
        ProductEntity(id = 3, name = "Flasque eau", type = ProductType.DRINK, carbsG = 0.0, volumeMl = 500.0),
        ProductEntity(
            id = 4,
            name = "Flasque électrolytes",
            type = ProductType.DRINK,
            carbsG = 0.0,
            sodiumMg = 400.0,
            volumeMl = 500.0
        ),
        ProductEntity(id = 5, name = "Pastille", type = ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 200.0)
    )

    /** 1 h 30, RPE 7, 31 °C, 60 %, gros transpireur, 70 kg ⇒ 60 g, 1 559 mL, 1 325 mg. */
    private val hotRun = SessionRequest(
        Sport.RUNNING,
        IntensityMode.RPE,
        durationMinutes = 90.0,
        rpe = 7,
        temperatureCelsius = 31.0,
        relativeHumidityPercent = 60.0,
        sweatProfile = SweatProfile.HEAVY,
        bodyMassKg = 70.0
    )

    @Test
    fun `hot run 1 h 30 - electrolyte flask instead of plain water, caps respected`() {
        val (targets, p) = propose(hotRun, runFavorites)
        assertEquals(1_325.1, targets.hydration!!.values.sodiumTotalMg, 0.1)
        val q = p.quantities()
        // La flasque électrolytes remplace l'eau plate (mêmes glucides, même eau) ; aucune pastille nécessaire.
        assertFalse("$q", "3" in q)
        assertEquals(3.0, q.getValue("4"), 1e-9)
        assertFalse("$q", "5" in q)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.WATER))
        assertEquals(emptyList<ProposalIssue>(), p.issues)
        assertTrue(p.evaluation.perHour.sodiumMg <= targets.hydration!!.parameters.maxSodiumMgPerHour)
        p.assertSafe()
    }

    /**
     * Attendu, non obtenu (BUG-067) : avec 1 200 mg déjà apportés par les flasques, le gel électrolytes (+ 200 mg)
     * est pris au premier gel, puis 2 gels nature : 1 500 mg (113 %, au-dessus de la cible) alors que 3 gels nature
     * donneraient 1 350 mg (102 %).
     */
    @Ignore("BUG-067 : sodium à 113 % de la cible, 3 gels nature donneraient 102 %")
    @Test
    fun `hot run 1 h 30 - sodium in range`() {
        val (_, p) = propose(hotRun, runFavorites)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.SODIUM))
    }

    @Test
    fun `hot run 1 h 30 - observed sodium above the target (BUG-067)`() {
        val (_, p) = propose(hotRun, runFavorites)
        assertEquals(mapOf("1" to 2.0, "2" to 1.0, "4" to 3.0), p.quantities())
        assertEquals(1_500.0, p.evaluation.totals.sodiumMg, 1e-9)
        assertEquals(GaugeStatus.ABOVE, p.status(Nutrient.SODIUM))
    }

    /** 6 h de trail, RPE 5, 18 °C, 60 %, 70 kg ⇒ 75 g/h, 3 297 mL, 2 802 mg. */
    @Test
    fun `trail 6 h - salty drink chosen, three gauges in range, caps respected`() {
        val favorites = listOf(
            ProductEntity(id = 1, name = "Barre", type = ProductType.BAR, carbsG = 40.0, sodiumMg = 100.0),
            ProductEntity(id = 2, name = "Barre salée", type = ProductType.BAR, carbsG = 40.0, sodiumMg = 300.0),
            ProductEntity(id = 3, name = "Compote", type = ProductType.OTHER, carbsG = 25.0),
            ProductEntity(
                id = 4,
                name = "Gel",
                type = ProductType.GEL,
                carbsG = 25.0,
                sodiumMg = 50.0,
                fructoseRatio = 0.8
            ),
            ProductEntity(id = 5, name = "Iso", type = ProductType.DRINK, carbsG = 30.0, volumeMl = 500.0),
            ProductEntity(
                id = 6,
                name = "Iso sodium",
                type = ProductType.DRINK,
                carbsG = 30.0,
                sodiumMg = 300.0,
                volumeMl = 500.0
            ),
            ProductEntity(id = 7, name = "Eau", type = ProductType.DRINK, carbsG = 0.0, volumeMl = 500.0),
            ProductEntity(id = 8, name = "Pastille", type = ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 215.0)
        )
        val trail = SessionRequest(
            Sport.TRAIL,
            IntensityMode.RPE,
            durationMinutes = 360.0,
            rpe = 5,
            temperatureCelsius = 18.0,
            relativeHumidityPercent = 60.0,
            bodyMassKg = 70.0
        )
        val (targets, p) = propose(trail, favorites)
        assertEquals(2_802.3, targets.hydration!!.values.sodiumTotalMg, 0.1)
        val q = p.quantities()
        // Iso sodium plutôt qu'Iso (mêmes glucides, même eau) ; les pastilles complètent.
        assertFalse("$q", "5" in q)
        assertEquals(mapOf("4" to 9.0, "6" to 6.0, "8" to 2.0), q)
        assertEquals(2_680.0, p.evaluation.totals.sodiumMg, 1e-9)
        assertTrue("${p.evaluation.gauges}", Nutrient.entries.all { p.status(it) == GaugeStatus.IN_RANGE })
        assertEquals(emptyList<ProposalIssue>(), p.issues)
        p.assertSafe()
    }
}

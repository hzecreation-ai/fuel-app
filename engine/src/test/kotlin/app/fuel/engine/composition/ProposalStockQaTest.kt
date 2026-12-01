package app.fuel.engine.composition

import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.HydrationResult
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test

private const val Q_EPS = 1e-6

private fun qaHydration(minutes: Double, celsius: Double = 20.0): HydrationResult = (
    HydrationCalculator().calculate(
        HydrationInput(
            minutes,
            HydrationIntensity.Level(IntensityLevel.EASY),
            celsius,
            50.0,
            SweatProfile.MEDIUM,
            SweatSaltiness.AVERAGE
        )
    ) as EngineResult.Success
    ).value

private val Q_GEL = FuelItem("gel", carbsGrams = 25.0)
private val Q_BAR = FuelItem("bar", carbsGrams = 40.0)
private val Q_SALTY_BAR = FuelItem("salty", carbsGrams = 20.0, sodiumMg = 200.0)
private val Q_TABLET = FuelItem("tablet", carbsGrams = 0.0, sodiumMg = 300.0)
private val Q_ISO = FuelItem("iso", carbsGrams = 30.0, waterMl = 750.0)

/** Ticket 050, revue et QA : cas limites de la proposition limitée au stock. */
class ProposalStockQaTest {
    private val composer = PlanComposer()

    private fun propose(
        favorites: List<FuelItem>,
        targets: CompositionTargets,
        limits: Map<String, Double> = emptyMap()
    ): PlanProposal = (composer.proposePlan(favorites, targets, limits) as EngineResult.Success).value

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun PlanProposal.status(nutrient: Nutrient) = evaluation.gauge(nutrient)!!.status

    @Test
    fun `Q-050-1 every favorite sold out gives an empty plan and the stock reason`() {
        val favorites = listOf(Q_GEL, Q_BAR, Q_TABLET)
        val targets = CompositionTargets(3.0, 60.0, qaHydration(180.0))
        val p = propose(favorites, targets, favorites.associate { it.id to 0.0 })
        assertTrue(p.lines.isEmpty(), "${p.lines}")
        assertEquals(ProposalIssue.STOCK_INSUFFICIENT, p.issues.first(), "${p.issues}")
        // Les raisons « sous la cible » seraient fausses : sans stock limité, la cible est atteinte.
        assertFalse(ProposalIssue.CARB_TARGET_NOT_REACHED in p.issues, "${p.issues}")
        // Sans limite, le sodium reste aussi sous la cible (2 pastilles, 600 mg pour 765 mg ; une 3e dépasserait) :
        // cette raison reste vraie et reste affichée, à côté du motif stock.
        val free = propose(favorites, targets)
        assertEquals(GaugeStatus.BELOW, free.status(Nutrient.SODIUM))
        assertTrue(ProposalIssue.SODIUM_TARGET_NOT_REACHED in p.issues, "${p.issues}")
        assertFalse(ProposalIssue.NO_CARB_FAVORITE in p.issues, "${p.issues}")
        assertFalse(ProposalIssue.NO_SODIUM_FAVORITE in p.issues, "${p.issues}")
        // Aucune boisson favorite : cette raison reste vraie et reste affichée.
        assertTrue(ProposalIssue.NO_DRINK_FAVORITE in p.issues, "${p.issues}")
        // Les produits cités sont des produits épuisés, dans l'ordre des favoris.
        assertTrue(p.stockShortItemIds.isNotEmpty())
        assertEquals(favorites.map { it.id }.filter { it in p.stockShortItemIds }, p.stockShortItemIds)
        assertEquals(listOf("gel", "bar", "tablet"), p.stockShortItemIds)
    }

    /**
     * BUG-080 : avec une barre salée, le plan sans limite dépasse la cible sodium (9 barres salées, 1 800 mg pour
     * 765 mg) ; le diagnostic ne compte alors pas le sodium comme manqué à cause du stock (le plan sans limite n'est
     * pas « plus proche »). Pastille épuisée et 2 barres salées en stock : 0 mg, aucun motif stock, et la raison
     * « plus de sel t'éloignerait de la cible » est affichée, ce qui est faux.
     */
    @Disabled("BUG-080")
    @Test
    fun `Q-050-1b a free plan above the sodium target must not hide the stock reason`() {
        val favorites = listOf(Q_GEL, Q_BAR, Q_SALTY_BAR, Q_TABLET)
        val targets = CompositionTargets(3.0, 60.0, qaHydration(180.0))
        val p = propose(favorites, targets, mapOf("tablet" to 0.0, "salty" to 2.0))
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        assertEquals(ProposalIssue.STOCK_INSUFFICIENT, p.issues.first(), "${p.issues}")
        assertFalse(ProposalIssue.SODIUM_TARGET_NOT_REACHED in p.issues, "${p.issues}")
        assertTrue("tablet" in p.stockShortItemIds, "${p.stockShortItemIds}")
        // Tout épuisé : plan vide, même exigence.
        val none = propose(favorites, targets, favorites.associate { it.id to 0.0 })
        assertTrue(none.lines.isEmpty(), "${none.lines}")
        assertFalse(ProposalIssue.SODIUM_TARGET_NOT_REACHED in none.issues, "${none.issues}")
        assertTrue("tablet" in none.stockShortItemIds, "${none.stockShortItemIds}")
    }

    @Test
    fun `Q-050-2 every solid sold out with an untracked drink - the drink still feeds the plan`() {
        val favorites = listOf(Q_GEL, Q_BAR, Q_ISO)
        val targets = CompositionTargets(3.0, 60.0, qaHydration(180.0))
        val free = propose(favorites, targets)
        val p = propose(favorites, targets, mapOf("gel" to 0.0, "bar" to 0.0))
        assertEquals(setOf("iso"), p.quantities().keys)
        assertEquals(free.quantities()["iso"] ?: 0.0, p.quantities().getValue("iso"), Q_EPS)
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.CARBS))
        assertEquals(ProposalIssue.STOCK_INSUFFICIENT, p.issues.first())
        assertFalse("iso" in p.stockShortItemIds)
    }

    @Test
    fun `Q-050-3 a tracked salt tablet is never proposed beyond its stock`() {
        val favorites = listOf(Q_ISO, Q_GEL, Q_TABLET)
        val targets = CompositionTargets(3.0, 60.0, qaHydration(180.0, celsius = 30.0))
        val free = propose(favorites, targets)
        val freeTablets = free.quantities()["tablet"] ?: 0.0
        assertTrue(freeTablets >= 2.0, "le cas doit demander au moins 2 pastilles : ${free.quantities()}")

        val p = propose(favorites, targets, mapOf("tablet" to 1.0))
        assertEquals(1.0, p.quantities().getValue("tablet"), Q_EPS)
        // Les glucides et l'eau ne dépendent pas de la pastille : inchangés.
        assertEquals(free.evaluation.totals.carbsGrams, p.evaluation.totals.carbsGrams, Q_EPS)
        assertEquals(free.evaluation.totals.waterMl, p.evaluation.totals.waterMl, Q_EPS)
        if (p.status(Nutrient.SODIUM) == GaugeStatus.BELOW) {
            assertEquals(ProposalIssue.STOCK_INSUFFICIENT, p.issues.first(), "${p.issues}")
            assertEquals(listOf("tablet"), p.stockShortItemIds)
        }
        // Stock fractionnaire d'une pastille (1,9) : une seule pastille entière.
        assertEquals(p, propose(favorites, targets, mapOf("tablet" to 1.9)))
        // Épuisée : aucune pastille, motif stock, la pastille citée.
        val none = propose(favorites, targets, mapOf("tablet" to 0.0))
        assertFalse("tablet" in none.quantities())
        assertEquals(ProposalIssue.STOCK_INSUFFICIENT, none.issues.first(), "${none.issues}")
        assertEquals(listOf("tablet"), none.stockShortItemIds)
        assertFalse(ProposalIssue.NO_SODIUM_FAVORITE in none.issues)
    }

    @Test
    fun `Q-050-4 mixed plan - limited gel and untracked drink`() {
        val favorites = listOf(Q_GEL, Q_ISO)
        val targets = CompositionTargets(3.0, 60.0, qaHydration(180.0))
        val free = propose(favorites, targets)
        assertTrue((free.quantities()["gel"] ?: 0.0) > 2.0, "${free.quantities()}")

        val p = propose(favorites, targets, mapOf("gel" to 2.0))
        assertEquals(2.0, p.quantities().getValue("gel"), Q_EPS)
        assertTrue((p.quantities()["iso"] ?: 0.0) > 0.0, "${p.quantities()}")
        // La boisson n'est jamais citée : elle n'a pas de stock.
        assertFalse("iso" in p.stockShortItemIds)
        if (p.status(Nutrient.CARBS) == GaugeStatus.BELOW) {
            assertEquals(ProposalIssue.STOCK_INSUFFICIENT, p.issues.first(), "${p.issues}")
            assertEquals(listOf("gel"), p.stockShortItemIds)
        } else {
            assertFalse(ProposalIssue.STOCK_INSUFFICIENT in p.issues, "${p.issues}")
        }
    }

    // --- Propriétés QA : stocks sur tous les produits, boissons et pastilles comprises (graine 5050). ---

    private fun Random.item(id: String): FuelItem = when (nextInt(6)) {
        0 -> FuelItem(id, carbsGrams = nextInt(0, 81).toDouble(), sodiumMg = nextInt(0, 5) * 100.0, waterMl = 500.0)
        1 -> FuelItem(id, carbsGrams = 0.0, sodiumMg = nextInt(1, 11) * 50.0)
        2 -> FuelItem(id, carbsGrams = nextInt(5, 61).toDouble(), sodiumMg = nextInt(0, 3) * 100.0)
        else -> FuelItem(id, carbsGrams = nextInt(5, 61).toDouble(), fructoseRatio = if (nextBoolean()) 0.8 else null)
    }

    private data class Draw(
        val favorites: List<FuelItem>,
        val targets: CompositionTargets,
        val limits: Map<String, Double>
    )

    private val draws: List<Draw> by lazy {
        val random = Random(5050)
        List(1_200) { run ->
            val favorites = List(random.nextInt(1, 7)) { random.item("q$it") }
            val minutes = listOf(30.0, 60.0, 90.0, 180.0, 360.0)[random.nextInt(5)]
            val hydration = if (run % 4 == 0) null else qaHydration(minutes, random.nextInt(0, 41).toDouble())
            val carbs = listOf(0.0, 40.0, 70.0, 100.0, 140.0)[random.nextInt(5)]
            val limits = favorites
                .filter { random.nextInt(3) != 0 }
                .associate { it.id to random.nextInt(0, 12) / 2.0 }
            Draw(favorites, CompositionTargets(minutes / 60.0, carbs, hydration), limits)
        }
    }

    @Test
    fun `Q-050-5 stock never exceeded, even for drinks and tablets, with whole steps`() {
        for (d in draws) {
            val p = propose(d.favorites, d.targets, d.limits)
            for (line in p.lines) {
                val limit = d.limits[line.item.id] ?: continue
                assertTrue(line.quantity <= limit + Q_EPS, "$line $d")
                if (!line.item.isDrink) assertEquals(Math.round(line.quantity).toDouble(), line.quantity, Q_EPS)
            }
            if (d.limits.isEmpty()) assertTrue(p.stockShortItemIds.isEmpty())
        }
    }

    @Test
    fun `Q-050-6 a nutrient below its zone always has a reason, and removed reasons are really met without stock`() {
        for (d in draws) {
            val p = propose(d.favorites, d.targets, d.limits)
            val free = propose(d.favorites, d.targets)
            val stock = ProposalIssue.STOCK_INSUFFICIENT in p.issues
            if (stock) assertEquals(ProposalIssue.STOCK_INSUFFICIENT, p.issues.first(), "$d")
            assertEquals(p.issues.distinct(), p.issues, "$d")
            val carbs = p.evaluation.gauge(Nutrient.CARBS)
            if (carbs != null && carbs.status == GaugeStatus.BELOW && d.targets.carbsGramsPerHour > 0.0) {
                val usual = ProposalIssue.CARB_TARGET_NOT_REACHED in p.issues ||
                    ProposalIssue.NO_CARB_FAVORITE in p.issues
                assertTrue(usual || stock, "glucides sous la cible sans raison : ${p.issues} $d")
                if (!usual) assertFalse(free.evaluation.gauge(Nutrient.CARBS)!!.status == GaugeStatus.BELOW, "$d")
            }
            val sodium = p.evaluation.gauge(Nutrient.SODIUM)
            if (sodium != null && sodium.status == GaugeStatus.BELOW) {
                val usual = p.issues.any {
                    it == ProposalIssue.SODIUM_TARGET_NOT_REACHED ||
                        it == ProposalIssue.NO_SODIUM_FAVORITE ||
                        it == ProposalIssue.SODIUM_FAVORITE_NOT_USABLE
                }
                assertTrue(usual || stock, "sodium sous la cible sans raison : ${p.issues} $d")
                if (!usual) assertFalse(free.evaluation.gauge(Nutrient.SODIUM)!!.status == GaugeStatus.BELOW, "$d")
            }
        }
    }
}

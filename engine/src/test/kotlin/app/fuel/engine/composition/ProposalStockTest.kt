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
import org.junit.jupiter.api.Test

private const val S_EPS = 1e-6

private fun stockHydration(minutes: Double, celsius: Double = 20.0): HydrationResult = (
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

// Les 5 favoris du cas n° 1 de BUG-042 (3 h : 167 g, 900 mL, 765 mg).
private val GAUME = FuelItem("1", carbsGrams = 15.0)
private val ISO = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
private val ISO_SODIUM = FuelItem("3", carbsGrams = 30.0, sodiumMg = 200.0, waterMl = 750.0)
private val BAR = FuelItem("4", carbsGrams = 20.0)
private val BAR_SALTY = FuelItem("5", carbsGrams = 20.0, sodiumMg = 200.0)
private val CASE_1 = listOf(GAUME, ISO, ISO_SODIUM, BAR, BAR_SALTY)
private val TARGETS_CASE_1 = CompositionTargets(3.0, 167.0 / 3.0, stockHydration(180.0))

private val GEL_40 = FuelItem("gel", carbsGrams = 40.0)
private val BAR_20 = FuelItem("bar", carbsGrams = 20.0)

/** 2 h à 80 g/h sans estimation hydratation : 160 g. */
private val TARGETS_160 = CompositionTargets(2.0, 80.0)

/**
 * Ticket 050 : « Proposer un plan » n'utilise pas plus d'unités qu'il n'y en a en stock ; un favori épuisé est écarté,
 * les autres complètent selon les règles de BUG-042. Ticket 052 : aucun motif « stock » ; quand le stock seul empêche
 * d'atteindre une cible, la raison habituelle de ce nutriment, devenue fausse, est retirée.
 */
class ProposalStockTest {
    private val composer = PlanComposer()

    private fun propose(
        favorites: List<FuelItem>,
        targets: CompositionTargets,
        limits: Map<String, Double> = emptyMap()
    ): PlanProposal = (composer.proposePlan(favorites, targets, limits) as EngineResult.Success).value

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun PlanProposal.status(nutrient: Nutrient) = evaluation.gauge(nutrient)!!.status

    @Test
    fun `without stock the plan is the one of BUG-042`() {
        val free = propose(CASE_1, TARGETS_CASE_1)
        assertEquals(mapOf("3" to 4.0 / 3.0, "4" to 4.0, "5" to 2.0), free.quantities())
        // Une limite large, ou portant sur un produit inconnu, ne change rien.
        val roomy = propose(CASE_1, TARGETS_CASE_1, mapOf("4" to 100.0, "5" to 2.0, "unknown" to 0.0))
        assertEquals(free, roomy)
    }

    @Test
    fun `a sold out product is never proposed`() {
        val p = propose(CASE_1, TARGETS_CASE_1, mapOf("5" to 0.0))
        assertFalse("5" in p.quantities())
        // Les barres nature complètent les glucides (dans la cible), la boisson salée reste.
        assertEquals(mapOf("3" to 4.0 / 3.0, "4" to 6.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        // Sodium à 267 mg (35 %) : c'est le stock qui manque (sans limite, 667 mg dans la zone).
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        // Aucun motif stock ; « plus de sel t'éloignerait de la cible » serait faux : retiré. L'eau reste expliquée.
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET), p.issues)
    }

    @Test
    fun `once the stock is used, the other favorites complete the plan`() {
        assertEquals(mapOf("gel" to 4.0), propose(listOf(GEL_40, BAR_20), TARGETS_160).quantities())
        val p = propose(listOf(GEL_40, BAR_20), TARGETS_160, mapOf("gel" to 2.0))
        assertEquals(mapOf("gel" to 2.0, "bar" to 4.0), p.quantities())
        assertEquals(160.0, p.evaluation.totals.carbsGrams, S_EPS)
        assertTrue(p.issues.isEmpty(), "${p.issues}")
    }

    @Test
    fun `a salty bar in short supply is used up, then plain bars take over`() {
        val p = propose(CASE_1, TARGETS_CASE_1, mapOf("5" to 1.0))
        assertEquals(mapOf("3" to 4.0 / 3.0, "4" to 5.0, "5" to 1.0), p.quantities())
        // 467 mg (61 %) au lieu de 667 mg : le stock de barres salées manque.
        assertEquals(467.0, p.evaluation.totals.sodiumMg, 1.0)
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET), p.issues)
    }

    @Test
    fun `fractional stock gives whole units`() {
        val p = propose(listOf(GEL_40, BAR_20), TARGETS_160, mapOf("gel" to 2.5))
        assertEquals(mapOf("gel" to 2.0, "bar" to 4.0), p.quantities())
    }

    @Test
    fun `negative or unreadable stock counts as none`() {
        for (bad in listOf(-3.0, Double.NaN)) {
            val p = propose(listOf(GEL_40, BAR_20), TARGETS_160, mapOf("gel" to bad))
            assertEquals(mapOf("bar" to 8.0), p.quantities(), "$bad")
        }
    }

    @Test
    fun `an unreachable target because of stock shows no reason`() {
        val p = propose(listOf(GEL_40, BAR_20), TARGETS_160, mapOf("gel" to 1.0, "bar" to 1.0))
        assertEquals(mapOf("gel" to 1.0, "bar" to 1.0), p.quantities())
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.CARBS))
        // Sans limite, la cible serait atteinte : aucune raison, la jauge suffit (ticket 052).
        assertTrue(p.issues.isEmpty(), "${p.issues}")
    }

    @Test
    fun `stock and cap together - the cap reasons stay`() {
        // 1 h à 150 g/h : sans limite, le plafond de 120 g/h laisse les glucides sous la cible − 10 % (135 g).
        val targets = CompositionTargets(1.0, 150.0)
        val free = propose(listOf(GEL_40), targets)
        assertEquals(mapOf("gel" to 3.0), free.quantities())
        assertTrue(ProposalIssue.CARB_TARGET_NOT_REACHED in free.issues)
        val p = propose(listOf(GEL_40), targets, mapOf("gel" to 2.0))
        assertEquals(mapOf("gel" to 2.0), p.quantities())
        // Sans limite, les glucides restent sous la cible : ces raisons, sans rapport avec le stock, restent vraies.
        assertEquals(
            listOf(ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP, ProposalIssue.CARB_TARGET_NOT_REACHED),
            p.issues
        )
    }

    @Test
    fun `a limit that does not change the outcome gives no stock reason`() {
        // Le gel n'est pas utilisé de toute façon : sa limite ne coûte rien.
        val p = propose(listOf(GEL_40, BAR_20), CompositionTargets(1.0, 20.0), mapOf("gel" to 0.0))
        assertEquals(mapOf("bar" to 1.0), p.quantities())
        assertTrue(p.issues.isEmpty(), "${p.issues}")
    }

    @Test
    fun `a drink without limit is not affected, a limited drink is respected`() {
        val free = propose(CASE_1, TARGETS_CASE_1)
        assertEquals(free, propose(CASE_1, TARGETS_CASE_1, mapOf("2" to 0.0)))
        // Le moteur reste général : un bidon de 750 mL au plus si on le limite.
        val p = propose(CASE_1, TARGETS_CASE_1, mapOf("2" to 0.0, "3" to 1.0))
        assertEquals(1.0, p.quantities().getValue("3"), S_EPS)
        assertTrue(p.evaluation.totals.waterMl <= 750.0 + S_EPS)
        assertFalse(ProposalIssue.WATER_TARGET_NOT_REACHED in p.issues)
    }

    // --- Propriétés, sur des favoris et stocks tirés au hasard (graine fixe) ---

    private fun Random.item(id: String): FuelItem = when (nextInt(5)) {
        0, 1 -> FuelItem(
            id,
            carbsGrams = if (nextInt(4) == 0) 0.0 else nextInt(5, 81).toDouble(),
            sodiumMg = if (nextBoolean()) nextInt(1, 21) * 50.0 else 0.0,
            waterMl = listOf(250.0, 500.0, 750.0, 1_000.0)[nextInt(4)]
        )

        2 -> FuelItem(id, carbsGrams = 0.0, sodiumMg = nextInt(1, 11) * 50.0)

        else -> FuelItem(
            id,
            carbsGrams = nextInt(5, 61).toDouble(),
            sodiumMg = if (nextBoolean()) nextInt(1, 9) * 25.0 else 0.0,
            fructoseRatio = if (nextBoolean()) null else 0.8
        )
    }

    private data class Draw(
        val favorites: List<FuelItem>,
        val targets: CompositionTargets,
        val limits: Map<String, Double>
    )

    private val draws: List<Draw> by lazy {
        val random = Random(50)
        List(1_500) { run ->
            val favorites = List(random.nextInt(1, 7)) { random.item("p${random.nextInt(1_000)}-$it") }
            val minutes = listOf(45.0, 60.0, 120.0, 180.0, 300.0)[random.nextInt(5)]
            val hydration = if (run % 5 == 0) null else stockHydration(minutes, random.nextInt(5, 36).toDouble())
            val carbs = listOf(30.0, 60.0, 90.0, 120.0)[random.nextInt(4)]
            // Stock suivi pour les produits non buvables, une fois sur deux ; parfois épuisé.
            val limits = favorites
                .filter { !it.isDrink && random.nextBoolean() }
                .associate { it.id to random.nextInt(0, 8).toDouble() }
            Draw(favorites, CompositionTargets(minutes / 60.0, carbs, hydration), limits)
        }
    }

    @Test
    fun `P-050-1 the stock is never exceeded and caps are kept`() {
        for (d in draws) {
            val p = propose(d.favorites, d.targets, d.limits)
            for (line in p.lines) {
                d.limits[line.item.id]?.let { assertTrue(line.quantity <= it + S_EPS, "$line $d") }
            }
            assertTrue(
                p.evaluation.warnings.none { it.name.startsWith("PLANNED_") && "_ABOVE_" in it.name },
                "${p.evaluation.warnings} $d"
            )
        }
    }

    @Test
    fun `P-050-2 limits at or above the free plan change nothing`() {
        for (d in draws) {
            val free = propose(d.favorites, d.targets)
            val roomy = free.quantities().filterKeys { it in d.limits } + d.limits.mapValues { 1_000.0 }
            assertEquals(free, propose(d.favorites, d.targets, roomy), "$d")
        }
    }

    @Test
    fun `P-050-3 no stock reason, false reasons hidden, other reasons kept, deterministic`() {
        var hiddenCount = 0
        for (d in draws) {
            val p = propose(d.favorites, d.targets, d.limits)
            val free = propose(d.favorites, d.targets)
            // Plan inchangé par le stock : mêmes raisons qu'avant le ticket 050. Ticket 055 : seul le conseil « eau
            // plate » peut différer, car il n'est donné que si le plan avec eau plate est possible avec ce stock.
            if (p.lines == free.lines) {
                fun withoutAdvice(issues: List<ProposalIssue>) = issues.filterNot { it.isPlainWaterAdvice }
                assertEquals(withoutAdvice(free.issues), withoutAdvice(p.issues), "$d")
            }
            for (nutrient in listOf(Nutrient.CARBS, Nutrient.SODIUM)) {
                val below = p.evaluation.gauge(nutrient)?.status == GaugeStatus.BELOW
                val freeBelow = free.evaluation.gauge(nutrient)?.status == GaugeStatus.BELOW
                if (below && !freeBelow) {
                    hiddenCount++
                    val reasons = if (nutrient == Nutrient.CARBS) {
                        listOf(ProposalIssue.CARB_TARGET_NOT_REACHED)
                    } else {
                        listOf(
                            ProposalIssue.SODIUM_TARGET_NOT_REACHED,
                            ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS,
                            ProposalIssue.SODIUM_FAVORITE_NOT_USABLE
                        )
                    }
                    assertTrue(reasons.none { it in p.issues }, "${p.issues} $d")
                }
            }
            // Même plan et mêmes raisons quel que soit l'ordre des favoris.
            val shuffled = propose(d.favorites.shuffled(Random(d.favorites.size)), d.targets, d.limits)
            assertEquals(p.quantities(), shuffled.quantities(), "$d")
            assertEquals(p.issues, shuffled.issues, "$d")
        }
        assertTrue(hiddenCount > 50, "$hiddenCount")
    }
}

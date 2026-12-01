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
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val PW_EPS = 1e-6
private const val PW_RUNS = 1_500

// Favoris du constat de BUG-082 (porteur, S25, 01/12/2026), sans et avec « EAU ».
private val PW_GAUME = FuelItem("1", carbsGrams = 15.0)
private val PW_ISO = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
private val PW_ISO_SODIUM = FuelItem("3", carbsGrams = 30.0, sodiumMg = 200.0, waterMl = 750.0)
private val PW_BAR = FuelItem("4", carbsGrams = 20.0)
private val PW_BAR_SALTY = FuelItem("5", carbsGrams = 20.0, sodiumMg = 200.0)
private val PW_WATER = FuelItem("6", carbsGrams = 0.0, waterMl = 750.0)
private val PW_WATER_500 = FuelItem("6", carbsGrams = 0.0, waterMl = 500.0)
private val PW_NO_WATER = listOf(PW_ISO, PW_ISO_SODIUM, PW_GAUME, PW_BAR, PW_BAR_SALTY)

private fun pwHydration(minutes: Double, hot: Boolean = false): HydrationResult = (
    HydrationCalculator().calculate(
        HydrationInput(
            minutes,
            HydrationIntensity.Level(if (hot) IntensityLevel.RACE else IntensityLevel.EASY),
            if (hot) 38.0 else 20.0,
            if (hot) 80.0 else 50.0,
            if (hot) SweatProfile.HEAVY else SweatProfile.MEDIUM,
            SweatSaltiness.AVERAGE
        )
    ) as EngineResult.Success
    ).value

/** Cibles du constat : 19 g de glucides sur la séance. */
private fun pwTargets(minutes: Double, hot: Boolean = false, carbs: Double = 19.0) =
    CompositionTargets(minutes / 60.0, carbs / (minutes / 60.0), pwHydration(minutes, hot))

/** Vrai si l'une des trois variantes du conseil « eau plate » (055) figure dans les raisons. */
private fun List<ProposalIssue>.hasAdvice(): Boolean = any { it.isPlainWaterAdvice }

/**
 * Ticket 055 : sans favori d'eau plate, quand une boisson sucrée apporte l'eau et fait sortir les glucides ou le sodium
 * de leur zone, la proposition ajoute un conseil « eau plate » ([ProposalIssue.isPlainWaterAdvice]) ; le plan ne
 * change pas.
 */
class ProposalPlainWaterAdviceTest {
    private val composer = PlanComposer()

    private fun propose(
        favorites: List<FuelItem>,
        targets: CompositionTargets,
        limits: Map<String, Double> = emptyMap()
    ): PlanProposal = (composer.proposePlan(favorites, targets, limits) as EngineResult.Success).value

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun PlanProposal.status(nutrient: Nutrient) = evaluation.gauge(nutrient)!!.status

    // --- Définition de l'eau plate ---

    /** BUG-094 : une boisson sans glucides, au plus 50 mg de sodium par litre (eaux minérales peu salées comprises). */
    @Test
    fun `plain water is a drink without carbs and at most 50 mg of sodium per liter`() {
        assertTrue(PW_WATER.isPlainWater)
        assertTrue(FuelItem("mineral", carbsGrams = 0.0, sodiumMg = 5.0, waterMl = 500.0).isPlainWater)
        assertTrue(FuelItem("limit", carbsGrams = 0.0, sodiumMg = 37.5, waterMl = 750.0).isPlainWater)
        assertFalse(FuelItem("above", carbsGrams = 0.0, sodiumMg = 38.0, waterMl = 750.0).isPlainWater)
        assertFalse(FuelItem("sweet", carbsGrams = 0.5, waterMl = 750.0).isPlainWater)
        assertFalse(FuelItem("salty water", carbsGrams = 0.0, sodiumMg = 250.0, waterMl = 500.0).isPlainWater)
        assertFalse(PW_ISO.isPlainWater)
        assertFalse(PW_ISO_SODIUM.isPlainWater)
        // Un aliment sans glucides ni sodium (pas d'eau) n'est pas une boisson.
        assertFalse(FuelItem("empty", carbsGrams = 0.0).isPlainWater)
        assertFalse(PW_BAR.isPlainWater)
    }

    // --- CA1 : cas du ticket ---

    /**
     * 55 min, favoris du constat sans eau : ISO ta sodium 250 mL + Gaume, 25 g (sur 19, au-dessus de la zone), 250 mL
     * (dans la cible) et 67 mg (sur 234, sous la zone). Le conseil s'ajoute aux raisons habituelles.
     */
    @Test
    fun `CA1 55 min without plain water - the advice is given`() {
        val p = propose(PW_NO_WATER, pwTargets(55.0))
        assertEquals(mapOf("1" to 1.0, "3" to 250.0 / 750.0), p.quantities())
        assertEquals(25.0, p.evaluation.totals.carbsGrams, PW_EPS)
        assertEquals(250.0, p.evaluation.totals.waterMl, PW_EPS)
        assertEquals(200.0 / 3.0, p.evaluation.totals.sodiumMg, PW_EPS)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.WATER))
        assertEquals(GaugeStatus.ABOVE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        assertTrue(p.issues.hasAdvice(), "${p.issues}")
        assertTrue(ProposalIssue.CARB_TARGET_NOT_REACHED in p.issues, "${p.issues}")
        assertEquals(ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS_AND_SODIUM, p.issues.last())
        // Déterminisme.
        assertEquals(p, propose(PW_NO_WATER, pwTargets(55.0)))
    }

    /** CA2 : avec l'eau plate en favori, le plan devient Protein bar X + EAU 250 mL (BUG-082 CA1), sans conseil. */
    @Test
    fun `CA2 with plain water the plan is right and there is no advice`() {
        val p = propose(PW_NO_WATER + PW_WATER, pwTargets(55.0))
        assertEquals(mapOf("5" to 1.0, "6" to 250.0 / 750.0), p.quantities())
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /** CA2 : un favori d'eau plate, même à 0 en stock, empêche le conseil (la règle du 052 s'applique). */
    @Test
    fun `CA2 a plain water favorite out of stock prevents the advice`() {
        val limits = mapOf(PW_WATER.id to 0.0)
        val p = propose(PW_NO_WATER + PW_WATER, pwTargets(55.0), limits)
        assertTrue(p.lines.none { it.item.id == PW_WATER.id }, "${p.lines}")
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
        // Aucun motif « stock » (052) : les autres raisons restent celles du plan.
        assertTrue(p.issues.none { "STOCK" in it.name }, "${p.issues}")
    }

    /** CA1 : jauges glucides et sodium dans la zone ⇒ pas de conseil, même sans eau plate et avec une boisson sucrée. */
    @Test
    fun `CA1 no advice when carbs and sodium are in their zone`() {
        // 55 min, une boisson sucrée et salée seule : 250 mL, 20 g sur 19 et 233 mg sur 234.
        val drink = FuelItem("iso+", carbsGrams = 60.0, sodiumMg = 700.0, waterMl = 750.0)
        val p = propose(listOf(drink, PW_GAUME), pwTargets(55.0))
        assertEquals(mapOf("iso+" to 250.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.SODIUM))
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /** Seule une boisson sucrée, dans la zone des glucides (45 min à la chaleur) : pas de conseil sur les glucides. */
    @Test
    fun `only a sugary drink with carbs in zone and no salty favorite - no advice`() {
        val p = propose(listOf(PW_ISO), pwTargets(45.0, hot = true))
        assertEquals(mapOf("2" to 500.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        // Sodium sous la zone, mais aucun favori salé : une eau plate n'y changerait rien.
        assertTrue(ProposalIssue.NO_SODIUM_FAVORITE in p.issues, "${p.issues}")
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /**
     * Le conseil doit être vrai : 55 min, ~ 11 g de glucides. ISO ta sodium 250 mL (10 g, 67 mg) met les glucides dans
     * la zone, le sodium en dessous. Avec une eau plate, il faudrait une barre de 20 g (glucides au-dessus de la zone) :
     * pas mieux, donc pas de conseil.
     */
    @Test
    fun `no advice when plain water would not give a better plan`() {
        val targets = pwTargets(55.0, carbs = 10.7)
        val p = propose(PW_NO_WATER, targets)
        assertEquals(mapOf("3" to 250.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
        // Avec un gel salé de 10 g, l'eau plate permettrait gel + eau, dans la zone : le conseil est donné.
        val saltyGel = FuelItem("8", carbsGrams = 10.0, sodiumMg = 200.0)
        val q = propose(PW_NO_WATER + saltyGel, targets)
        assertEquals(p.lines, q.lines)
        assertEquals(ProposalIssue.ADD_PLAIN_WATER_FOR_SODIUM, q.issues.last(), "${q.issues}")
        val withWater = propose(PW_NO_WATER + saltyGel + PW_WATER, targets)
        assertEquals(mapOf("6" to 250.0 / 750.0, "8" to 1.0), withWater.quantities())
        assertFalse(withWater.issues.hasAdvice(), "${withWater.issues}")
    }

    // --- CA4 : la variante ne cite que les jauges qui gagnent vraiment (rentrent dans la zone ou écart − 25 %) ---

    /**
     * Glucides seuls : 45 min, ISO ta sodium, barre de 20 g et pastille de 100 mg. ISO ta sodium 250 mL + pastille :
     * 10 g (sous la zone), 167 mg (dans la zone). Une eau plate de 500 mL laisserait place à la barre : 20 g, dans la
     * zone ; le sodium, déjà dans la sienne, n'est pas cité.
     */
    @Test
    fun `CA4 carbs only variant`() {
        val pill = FuelItem("9", carbsGrams = 0.0, sodiumMg = 100.0)
        val favorites = listOf(PW_ISO_SODIUM, PW_BAR, pill)
        val targets = pwTargets(45.0)
        val p = propose(favorites, targets)
        assertEquals(mapOf("3" to 250.0 / 750.0, "9" to 1.0), p.quantities())
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.SODIUM))
        assertEquals(ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS, p.issues.last(), "${p.issues}")
        assertEquals(1, p.issues.count { it.isPlainWaterAdvice })
        // Conseil tenu avec une vraie eau plate de 500 mL : les glucides rentrent dans leur zone.
        val after = propose(favorites + PW_WATER_500, targets)
        assertEquals(GaugeStatus.IN_RANGE, after.status(Nutrient.CARBS))
        assertFalse(after.issues.hasAdvice(), "${after.issues}")
    }

    /**
     * Sodium seul : 1 h 30, ISO ta (sans sodium), Gaume et Protein bar X. ISO ta 500 mL : 20 g (dans la zone), 0 mg.
     * Une eau plate de 500 mL laisserait place à la barre salée : le sodium se rapproche nettement de sa zone ; les
     * glucides, déjà dans la leur, ne sont pas cités.
     */
    @Test
    fun `CA4 sodium only variant`() {
        val favorites = listOf(PW_ISO, PW_GAUME, PW_BAR_SALTY)
        val targets = pwTargets(90.0)
        val p = propose(favorites, targets)
        assertEquals(mapOf("2" to 500.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        assertEquals(ProposalIssue.ADD_PLAIN_WATER_FOR_SODIUM, p.issues.last(), "${p.issues}")
        val after = propose(favorites + PW_WATER_500, targets)
        assertTrue(after.evaluation.totals.sodiumMg > p.evaluation.totals.sodiumMg, "${after.lines}")
        assertEquals(GaugeStatus.IN_RANGE, after.status(Nutrient.CARBS))
    }

    /** Une eau salée n'est pas une eau plate : le conseil reste possible, mais seulement s'il est vrai. */
    @Test
    fun `salty water is not plain water`() {
        val saltyWater = FuelItem("7", carbsGrams = 0.0, sodiumMg = 250.0, waterMl = 500.0)
        val withSalty = PW_NO_WATER + saltyWater
        val p = propose(withSalty, pwTargets(55.0))
        if (p.issues.hasAdvice()) {
            assertTrue(p.lines.any { it.item.isDrink && it.item.carbsGrams > 0.0 }, "${p.lines}")
        }
        // Avec en plus une eau plate, jamais de conseil.
        assertFalse(propose(withSalty + PW_WATER, pwTargets(55.0)).issues.hasAdvice())
    }

    /** Sans estimation hydratation (pas de cible d'eau), jamais de conseil. */
    @Test
    fun `no hydration estimate - no advice`() {
        val p = propose(PW_NO_WATER, CompositionTargets(55.0 / 60.0, 19.0 / (55.0 / 60.0)))
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /** Effort trop court pour une portion : aucune boisson au plan, raison neutre seule (BUG-082), pas de conseil. */
    @Test
    fun `very short effort - no drink, no advice`() {
        val p = propose(PW_NO_WATER, pwTargets(20.0))
        assertTrue(p.lines.none { it.item.isDrink }, "${p.lines}")
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /** L'eau plate fictive n'entre jamais dans le plan, même si un favori porte déjà son identifiant. */
    @Test
    fun `the probe never leaks into the plan, even with a colliding id`() {
        val probeId = "￿plain-water-probe"
        val colliding = PW_ISO_SODIUM.copy(id = probeId)
        val favorites = listOf(PW_ISO, colliding, PW_GAUME, PW_BAR, PW_BAR_SALTY)
        val p = propose(favorites, pwTargets(55.0))
        assertEquals(mapOf("1" to 1.0, probeId to 250.0 / 750.0), p.quantities())
        assertTrue(p.issues.hasAdvice(), "${p.issues}")
        assertTrue(p.lines.all { it.item in favorites }, "${p.lines}")
    }

    /**
     * CA3 et propriétés : sur des favoris et des séances tirés au hasard, (1) le conseil n'apparaît que sans eau plate
     * en favori, avec une boisson sucrée au plan et une jauge glucides ou sodium hors zone ; (2) le plan ne contient que
     * des favoris ; (3) avec une eau plate ajoutée aux favoris, le conseil disparaît ; (4) déterminisme.
     */
    @Test
    fun `P-055 the advice is only given under its conditions`() {
        val random = Random(55)
        var given = 0
        repeat(PW_RUNS) { run ->
            val favorites = (0 until random.nextInt(1, 6)).map { i ->
                val drink = random.nextInt(3) == 0
                FuelItem(
                    id = "f$i",
                    carbsGrams = listOf(0.0, 10.0, 15.0, 20.0, 25.0, 30.0, 40.0).random(random),
                    sodiumMg = listOf(0.0, 0.0, 50.0, 100.0, 200.0, 300.0).random(random),
                    waterMl = if (drink) listOf(500.0, 750.0).random(random) else 0.0
                )
            }.filter { it.carbsGrams > 0.0 || it.sodiumMg > 0.0 || it.isDrink }
            val minutes = random.nextInt(20, 241).toDouble()
            val hot = random.nextBoolean()
            val targets = pwTargets(minutes, hot, carbs = random.nextInt(10, 90) * minutes / 60.0)
            val p = propose(favorites, targets)
            val why = "run $run, $minutes min, hot=$hot, $favorites -> ${p.lines} ${p.issues}"
            assertTrue(p.lines.all { it.item in favorites }, why)
            if (p.issues.hasAdvice()) {
                given++
                assertTrue(favorites.none { it.isPlainWater }, why)
                assertTrue(p.lines.any { it.item.isDrink && it.item.carbsGrams > 0.0 }, why)
                val outOfZone = p.status(Nutrient.CARBS) != GaugeStatus.IN_RANGE ||
                    p.status(Nutrient.SODIUM) != GaugeStatus.IN_RANGE
                assertTrue(outOfZone, why)
                val plain = FuelItem("plain", carbsGrams = 0.0, waterMl = 750.0)
                assertFalse(propose(favorites + plain, targets).issues.hasAdvice(), why)
            }
            assertEquals(p, propose(favorites, targets), why)
        }
        assertNotEquals(0, given, "le conseil doit apparaître dans des cas tirés au hasard")
    }
}

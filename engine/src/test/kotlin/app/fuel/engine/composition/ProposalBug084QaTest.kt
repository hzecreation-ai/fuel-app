package app.fuel.engine.composition

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import kotlin.math.abs
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test

private const val Q84_EPS = 1e-6

// Favoris du constat de BUG-082 (mêmes identifiants que ProposalShortSessionQaTest).
private val W_GAUME = FuelItem("1", carbsGrams = 15.0)
private val W_ISO = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
private val W_ISO_SODIUM = FuelItem("3", carbsGrams = 30.0, sodiumMg = 200.0, waterMl = 750.0)
private val W_BAR = FuelItem("4", carbsGrams = 20.0)
private val W_BAR_SALTY = FuelItem("5", carbsGrams = 20.0, sodiumMg = 200.0)
private val W_WATER = FuelItem("6", carbsGrams = 0.0, waterMl = 750.0)
private val W_CASE = listOf(W_WATER, W_ISO, W_ISO_SODIUM, W_GAUME, W_BAR, W_BAR_SALTY)

/**
 * QA de BUG-084 (essai « glucides d'abord » relancé quand le sodium est hors zone) et de BUG-071 (raison dédiée quand
 * l'eau salée est écartée par la règle des 2 solides par heure) : chaleur, stock à 0, plusieurs barres salées, boisson
 * sucrée et salée seule, sortie longue de 4 h ; propriétés comparées au moteur d'avant ([LegacyPlanComposerBug084]).
 */
class ProposalBug084QaTest {
    private val composer = PlanComposer()
    private val legacy = LegacyPlanComposerBug084()
    private val parameters = EngineParameters.DEFAULT.composition

    private fun targets(
        minutes: Double,
        carbsPerHour: Double,
        temperature: Double = 38.0,
        humidity: Double = 80.0,
        profile: SweatProfile = SweatProfile.HEAVY,
        level: IntensityLevel = IntensityLevel.RACE
    ): CompositionTargets {
        val h = HydrationCalculator().calculate(
            HydrationInput(
                minutes,
                HydrationIntensity.Level(level),
                temperature,
                humidity,
                profile,
                SweatSaltiness.AVERAGE
            )
        ) as EngineResult.Success
        return CompositionTargets(minutes / 60.0, carbsPerHour, h.value)
    }

    private fun ok(result: EngineResult<PlanProposal>): PlanProposal {
        assertTrue(result is EngineResult.Success, "$result")
        return (result as EngineResult.Success).value
    }

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun inBand(value: Double, target: Double, lower: Double = 0.1) =
        value >= target * (1.0 - lower) - Q84_EPS && value <= target * 1.1 + Q84_EPS

    private fun sodiumScore(totals: PlanTotals, target: Double): Double =
        if (inBand(totals.sodiumMg, target, parameters.sodiumLowerTolerance)) 0.0 else abs(target - totals.sodiumMg)

    private fun solids(p: PlanProposal) =
        p.lines.filter { !it.item.isDrink && it.item.carbsGrams > 0.0 }.sumOf { it.quantity }

    /** Plafonds (R5), stock (050) et pas de 250 mL. */
    private fun assertSafe(p: PlanProposal, t: CompositionTargets, limits: Map<String, Double> = emptyMap()) {
        val hours = t.durationHours
        val totals = p.evaluation.totals
        val h = requireNotNull(t.hydration)
        val why = "${p.lines} $totals"
        assertTrue(totals.carbsGrams <= parameters.carbsSoftCapGramsPerHour * hours + Q84_EPS, "glucides $why")
        assertTrue(totals.waterMl <= h.step(StepId.WATER_CEILING)!! * hours + Q84_EPS, "eau $why")
        assertTrue(totals.sodiumMg <= h.parameters.maxSodiumMgPerHour * hours + Q84_EPS, "sodium $why")
        for (line in p.lines) {
            if (line.item.isDrink) {
                val steps = line.item.waterMl * line.quantity / parameters.drinkStepMl
                assertEquals(Math.round(steps).toDouble(), steps, 1e-6, "pas de 250 mL $why")
            }
            limits[line.item.id]?.let { assertTrue(line.quantity <= it + Q84_EPS, "stock $why") }
        }
    }

    /**
     * Conditions de BUG-084 par rapport au moteur d'avant : plan identique, ou glucides dans la zone avant et après,
     * eau pas plus loin, sodium strictement meilleur, au plus 2 solides par heure ou pas plus qu'avant.
     */
    private fun assertNeverWorse(favorites: List<FuelItem>, t: CompositionTargets, limits: Map<String, Double>) {
        val before = ok(legacy.proposePlan(favorites, t, limits))
        val after = ok(composer.proposePlan(favorites, t, limits))
        assertSafe(after, t, limits)
        if (before.quantities() == after.quantities()) return
        val hours = t.durationHours
        val h = requireNotNull(t.hydration)
        val carbsTarget = t.carbsGramsPerHour * hours
        val waterTarget = h.values.waterMlPerHour * hours
        val sodiumTarget = h.values.sodiumMgPerHour * hours
        val b = before.evaluation.totals
        val a = after.evaluation.totals
        val why = "avant ${before.lines} $b / après ${after.lines} $a"
        assertTrue(inBand(b.carbsGrams, carbsTarget) && inBand(a.carbsGrams, carbsTarget), why)
        assertTrue(abs(waterTarget - a.waterMl) <= abs(waterTarget - b.waterMl) + Q84_EPS, why)
        assertTrue(sodiumScore(a, sodiumTarget) < sodiumScore(b, sodiumTarget) - Q84_EPS, why)
        assertTrue(
            solids(after) / hours <= parameters.maxSolidsPerHourForDrinkSwap + Q84_EPS ||
                solids(after) <= solids(before) + Q84_EPS,
            why
        )
        if (ProposalIssue.UNIT_LIMIT_REACHED !in before.issues) {
            assertFalse(ProposalIssue.UNIT_LIMIT_REACHED in after.issues, why)
        }
    }

    // --- Chaleur ----------------------------------------------------------------------------------------------------

    /** Q-084-1 : chaleur extrême (45 °C, 98 %), 45 min : eau plate + barre salée, plafonds respectés. */
    @Test
    fun `Q-084-1 extreme heat 45 min - plain water and salty bar, under the caps`() {
        val t = targets(45.0, 19.0 / 0.75, temperature = 45.0, humidity = 98.0)
        val p = ok(composer.proposePlan(W_CASE, t))
        assertEquals(200.0, p.evaluation.totals.sodiumMg, Q84_EPS)
        assertTrue("3" !in p.quantities(), "${p.lines}")
        assertEquals(GaugeStatus.IN_RANGE, p.evaluation.gauge(Nutrient.CARBS)!!.status)
        assertNeverWorse(W_CASE, t, emptyMap())
    }

    /** Q-084-2 : chaleur, 2 h à 60 g/h : jamais moins bon qu'avant, plafonds respectés. */
    @Test
    fun `Q-084-2 heat 2 h at 60 g per hour - never worse than before`() {
        val t = targets(120.0, 60.0)
        assertNeverWorse(W_CASE, t, emptyMap())
        assertNeverWorse(W_CASE.reversed(), t, emptyMap())
        assertEquals(
            ok(composer.proposePlan(W_CASE, t)).quantities(),
            ok(composer.proposePlan(W_CASE.reversed(), t)).quantities()
        )
    }

    // --- Stock à 0 --------------------------------------------------------------------------------------------------

    /** Q-084-3 : eau plate à 0 en stock : l'essai BUG-084 ne la propose pas ; jamais moins bon qu'avant. */
    @Test
    fun `Q-084-3 plain water out of stock - never proposed`() {
        val t = targets(45.0, 19.0 / 0.75)
        val limits = mapOf("6" to 0.0)
        val p = ok(composer.proposePlan(W_CASE, t, limits))
        assertTrue("6" !in p.quantities(), "${p.lines}")
        assertNeverWorse(W_CASE, t, limits)
    }

    /** Q-084-4 : barre salée à 0 en stock, 55 min : la boisson sucrée et salée reste (comme avant). */
    @Test
    fun `Q-084-4 salty bar out of stock at 55 min - unchanged plan`() {
        val t = targets(55.0, 19.0 / (55.0 / 60.0))
        val limits = mapOf("5" to 0.0)
        val p = ok(composer.proposePlan(W_CASE, t, limits))
        assertEquals(ok(legacy.proposePlan(W_CASE, t, limits)).quantities(), p.quantities())
        assertTrue("5" !in p.quantities(), "${p.lines}")
    }

    /**
     * Q-071-1 : cas n° 1 de BUG-042 (ISO ta, eau salée, Protein bar), eau salée à 0 en stock. Le plan ne change pas
     * (l'eau salée n'y était pas) : la raison est la même qu'avec un stock suffisant (052), donc la raison dédiée.
     */
    @Test
    fun `Q-071-1 salty water out of stock - same plan, same reason as without stock`() {
        val t =
            CompositionTargets(
                3.0,
                167.0 / 3.0,
                targets(180.0, 0.0, 20.0, 50.0, SweatProfile.MEDIUM, IntensityLevel.EASY).hydration
            )
        val iso = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
        val salted = FuelItem("7", carbsGrams = 0.0, sodiumMg = 300.0, waterMl = 500.0)
        val bar = FuelItem("4", carbsGrams = 20.0)
        val free = ok(composer.proposePlan(listOf(iso, salted, bar), t))
        assertEquals(
            listOf(ProposalIssue.WATER_ABOVE_TARGET, ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS),
            free.issues
        )
        val limited = ok(composer.proposePlan(listOf(iso, salted, bar), t, mapOf("7" to 0.0)))
        assertEquals(free.quantities(), limited.quantities())
        assertEquals(free.issues, limited.issues)
    }

    // --- Plusieurs barres salées ------------------------------------------------------------------------------------

    /** Q-084-5 : deux barres salées (200 et 350 mg) : la plus salée, plus proche de la cible (479 mg), est choisie. */
    @Test
    fun `Q-084-5 several salty bars - the one closest to the sodium target`() {
        val t = targets(45.0, 19.0 / 0.75)
        val salty350 = FuelItem("8", carbsGrams = 20.0, sodiumMg = 350.0)
        val favorites = W_CASE + salty350
        val p = ok(composer.proposePlan(favorites, t))
        assertEquals(350.0, p.evaluation.totals.sodiumMg, Q84_EPS)
        assertEquals(1.0, p.quantities()["8"])
        assertEquals(p.quantities(), ok(composer.proposePlan(favorites.reversed(), t)).quantities())
        assertNeverWorse(favorites, t, emptyMap())
    }

    /** Q-084-6 : deux barres salées identiques : choix déterministe (identifiant), quel que soit l'ordre. */
    @Test
    fun `Q-084-6 two identical salty bars - deterministic choice`() {
        val t = targets(45.0, 19.0 / 0.75)
        val twin = FuelItem("0", carbsGrams = 20.0, sodiumMg = 200.0)
        val favorites = W_CASE + twin
        val p = ok(composer.proposePlan(favorites, t))
        assertEquals(200.0, p.evaluation.totals.sodiumMg, Q84_EPS)
        assertEquals(p.quantities(), ok(composer.proposePlan(favorites.reversed(), t)).quantities())
        assertEquals(p, ok(composer.proposePlan(favorites, t)))
    }

    // --- Boisson sucrée et salée seule ------------------------------------------------------------------------------

    /** Q-084-7 : seule une boisson sucrée et salée (avec ou sans eau plate) : plan inchangé par rapport à avant. */
    @Test
    fun `Q-084-7 only a salty sugary drink - unchanged plan`() {
        for (minutes in listOf(30.0, 45.0, 90.0, 240.0)) {
            val t = targets(minutes, 19.0 / (minutes / 60.0))
            for (favorites in listOf(listOf(W_ISO_SODIUM), listOf(W_WATER, W_ISO_SODIUM))) {
                val before = ok(legacy.proposePlan(favorites, t))
                val after = ok(composer.proposePlan(favorites, t))
                assertEquals(before.quantities(), after.quantities(), "$minutes min $favorites")
                assertEquals(before.issues, after.issues, "$minutes min $favorites")
            }
        }
    }

    // --- Sortie longue de 4 h ---------------------------------------------------------------------------------------

    /** Q-084-8 : 4 h, chaleur et tempéré, 40 à 90 g/h : jamais moins bon qu'avant, au plus 2 solides/h ou pas plus. */
    @Test
    fun `Q-084-8 long ride of 4 h - never worse than before`() {
        for (carbs in listOf(40.0, 60.0, 90.0)) {
            for (hot in listOf(true, false)) {
                val t = if (hot) {
                    targets(240.0, carbs)
                } else {
                    targets(240.0, carbs, 20.0, 50.0, SweatProfile.MEDIUM, IntensityLevel.TEMPO)
                }
                assertNeverWorse(W_CASE, t, emptyMap())
                assertNeverWorse(W_CASE, t, mapOf("5" to 3.0))
                assertNeverWorse(W_CASE + FuelItem("9", carbsGrams = 0.0, sodiumMg = 250.0), t, emptyMap())
            }
        }
    }

    // --- Propriétés ---------------------------------------------------------------------------------------------

    private fun Random.item(id: String): FuelItem = when (nextInt(5)) {
        0 -> FuelItem(id, nextInt(5, 61).toDouble(), if (nextBoolean()) nextInt(1, 11) * 50.0 else 0.0, 500.0)
        1 -> FuelItem(id, 0.0, if (nextBoolean()) nextInt(1, 9) * 50.0 else 0.0, listOf(500.0, 750.0)[nextInt(2)])
        2 -> FuelItem(id, 0.0, nextInt(1, 6) * 100.0)
        else -> FuelItem(id, nextInt(10, 51).toDouble(), if (nextBoolean()) nextInt(1, 9) * 50.0 else 0.0)
    }

    private class Draw(
        val favorites: List<FuelItem>,
        val targets: CompositionTargets,
        val limits: Map<String, Double>
    ) {
        override fun toString() = "$favorites ${targets.durationHours} h ${targets.carbsGramsPerHour} g/h stock $limits"
    }

    private val draws: List<Draw> by lazy {
        val random = Random(8471)
        List(1_500) {
            val favorites = List(random.nextInt(2, 7)) { random.item("q$it") }
            val minutes = listOf(30.0, 45.0, 60.0, 120.0, 180.0, 240.0)[random.nextInt(6)]
            val t = targets(
                minutes,
                listOf(20.0, 40.0, 60.0, 90.0)[random.nextInt(4)],
                random.nextInt(5, 46).toDouble(),
                random.nextInt(20, 99).toDouble(),
                SweatProfile.entries[random.nextInt(SweatProfile.entries.size)],
                IntensityLevel.entries[random.nextInt(IntensityLevel.entries.size)]
            )
            val limits = if (random.nextBoolean()) {
                favorites.filter { random.nextBoolean() }.associate { it.id to random.nextInt(0, 4).toDouble() }
            } else {
                emptyMap()
            }
            Draw(favorites, t, limits)
        }
    }

    /** Q-084-P2 : tirages (chaleur à 45 °C, 30 min à 4 h, stock) : jamais moins bon qu'avant BUG-084. */
    @Test
    fun `Q-084-P2 never worse than before on random draws`() {
        for (d in draws) assertNeverWorse(d.favorites, d.targets, d.limits)
    }

    /**
     * Q-071-P1 : la raison dédiée n'apparaît qu'avec le sodium sous sa zone, au moins deux boissons en favori (échange
     * possible), et jamais en même temps que la raison générique.
     */
    @Test
    fun `Q-071-P1 the dedicated reason only when the sodium is below its zone`() {
        for (d in draws) {
            val p = ok(composer.proposePlan(d.favorites, d.targets, d.limits))
            if (ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS !in p.issues) continue
            val why = "$d -> ${p.lines} ${p.issues}"
            assertEquals(GaugeStatus.BELOW, p.evaluation.gauge(Nutrient.SODIUM)!!.status, why)
            assertTrue(d.favorites.count { it.isDrink } >= 2, why)
            assertFalse(ProposalIssue.SODIUM_TARGET_NOT_REACHED in p.issues, why)
        }
    }

    /**
     * BUG-090 : le texte de la raison dédiée parle de « ta boisson salée » ; elle ne doit donc apparaître que si un
     * favori boisson contient du sodium. Ici (cas n° 1 de BUG-042 avec une eau plate et une barre salée de 100 mg),
     * aucune boisson n'est salée : c'est l'eau plate + plus de barres salées qui est écartée par la règle des solides.
     */
    @Disabled("BUG-090")
    @Test
    fun `BUG-090 no salty drink - the dedicated reason must not talk about a salty drink`() {
        val t = CompositionTargets(
            3.0,
            167.0 / 3.0,
            targets(180.0, 0.0, 20.0, 50.0, SweatProfile.MEDIUM, IntensityLevel.EASY).hydration
        )
        val iso = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
        val water = FuelItem("6", carbsGrams = 0.0, waterMl = 500.0)
        val saltyBar = FuelItem("4", carbsGrams = 20.0, sodiumMg = 100.0)
        val p = ok(composer.proposePlan(listOf(iso, water, saltyBar), t))
        assertEquals(600.0, p.evaluation.totals.sodiumMg, Q84_EPS)
        assertFalse(ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS in p.issues, "${p.issues}")
    }

    /** BUG-090 (tirages) : raison dédiée seulement avec une boisson salée en favori. */
    @Disabled("BUG-090")
    @Test
    fun `BUG-090 the dedicated reason only with a salty drink favorite`() {
        for (d in draws) {
            val p = ok(composer.proposePlan(d.favorites, d.targets, d.limits))
            if (ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS !in p.issues) continue
            assertTrue(d.favorites.any { it.isDrink && it.sodiumMg > 0.0 }, "$d -> ${p.lines} ${p.issues}")
        }
    }

    /**
     * Q-071-P2 (052) : quand le stock ne change pas le plan, il ne change pas non plus la raison sodium (hors motif
     * « nombre maximal de produits »).
     */
    @Test
    fun `Q-071-P2 a stock that does not change the plan does not change the sodium reason`() {
        val sodiumReasons = setOf(
            ProposalIssue.SODIUM_TARGET_NOT_REACHED,
            ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS,
            ProposalIssue.SODIUM_FAVORITE_NOT_USABLE,
            ProposalIssue.NO_SODIUM_FAVORITE
        )
        var compared = 0
        for (d in draws.filter { it.limits.isNotEmpty() }) {
            val limited = ok(composer.proposePlan(d.favorites, d.targets, d.limits))
            val free = ok(composer.proposePlan(d.favorites, d.targets))
            if (limited.quantities() != free.quantities()) continue
            compared++
            assertEquals(
                free.issues.filter { it in sodiumReasons },
                limited.issues.filter { it in sodiumReasons },
                "$d -> ${limited.lines}"
            )
        }
        assertTrue(compared > 0)
    }
}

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

private const val QW_EPS = 1e-6
private const val QW_DRAWS = 3_000
private const val QW_WARMUP = 20
private const val QW_RUNS = 30
private const val QW_REQUIREMENT_MS = 100.0

// BUG-176 : avec le conseil, la proposition ne doit pas être plus lente que celle du moteur d'avant le 055 (mesuré en
// local le 03/12/2026, mesures alternées : rapport 0,46 à 0,47). Contrôle valable sur toute machine, CI comprise.
private const val QW_MAX_RATIO_TO_LEGACY = 1.0
private const val QW_NANOS_PER_MILLI = 1_000_000.0

// Favoris du constat de BUG-082 (identifiants numériques, comme dans l'appli), sans eau plate.
private val QW_GAUME = FuelItem("1", carbsGrams = 15.0)
private val QW_ISO = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
private val QW_ISO_SODIUM = FuelItem("3", carbsGrams = 30.0, sodiumMg = 200.0, waterMl = 750.0)
private val QW_BAR = FuelItem("4", carbsGrams = 20.0)
private val QW_BAR_SALTY = FuelItem("5", carbsGrams = 20.0, sodiumMg = 200.0)
private val QW_WATER = FuelItem("6", carbsGrams = 0.0, waterMl = 750.0)
private val QW_WATER_500 = FuelItem("6", carbsGrams = 0.0, waterMl = 500.0)
private val QW_TAILWIND = FuelItem("7", carbsGrams = 25.0, sodiumMg = 300.0, waterMl = 500.0)
private val QW_NO_WATER = listOf(QW_ISO, QW_ISO_SODIUM, QW_GAUME, QW_BAR, QW_BAR_SALTY)

/** CI GitHub Actions (variable `CI=true`) : machines partagées, temps absolus non représentatifs du téléphone. */
private fun qwOnCi(): Boolean = System.getenv("CI").equals("true", ignoreCase = true)

private fun qwHydration(minutes: Double, hot: Boolean): HydrationResult = (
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

private fun qwTargets(minutes: Double, carbsPerHour: Double, hot: Boolean = false) =
    CompositionTargets(minutes / 60.0, carbsPerHour, qwHydration(minutes, hot))

/** Vrai si l'une des trois variantes du conseil « eau plate » (055) figure dans les raisons. */
private fun List<ProposalIssue>.hasAdvice(): Boolean = any { it.isPlainWaterAdvice }

/**
 * Ticket 055, revue et QA : conseil « ajoute de l'eau à tes favoris ». Différentiel avec le moteur d'avant le ticket
 * ([LegacyPlanComposerTicket055]) pour CA3, cas limites (chaleur, sortie longue, plusieurs boissons sucrées, stock,
 * aucun favori), coût en performance, et défauts BUG-093 / BUG-094 (corrigés, tests réactivés).
 */
class ProposalPlainWaterAdviceQaTest {
    private val composer = PlanComposer()

    private fun ok(result: EngineResult<PlanProposal>): PlanProposal = (result as EngineResult.Success).value

    private fun propose(
        favorites: List<FuelItem>,
        targets: CompositionTargets,
        limits: Map<String, Double> = emptyMap()
    ): PlanProposal = ok(composer.proposePlan(favorites, targets, limits))

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun PlanProposal.status(nutrient: Nutrient) = evaluation.gauge(nutrient)?.status

    private fun PlanProposal.outOfZone() =
        status(Nutrient.CARBS) != GaugeStatus.IN_RANGE || status(Nutrient.SODIUM) != GaugeStatus.IN_RANGE

    private fun PlanProposal.sugaryDrink() = lines.any { it.item.isDrink && it.item.carbsGrams > 0.0 }

    // --- CA3 : différentiel avec le moteur d'avant le ticket ---

    /**
     * Q-055-1 (CA3) : sur 3 000 tirages (20 min à 10 h, chaleur ou non, sans estimation hydratation parfois, stock
     * limité une fois sur deux, eau plate en favori parfois), lignes, totaux et jauges sont **exactement** ceux du moteur
     * d'avant ; les raisons aussi, à la seule différence du conseil, toujours en dernier et au plus une fois.
     */
    @Test
    fun `Q-055-1 CA3 the plan never changes, only the advice is added`() {
        val legacy = LegacyPlanComposerTicket055()
        val random = Random(551)
        var given = 0
        repeat(QW_DRAWS) { run ->
            val favorites = (1..random.nextInt(0, 7)).map { i ->
                val drink = random.nextInt(3) == 0
                FuelItem(
                    id = "$i",
                    carbsGrams = listOf(0.0, 0.0, 10.0, 20.0, 25.0, 30.0, 40.0).random(random),
                    sodiumMg = listOf(0.0, 0.0, 50.0, 200.0, 300.0).random(random),
                    waterMl = if (drink) listOf(500.0, 750.0).random(random) else 0.0
                )
            }.filter { it.carbsGrams > 0.0 || it.sodiumMg > 0.0 || it.isDrink }
            val minutes = random.nextInt(20, 601).toDouble()
            val hot = random.nextBoolean()
            val carbsPerHour = random.nextInt(0, 100).toDouble()
            val targets = if (random.nextInt(8) == 0) {
                CompositionTargets(minutes / 60.0, carbsPerHour)
            } else {
                qwTargets(minutes, carbsPerHour, hot)
            }
            val limits = if (random.nextBoolean()) {
                favorites.filter { random.nextBoolean() }.associate { it.id to random.nextInt(0, 4).toDouble() }
            } else {
                emptyMap()
            }
            val before = ok(legacy.proposePlan(favorites, targets, limits))
            val after = propose(favorites, targets, limits)
            val why = "run $run, $minutes min, hot=$hot, $carbsPerHour g/h, $favorites $limits -> ${after.issues}"
            assertEquals(before.lines, after.lines, why)
            assertEquals(before.evaluation, after.evaluation, why)
            assertEquals(before.issues, after.issues.filterNot { it.isPlainWaterAdvice }, why)
            assertTrue(after.issues.count { it.isPlainWaterAdvice } <= 1, why)
            if (after.issues.hasAdvice()) {
                given++
                assertTrue(after.issues.last().isPlainWaterAdvice, why)
                assertTrue(favorites.none { it.isPlainWater }, why)
                assertTrue(after.sugaryDrink(), why)
                assertTrue(after.outOfZone(), why)
                assertTrue(targets.hydration != null, why)
            }
        }
        assertTrue(given > 50, "conseil donné $given fois")
    }

    // --- Chaleur ---

    /**
     * Q-055-2 : 1 h à la chaleur (course, 38 °C, 80 %, sueur abondante), 30 g/h : ISO ta sodium 750 mL seul (30 g,
     * 750 mL sur 1 200, 200 mg sur 1 020). Avec une eau plate de 500 mL, le plan deviendrait ISO ta sodium 250 mL +
     * Protein bar X + EAU 750 mL : sodium 267 mg, écart à la zone (816 mg) de 616 à 549 mg, soit − 11 %. Ce n'est pas un
     * gain qui compte (≥ 25 %, décision du porteur) : pas de conseil.
     */
    @Test
    fun `Q-055-2 heat - one hour, a small sodium gain gives no advice`() {
        val targets = qwTargets(60.0, 30.0, hot = true)
        val p = propose(QW_NO_WATER, targets)
        assertEquals(mapOf("3" to 1.0), p.quantities())
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
        val q = propose(QW_NO_WATER + QW_WATER_500, targets)
        assertTrue(q.lines.any { it.item == QW_WATER_500 }, "${q.lines}")
        assertEquals(800.0 / 3.0, q.evaluation.totals.sodiumMg, QW_EPS)
        assertFalse(q.issues.hasAdvice(), "${q.issues}")
    }

    /** Q-055-3 : chaleur, boissons sucrées seules en favori, glucides dans la zone, pas de solide salé : pas de conseil. */
    @Test
    fun `Q-055-3 heat - sugary drinks only, carbs in zone, no advice`() {
        val p = propose(listOf(QW_ISO, QW_ISO_SODIUM), qwTargets(90.0, 40.0, hot = true))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    // --- Sortie longue ---

    /** Q-055-4 : sortie longue de 6 h à 20 °C, 70 g/h : glucides et sodium dans leur zone, pas de conseil. */
    @Test
    fun `Q-055-4 long ride in zone - no advice`() {
        val p = propose(QW_NO_WATER, qwTargets(360.0, 70.0))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.SODIUM))
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /**
     * Q-055-5 : 10 h à la chaleur, 80 g/h : ISO ta sodium 11 L + 19 Gaume, sodium 2 933 mg sur 10 200. Une eau plate de
     * 500 mL ne change pas le plan (BUG-093) : pas de conseil ; le plan reste celui du moteur d'avant.
     */
    @Test
    fun `Q-055-5 very long hot ride - no advice when water would change nothing`() {
        val targets = qwTargets(600.0, 80.0, hot = true)
        val p = propose(QW_NO_WATER, targets)
        assertEquals(p.lines, ok(LegacyPlanComposerTicket055().proposePlan(QW_NO_WATER, targets)).lines)
        assertEquals(11_000.0, p.evaluation.totals.waterMl, QW_EPS)
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
        assertEquals(p.lines, propose(QW_NO_WATER + QW_WATER_500, targets).lines)
    }

    // --- Plusieurs boissons sucrées ---

    /**
     * Q-055-6 : trois boissons sucrées (ISO, ISO ta sodium, Tailwind 500 mL) et un solide, 55 min : Tailwind ½ bidon,
     * glucides et sodium sous leur zone, mais aucun solide salé utile : pas de conseil (il serait faux).
     */
    @Test
    fun `Q-055-6 several sugary drinks, water would not help - no advice`() {
        val p = propose(listOf(QW_ISO, QW_ISO_SODIUM, QW_TAILWIND, QW_GAUME), qwTargets(55.0, 20.0))
        assertEquals(mapOf("7" to 0.5), p.quantities())
        assertTrue(p.outOfZone())
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /** Q-055-7 : plusieurs boissons sucrées, 3 h à 20 °C : ISO + barres salées, eau au-dessus, pas de conseil. */
    @Test
    fun `Q-055-7 several sugary drinks on a long ride - no advice when carbs and sodium are in zone`() {
        val p = propose(listOf(QW_ISO, QW_ISO_SODIUM, QW_TAILWIND, QW_GAUME, QW_BAR_SALTY), qwTargets(180.0, 60.0))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    // --- Stock ---

    /** Q-055-8 : eau plate seule en stock (tous les autres favoris à 0) : EAU 250 mL, aucun conseil. */
    @Test
    fun `Q-055-8 only plain water in stock - no advice`() {
        val limits = QW_NO_WATER.associate { it.id to 0.0 }
        val p = propose(QW_NO_WATER + QW_WATER, qwTargets(55.0, 20.7), limits)
        assertEquals(mapOf("6" to 250.0 / 750.0), p.quantities())
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /** Q-055-9 : une eau plate seule en favori : pas de boisson sucrée, pas de conseil. */
    @Test
    fun `Q-055-9 plain water as the only favorite - no advice`() {
        val p = propose(listOf(QW_WATER), qwTargets(120.0, 60.0))
        assertTrue(ProposalIssue.NO_CARB_FAVORITE in p.issues, "${p.issues}")
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    /**
     * Q-055-10 : le favori qui aiderait (gel salé de 10 g) est à 0 en stock : pas de conseil ; avec 1 gel en stock, le
     * conseil revient. Le plan est le même dans les deux cas (ISO ta sodium 250 mL).
     */
    @Test
    fun `Q-055-10 the helpful favorite out of stock hides the advice`() {
        val gel = FuelItem("8", carbsGrams = 10.0, sodiumMg = 200.0)
        val targets = qwTargets(55.0, 10.7 / (55.0 / 60.0))
        val empty = propose(QW_NO_WATER + gel, targets, mapOf("8" to 0.0))
        val one = propose(QW_NO_WATER + gel, targets, mapOf("8" to 1.0))
        assertEquals(empty.lines, one.lines)
        assertFalse(empty.issues.hasAdvice(), "${empty.issues}")
        assertTrue(one.issues.hasAdvice(), "${one.issues}")
    }

    /** Q-055-11 : les boissons sucrées à 0 en stock : plus de boisson sucrée au plan, pas de conseil. */
    @Test
    fun `Q-055-11 sugary drinks out of stock - no advice`() {
        val p = propose(QW_NO_WATER, qwTargets(55.0, 19.0 / (55.0 / 60.0)), mapOf("2" to 0.0, "3" to 0.0))
        assertFalse(p.sugaryDrink(), "${p.lines}")
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    // --- Aucun favori ---

    /** Q-055-12 : aucun favori, ou des solides seulement : pas de conseil, pas d'erreur. */
    @Test
    fun `Q-055-12 no favorite or solids only - no advice`() {
        val none = propose(emptyList(), qwTargets(120.0, 60.0))
        assertTrue(none.lines.isEmpty())
        assertEquals(
            listOf(ProposalIssue.NO_DRINK_FAVORITE, ProposalIssue.NO_CARB_FAVORITE, ProposalIssue.NO_SODIUM_FAVORITE),
            none.issues
        )
        val solids = propose(listOf(QW_GAUME, QW_BAR_SALTY), qwTargets(120.0, 60.0))
        assertFalse(solids.issues.hasAdvice(), "${solids.issues}")
    }

    /** Q-055-13 : pas de cible de glucides (0 g/h) : boissons sucrées écartées, pas de conseil. */
    @Test
    fun `Q-055-13 no carbs target - no advice`() {
        val p = propose(QW_NO_WATER, qwTargets(120.0, 0.0))
        assertFalse(p.sugaryDrink(), "${p.lines}")
        assertFalse(p.issues.hasAdvice(), "${p.issues}")
    }

    // --- Performance (seuils du ticket 020) ---

    /**
     * Q-055-14 : pire cas du conseil. 40 favoris sans eau plate (boissons sucrées, solides, pastilles), stock renseigné
     * pour tous (plan limité + plan sans limite + plan avec l'eau fictive), 8 h à la chaleur, 90 g/h. Les conditions 1 à
     * 4 sont réunies, donc le plan avec l'eau fictive est calculé. Médiane ≤ celle du moteur d'avant (partout)
     * et ≤ 100 ms (ENF-9, hors CI : BUG-176).
     */
    @Test
    fun `Q-055-14 worst case of the advice stays under 100 ms`() {
        val items = (0 until 40).map { i ->
            when (i % 4) {
                0 -> FuelItem("gel$i", carbsGrams = 20.0 + i, fructoseRatio = 0.8)
                1 -> FuelItem("bar$i", carbsGrams = 30.0 + i, sodiumMg = 120.0)
                2 -> FuelItem("drink$i", carbsGrams = 30.0, sodiumMg = 100.0, waterMl = 500.0, fructoseRatio = 0.5)
                else -> FuelItem("iso$i", carbsGrams = 40.0, waterMl = 750.0)
            }
        }
        val limits = items.associate { it.id to 30.0 }
        val targets = qwTargets(480.0, 90.0, hot = true)
        val p = propose(items, targets, limits)
        assertTrue(items.none { it.isPlainWater })
        assertTrue(p.sugaryDrink() && p.outOfZone(), "conditions 1 à 4 : ${p.issues}")
        val legacy = LegacyPlanComposerTicket055()
        // BUG-176 : mesures alternées (moteur actuel, moteur d'avant) pour que les deux subissent la même charge.
        val timings = interleavedTimings(
            { check(composer.proposePlan(items, targets, limits) is EngineResult.Success) },
            { check(legacy.proposePlan(items, targets, limits) is EngineResult.Success) }
        )
        val now = timings.firstMedianMs
        val ci = qwOnCi()
        println(
            "Q-055-14 proposition, 40 favoris, stock, conseil évalué : médiane %.2f ms (avant 055 : %.2f ms, rapport %.2f)%s"
                .format(
                    now,
                    timings.secondMedianMs,
                    timings.ratio,
                    if (ci) " — CI : seuil absolu non vérifié" else ""
                )
        )
        // Rapport au moteur d'avant : indépendant de la vitesse de la machine, vérifié partout (CI comprise).
        // BUG-194 : médiane des rapports de chaque paire mesurée coup sur coup (même charge pour les deux moteurs), et
        // non plus rapport de deux médianes prises sur toute la série, qu'une rafale de charge peut décaler.
        assertTrue(
            timings.ratio <= QW_MAX_RATIO_TO_LEGACY,
            "rapport médian ${timings.ratio} > $QW_MAX_RATIO_TO_LEGACY (moteur d'avant : ${timings.secondMedianMs} ms)"
        )
        // Seuil absolu d'ENF-9 (téléphone) : vérifié en local, pas sur les machines partagées de la CI (BUG-176).
        if (!ci) assertTrue(now <= QW_REQUIREMENT_MS, "médiane $now ms > $QW_REQUIREMENT_MS ms (ENF-9)")
    }

    /** Médianes des deux séries et médiane des rapports `first / second` de chaque paire (BUG-194). */
    private class Timings(val firstMedianMs: Double, val secondMedianMs: Double, val ratio: Double)

    /** [first] et [second] mesurés en alternance, paire par paire, après une chauffe commune. */
    private fun interleavedTimings(first: () -> Unit, second: () -> Unit): Timings {
        repeat(QW_WARMUP) {
            first()
            second()
        }
        val a = mutableListOf<Double>()
        val b = mutableListOf<Double>()
        repeat(QW_RUNS) {
            a += timeMs(first)
            b += timeMs(second)
        }
        val ratios = a.zip(b) { x, y -> x / y }
        return Timings(a.sorted()[QW_RUNS / 2], b.sorted()[QW_RUNS / 2], ratios.sorted()[QW_RUNS / 2])
    }

    private fun timeMs(block: () -> Unit): Double {
        val start = System.nanoTime()
        block()
        return (System.nanoTime() - start) / QW_NANOS_PER_MILLI
    }

    // --- Défauts trouvés en revue (BUG-093, BUG-094), corrigés ---

    /**
     * BUG-093 : 2 h à la chaleur, 60 g/h, favoris du constat. Avant la correction, le conseil était donné, puis une EAU
     * ajoutée laissait le plan inchangé. Le conseil est maintenant sondé avec une eau plate de 500 mL rangée comme une
     * eau ajoutée après coup : ici, elle ne change pas le plan, donc pas de conseil.
     */
    @Test
    fun `BUG-093 no advice when a real plain water would not change the plan`() {
        val targets = qwTargets(120.0, 60.0, hot = true)
        val before = propose(QW_NO_WATER, targets)
        assertFalse(before.issues.hasAdvice(), "${before.issues}")
        for (water in listOf(QW_WATER_500, QW_WATER)) {
            assertEquals(before.lines, propose(QW_NO_WATER + water, targets).lines, "$water")
        }
    }

    /**
     * BUG-093 : le conseil, quand il est donné (CA1 du ticket, 55 min), est tenu avec une vraie EAU de 500 mL : le plan
     * change, contient l'eau, les jauges citées rentrent dans leur zone, et le conseil disparaît.
     */
    @Test
    fun `BUG-093 the advice is kept with a real 500 mL plain water`() {
        val targets = qwTargets(55.0, 19.0 / (55.0 / 60.0))
        val before = propose(QW_NO_WATER, targets)
        assertEquals(ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS_AND_SODIUM, before.issues.last(), "${before.issues}")
        val after = propose(QW_NO_WATER + QW_WATER_500, targets)
        assertEquals(mapOf("5" to 1.0, "6" to 0.5), after.quantities())
        assertEquals(GaugeStatus.IN_RANGE, after.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.IN_RANGE, after.status(Nutrient.SODIUM))
        assertFalse(after.issues.hasAdvice(), "${after.issues}")
    }

    /**
     * BUG-094 : une eau minérale peu salée (5 mg de sodium par bidon de 500 mL, soit 10 mg/L ≤ 50 mg/L) est une eau
     * plate : avec elle en favori, 45 min à 20 °C, 30 g/h, pas de conseil. À 60 mg/L, ce n'est plus une eau plate.
     */
    @Test
    fun `BUG-094 no advice to add water when a low-sodium water is a favorite`() {
        val mineral = FuelItem("6", carbsGrams = 0.0, sodiumMg = 5.0, waterMl = 500.0)
        assertTrue(mineral.isPlainWater)
        assertTrue(FuelItem("6", carbsGrams = 0.0, sodiumMg = 25.0, waterMl = 500.0).isPlainWater)
        assertFalse(FuelItem("6", carbsGrams = 0.0, sodiumMg = 30.0, waterMl = 500.0).isPlainWater)
        val p = propose(QW_NO_WATER + mineral, qwTargets(45.0, 30.0))
        assertFalse(p.issues.hasAdvice(), "${p.lines} ${p.issues}")
    }

    /**
     * Mesure de BUG-093 : sur des tirages où le conseil est donné, une vraie eau plate de 500 mL ajoutée aux favoris
     * (identifiant suivant, comme dans l'appli) change **toujours** le plan et le conseil disparaît. Les volumes 750 et
     * 1 000 mL sont mesurés pour information.
     */
    @Test
    fun `BUG-093 measure - following the advice with a 500 mL water always changes the plan`() {
        for (volume in listOf(500.0, 750.0, 1_000.0)) {
            val random = Random(11)
            var given = 0
            var unchanged = 0
            repeat(QW_DRAWS) {
                val n = random.nextInt(1, 7)
                val favorites = (1..n).map { i ->
                    val drink = random.nextInt(3) == 0
                    FuelItem(
                        "$i",
                        listOf(0.0, 10.0, 20.0, 25.0, 30.0, 40.0).random(random),
                        listOf(0.0, 0.0, 100.0, 200.0, 300.0).random(random),
                        if (drink) listOf(500.0, 750.0).random(random) else 0.0
                    )
                }.filter { it.carbsGrams > 0.0 || it.sodiumMg > 0.0 || it.isDrink }
                val minutes = random.nextInt(30, 360).toDouble()
                val hot = random.nextBoolean()
                val targets = qwTargets(minutes, random.nextInt(20, 100).toDouble(), hot)
                val p = propose(favorites, targets)
                if (p.issues.hasAdvice()) {
                    given++
                    val water = FuelItem("${n + 1}", carbsGrams = 0.0, waterMl = volume)
                    if (propose(favorites + water, targets).lines == p.lines) unchanged++
                }
            }
            println("BUG-093 eau de $volume mL : conseil $given fois, plan inchangé $unchanged fois")
            assertTrue(given > 0, "conseil jamais donné")
            if (volume == 500.0) assertEquals(0, unchanged)
        }
    }
}

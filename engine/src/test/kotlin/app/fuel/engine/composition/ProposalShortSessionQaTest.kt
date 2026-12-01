package app.fuel.engine.composition

import app.fuel.engine.CompositionParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.HydrationResult
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val QS_EPS = 1e-6
private const val QS_RUNS = 2_500

// Favoris du constat de BUG-082 (porteur, S25, 01/12/2026).
private val Q_GAUME = FuelItem("1", carbsGrams = 15.0)
private val Q_ISO = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
private val Q_ISO_SODIUM = FuelItem("3", carbsGrams = 30.0, sodiumMg = 200.0, waterMl = 750.0)
private val Q_BAR = FuelItem("4", carbsGrams = 20.0)
private val Q_BAR_SALTY = FuelItem("5", carbsGrams = 20.0, sodiumMg = 200.0)
private val Q_WATER = FuelItem("6", carbsGrams = 0.0, waterMl = 750.0)
private val Q_CASE = listOf(Q_WATER, Q_ISO, Q_ISO_SODIUM, Q_GAUME, Q_BAR, Q_BAR_SALTY)

/**
 * BUG-082, QA : sorties de 20, 30 et 45 min, sans favori d'eau, seule boisson sucrée, chaleur ; propriétés (plafonds,
 * pas de 250 mL et stock jamais dépassés, déterminisme ; jamais pire qu'avant hors sortie courte, référence
 * [LegacyPlanComposerBug082] ; en sortie courte, l'eau jamais plus loin de sa cible qu'avec les paramètres v5).
 */
class ProposalShortSessionQaTest {
    private val composer = PlanComposer()
    private val legacy = LegacyPlanComposerBug082()
    private val v5 = LegacyPlanComposerBug082(CompositionParameters(minDrinkPlanMinutes = 60.0))
    private val parameters = EngineParameters.DEFAULT.composition

    private fun hydration(minutes: Double, hot: Boolean = false): HydrationResult = (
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
    private fun targets(minutes: Double, hot: Boolean = false) =
        CompositionTargets(minutes / 60.0, 19.0 / (minutes / 60.0), hydration(minutes, hot))

    private fun ok(result: EngineResult<PlanProposal>): PlanProposal {
        assertTrue(result is EngineResult.Success, "$result")
        return (result as EngineResult.Success).value
    }

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun PlanProposal.status(nutrient: Nutrient) = evaluation.gauge(nutrient)!!.status

    /** Plafonds de la proposition (R5) et pas de 250 mL par boisson. */
    private fun assertSafe(p: PlanProposal, t: CompositionTargets, why: String) {
        val hours = t.durationHours
        val totals = p.evaluation.totals
        val h = t.hydration
        val waterCeiling = (h?.step(StepId.WATER_CEILING) ?: parameters.fallbackMaxWaterMlPerHour) * hours
        val sodiumCap = (h?.parameters?.maxSodiumMgPerHour ?: parameters.fallbackMaxSodiumMgPerHour) * hours
        assertTrue(totals.carbsGrams <= parameters.carbsSoftCapGramsPerHour * hours + QS_EPS, "glucides $why")
        assertTrue(totals.waterMl <= waterCeiling + QS_EPS, "eau $why")
        assertTrue(totals.sodiumMg <= sodiumCap + QS_EPS, "sodium $why")
        for (line in p.lines.filter { it.item.isDrink }) {
            val steps = line.item.waterMl * line.quantity / parameters.drinkStepMl
            assertEquals(steps.roundToLong().toDouble(), steps, 1e-6, "pas de 250 mL $why")
        }
    }

    @Test
    fun `20 min - no drink fits under the advised ceiling, the reason says it`() {
        val t = targets(20.0)
        val p = ok(composer.proposePlan(Q_CASE, t))
        assertEquals(0.0, p.evaluation.totals.waterMl, QS_EPS)
        // Décision du porteur (recette PO, point 4) : raison neutre et jauge Eau neutre, pas « Eau sous la cible ».
        assertTrue(ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST in p.issues, "${p.issues}")
        assertFalse(ProposalIssue.WATER_TARGET_NOT_REACHED in p.issues, "${p.issues}")
        assertEquals(GaugeStatus.BY_THIRST, p.status(Nutrient.WATER))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertSafe(p, t, "${p.lines}")
    }

    @Test
    fun `30 min - 250 mL is above the advised ceiling of a medium sweater, no drink`() {
        val t = targets(30.0)
        assertEquals(240.0, t.hydration!!.step(StepId.WATER_CEILING)!! * 0.5, QS_EPS)
        val p = ok(composer.proposePlan(Q_CASE, t))
        assertEquals(mapOf("5" to 1.0), p.quantities())
        assertEquals(listOf(ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST), p.issues)
        assertEquals(GaugeStatus.BY_THIRST, p.status(Nutrient.WATER))
    }

    @Test
    fun `30 min in the heat - salty bar and plain water, exactly 2 solids per hour`() {
        val t = targets(30.0, hot = true)
        val p = ok(composer.proposePlan(Q_CASE, t))
        assertEquals(mapOf("5" to 1.0, "6" to 250.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertSafe(p, t, "${p.lines}")
    }

    @Test
    fun `45 min - salty bar and plain water, water a bit above its target is explained`() {
        val t = targets(45.0)
        val p = ok(composer.proposePlan(Q_CASE, t))
        assertEquals(mapOf("5" to 1.0, "6" to 250.0 / 750.0), p.quantities())
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET), p.issues)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.SODIUM))
        assertSafe(p, t, "${p.lines}")
        // Déterminisme.
        assertEquals(p, ok(composer.proposePlan(Q_CASE, t)))
    }

    /**
     * Sans favori d'eau, 55 min : la boisson sucrée apporte l'eau (CA3, « sinon ») ; les glucides et le sodium sortent
     * de leur zone (25 g sur 19, 67 mg sur 234) alors que la version 5 donnait la barre salée seule (20 g, 200 mg, eau
     * 0). Compromis à valider par le PO : l'eau prime.
     */
    @Test
    fun `no water favorite - the sugary drink brings the water`() {
        val t = targets(55.0)
        val p = ok(composer.proposePlan(listOf(Q_ISO, Q_ISO_SODIUM, Q_GAUME, Q_BAR, Q_BAR_SALTY), t))
        assertEquals(250.0, p.evaluation.totals.waterMl, QS_EPS)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.WATER))
        assertTrue(ProposalIssue.CARB_TARGET_NOT_REACHED in p.issues, "${p.issues}")
        assertSafe(p, t, "${p.lines}")
    }

    /** Seule une boisson sucrée, à la chaleur (45 min) : 500 mL, 20 g, dans la cible de glucides, sous le plafond. */
    @Test
    fun `only a sugary drink in the heat`() {
        val t = targets(45.0, hot = true)
        val p = ok(composer.proposePlan(listOf(Q_ISO), t))
        assertEquals(mapOf("2" to 500.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertSafe(p, t, "${p.lines}")
    }

    /**
     * BUG-083 : à la chaleur, 26 à 29 min, favoris du constat. Attendu : Protein bar X + EAU 250 mL (1 solide, comme le
     * plan retenu), 20 g, 200 mg. Avant la correction : ISO ta sodium 250 mL + Gaume, 25 g (au-dessus de la zone) et
     * 67 mg : l'essai « glucides d'abord » était rejeté car 1 solide en 28 min fait 2,14 solides par heure.
     */
    @Test
    fun `BUG-083 hot 28 min - carbs first is not rejected for one solid`() {
        val t = targets(28.0, hot = true)
        val p = ok(composer.proposePlan(Q_CASE, t))
        assertEquals(mapOf("5" to 1.0, "6" to 250.0 / 750.0), p.quantities())
    }

    /**
     * BUG-084 : à la chaleur, 45 min, favoris du constat. Attendu : EAU 500 mL + Protein bar X (20 g, 500 mL, 200 mg).
     * Avant la correction : ISO ta sodium 500 mL seule (20 g, 500 mL, 133 mg), sodium plus loin de sa cible (479 mg).
     */
    @Test
    fun `BUG-084 hot 45 min - plain water and salty bar beat the salty sugary drink`() {
        val t = targets(45.0, hot = true)
        val p = ok(composer.proposePlan(Q_CASE, t))
        assertEquals(200.0, p.evaluation.totals.sodiumMg, QS_EPS)
        assertEquals(500.0, p.evaluation.totals.waterMl, QS_EPS)
        assertEquals(mapOf("5" to 1.0, "6" to 500.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertSafe(p, t, "${p.lines}")
        // Déterminisme, quel que soit l'ordre des favoris.
        assertEquals(p.quantities(), ok(composer.proposePlan(Q_CASE.reversed(), t)).quantities())
    }

    /**
     * BUG-084 : même cas à 55 min. Avant : EAU 500 mL + ISO ta sodium 500 mL (20 g, 1 000 mL, 133 mg). Après : EAU
     * 1 000 mL + Protein bar X (20 g, 1 000 mL, 200 mg).
     */
    @Test
    fun `BUG-084 hot 55 min - plain water and salty bar beat the salty sugary drink`() {
        val t = targets(55.0, hot = true)
        val p = ok(composer.proposePlan(Q_CASE, t))
        assertEquals(mapOf("5" to 1.0, "6" to 1_000.0 / 750.0), p.quantities())
        assertEquals(200.0, p.evaluation.totals.sodiumMg, QS_EPS)
        assertSafe(p, t, "${p.lines}")
    }

    /** BUG-084 : sans solide salé, rien ne change, la boisson sucrée et salée reste (le sodium ne serait pas meilleur). */
    @Test
    fun `BUG-084 hot 45 min - without a salty bar the salty sugary drink stays`() {
        val t = targets(45.0, hot = true)
        val p = ok(composer.proposePlan(listOf(Q_WATER, Q_ISO, Q_ISO_SODIUM, Q_GAUME, Q_BAR), t))
        assertEquals(mapOf("3" to 500.0 / 750.0), p.quantities())
    }

    /** BUG-084 : le stock du 050 est respecté ; sans barre salée en stock, la boisson sucrée et salée reste. */
    @Test
    fun `BUG-084 hot 45 min - no salty bar in stock keeps the salty sugary drink`() {
        val t = targets(45.0, hot = true)
        val p = ok(composer.proposePlan(Q_CASE, t, mapOf("5" to 0.0)))
        assertEquals(mapOf("3" to 500.0 / 750.0), p.quantities())
    }

    // --- Propriétés -----------------------------------------------------------------------------------------------

    private class Draw(
        val favorites: List<FuelItem>,
        val targets: CompositionTargets,
        val limits: Map<String, Double>
    ) {
        override fun toString() = "$favorites ${targets.durationHours * 60} min ${targets.carbsGramsPerHour} g/h " +
            "${targets.hydration?.values} stock $limits"
    }

    private fun Random.item(id: String): FuelItem = when (nextInt(6)) {
        // Boisson sucrée, salée ou non.
        0 -> FuelItem(
            id,
            nextInt(5, 81).toDouble(),
            if (nextBoolean()) nextInt(1, 21) * 50.0 else 0.0,
            listOf(250.0, 500.0, 750.0)[nextInt(3)],
            if (nextBoolean()) 0.8 else null
        )

        // Eau, plate ou salée.
        1 -> FuelItem(id, 0.0, if (nextBoolean()) nextInt(1, 13) * 50.0 else 0.0, listOf(500.0, 750.0)[nextInt(2)])

        // Pastille.
        2 -> FuelItem(id, 0.0, nextInt(1, 11) * 50.0)

        // Gel, barre : salé ou non.
        else -> FuelItem(
            id,
            nextInt(10, 61).toDouble(),
            if (nextBoolean()) nextInt(1, 9) * 25.0 else 0.0,
            fructoseRatio = if (nextBoolean()) 0.8 else null
        )
    }

    private fun Random.hydration(minutes: Double): HydrationResult {
        val extreme = nextInt(4) == 0
        val input = HydrationInput(
            minutes,
            HydrationIntensity.Level(IntensityLevel.entries[nextInt(IntensityLevel.entries.size)]),
            if (extreme) nextInt(35, 46).toDouble() else nextInt(-5, 35).toDouble(),
            if (extreme) nextInt(80, 99).toDouble() else nextInt(20, 96).toDouble(),
            if (extreme) SweatProfile.HEAVY else SweatProfile.entries[nextInt(SweatProfile.entries.size)],
            SweatSaltiness.entries[nextInt(SweatSaltiness.entries.size)],
            nextInt(45, 111).toDouble()
        )
        return (HydrationCalculator().calculate(input) as EngineResult.Success).value
    }

    private val draws: List<Draw> by lazy {
        val random = Random(8282)
        List(QS_RUNS) { run ->
            val favorites = List(random.nextInt(1, 8)) { random.item("s${random.nextInt(1_000)}-$it") }
            val minutes = if (random.nextBoolean()) {
                random.nextInt(10, 60).toDouble()
            } else {
                listOf(60.0, 75.0, 90.0, 120.0, 180.0, 300.0)[random.nextInt(6)]
            }
            val hydration = if (run % 10 == 0) null else random.hydration(minutes)
            val carbs = listOf(0.0, 15.0, 20.0, 30.0, 40.0, 60.0, 90.0, 120.0)[random.nextInt(8)]
            val limits = if (random.nextInt(3) == 0) {
                favorites.filter { random.nextBoolean() }.associate { it.id to random.nextInt(0, 4).toDouble() }
            } else {
                emptyMap()
            }
            Draw(favorites, CompositionTargets(minutes / 60.0, carbs, hydration), limits)
        }
    }

    private fun inBand(value: Double, target: Double, lower: Double = 0.1) =
        value >= target * (1.0 - lower) - QS_EPS && value <= target * 1.1 + QS_EPS

    private fun sodiumScore(totals: PlanTotals, target: Double): Double =
        if (inBand(totals.sodiumMg, target, parameters.sodiumLowerTolerance)) 0.0 else abs(target - totals.sodiumMg)

    private fun solidsPerHour(p: PlanProposal, hours: Double) =
        p.lines.filter { !it.item.isDrink && it.item.carbsGrams > 0.0 }.sumOf { it.quantity } / hours

    /** Plafonds (R5), pas de 250 mL et stock (050) jamais dépassés ; déterministe. */
    @Test
    fun `Q-082-P1 caps, drink steps and stock are never exceeded`() {
        for (d in draws) {
            val p = ok(composer.proposePlan(d.favorites, d.targets, d.limits))
            assertSafe(p, d.targets, "$d -> ${p.lines}")
            for (line in p.lines) {
                val limit = d.limits[line.item.id] ?: continue
                assertTrue(line.quantity <= limit + QS_EPS, "stock $d -> ${p.lines}")
            }
            assertEquals(p, ok(composer.proposePlan(d.favorites, d.targets, d.limits)), "$d")
        }
    }

    /**
     * Hors sortie courte (≥ 60 min, seuil sans effet), un plan changé par l'essai « glucides d'abord » n'est jamais
     * pire que le plan final d'avant (essais BUG-042 compris) : glucides restés dans la zone, ou entrés, ou plus
     * proches ; eau pas plus loin de sa cible ; sodium pas moins bon ; pas de limite de stock nouvelle ; au plus
     * 2 solides par heure, ou pas plus de solides qu'avant (exception de BUG-083).
     */
    @Test
    fun `Q-082-P2 outside short sessions the plan is never worse than before`() {
        val subset = draws.filter { it.targets.durationHours >= 1.0 - QS_EPS }
        assertTrue(subset.size > 800, "${subset.size}")
        var changed = 0
        for (d in subset) {
            val before = ok(legacy.proposePlan(d.favorites, d.targets, d.limits))
            val after = ok(composer.proposePlan(d.favorites, d.targets, d.limits))
            if (before.quantities() == after.quantities()) continue
            changed++
            val hours = d.targets.durationHours
            val carbsTarget = d.targets.carbsGramsPerHour * hours
            val h = requireNotNull(d.targets.hydration) { "$d" }
            val waterTarget = h.values.waterMlPerHour * hours
            val sodiumTarget = h.values.sodiumMgPerHour * hours
            val b = before.evaluation.totals
            val a = after.evaluation.totals
            val why = "avant ${before.lines} $b / après ${after.lines} $a ; $d"
            if (inBand(b.carbsGrams, carbsTarget)) {
                assertTrue(inBand(a.carbsGrams, carbsTarget), why)
            } else {
                assertTrue(
                    inBand(a.carbsGrams, carbsTarget) ||
                        abs(carbsTarget - a.carbsGrams) <= abs(carbsTarget - b.carbsGrams) + QS_EPS,
                    why
                )
            }
            assertTrue(abs(waterTarget - a.waterMl) <= abs(waterTarget - b.waterMl) + QS_EPS, why)
            assertTrue(sodiumScore(a, sodiumTarget) <= sodiumScore(b, sodiumTarget) + QS_EPS, why)
            assertTrue(
                solidsPerHour(after, hours) <= parameters.maxSolidsPerHourForDrinkSwap + QS_EPS ||
                    solidsPerHour(after, hours) <= solidsPerHour(before, hours) + QS_EPS,
                why
            )
            if (ProposalIssue.UNIT_LIMIT_REACHED !in before.issues) {
                assertFalse(ProposalIssue.UNIT_LIMIT_REACHED in after.issues, why)
            }
        }
        assertTrue(changed > 0, "aucun plan changé : propriété vide")
    }

    /** Sortie courte (< 60 min) : par rapport aux paramètres v5, l'eau n'est jamais plus loin de sa cible. */
    @Test
    fun `Q-082-P3 short sessions bring water closer to its target than version 5`() {
        val subset = draws.filter { it.targets.durationHours < 1.0 - QS_EPS && it.targets.hydration != null }
        assertTrue(subset.size > 800, "${subset.size}")
        var withDrink = 0
        for (d in subset) {
            val before = ok(v5.proposePlan(d.favorites, d.targets, d.limits))
            val after = ok(composer.proposePlan(d.favorites, d.targets, d.limits))
            val waterTarget = d.targets.hydration!!.values.waterMlPerHour * d.targets.durationHours
            val why = "avant ${before.lines} / après ${after.lines} ; $d"
            val distanceBefore = abs(waterTarget - before.evaluation.totals.waterMl)
            assertTrue(abs(waterTarget - after.evaluation.totals.waterMl) <= distanceBefore + QS_EPS, why)
            if (after.evaluation.totals.waterMl > 0.0) withDrink++
            if (d.favorites.any { it.isDrink }) {
                assertFalse(ProposalIssue.NO_DRINK_FAVORITE in after.issues, why)
            } else {
                // Effort trop court pour une portion : raison neutre à la place (décision du porteur, point 4).
                val drinkReasons = listOf(ProposalIssue.NO_DRINK_FAVORITE, ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST)
                assertTrue(drinkReasons.any { it in after.issues }, why)
            }
        }
        assertTrue(withDrink > 100, "$withDrink")
    }

    /**
     * BUG-084 : par rapport au moteur d'avant la correction ([LegacyPlanComposerBug084]), toutes durées, un plan changé
     * avait ses glucides dans la zone et son sodium hors de la sienne ; il garde les glucides dans la zone, l'eau pas
     * plus loin, un sodium **strictement** meilleur, aucune limite de stock nouvelle, au plus 2 solides par heure ou
     * pas plus qu'avant (BUG-083).
     */
    @Test
    fun `Q-084-P1 the salty bar trial only changes a plan for a better sodium`() {
        val before084 = LegacyPlanComposerBug084()
        var changed = 0
        for (d in draws) {
            val before = ok(before084.proposePlan(d.favorites, d.targets, d.limits))
            val after = ok(composer.proposePlan(d.favorites, d.targets, d.limits))
            if (before.quantities() == after.quantities()) {
                // BUG-071 : la raison générique peut devenir la raison dédiée (même sens : sodium sous la zone).
                val swap = ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS
                // Ticket 055 : le conseil « eau plate » est postérieur au moteur de référence, il n'est pas comparé.
                val afterIssues = (after.issues - ProposalIssue.ADD_PLAIN_WATER_FAVORITE)
                    .map { if (it == swap) ProposalIssue.SODIUM_TARGET_NOT_REACHED else it }
                // Sinon, seul le diagnostic du stock (052) peut changer : il compare au plan sans limite, qui a pu
                // changer.
                val sodiumReasons =
                    listOf(ProposalIssue.SODIUM_TARGET_NOT_REACHED, ProposalIssue.SODIUM_FAVORITE_NOT_USABLE)
                assertEquals(before.issues - sodiumReasons, afterIssues - sodiumReasons, "$d")
                if (before.issues != afterIssues) assertTrue(d.limits.isNotEmpty(), "$d")
                continue
            }
            changed++
            val hours = d.targets.durationHours
            val carbsTarget = d.targets.carbsGramsPerHour * hours
            val h = requireNotNull(d.targets.hydration) { "$d" }
            val waterTarget = h.values.waterMlPerHour * hours
            val sodiumTarget = h.values.sodiumMgPerHour * hours
            val b = before.evaluation.totals
            val a = after.evaluation.totals
            val why = "avant ${before.lines} $b / après ${after.lines} $a ; $d"
            assertTrue(inBand(b.carbsGrams, carbsTarget), why)
            assertTrue(sodiumScore(b, sodiumTarget) > 0.0, why)
            assertTrue(inBand(a.carbsGrams, carbsTarget), why)
            assertTrue(abs(waterTarget - a.waterMl) <= abs(waterTarget - b.waterMl) + QS_EPS, why)
            assertTrue(sodiumScore(a, sodiumTarget) < sodiumScore(b, sodiumTarget) - QS_EPS, why)
            assertTrue(
                solidsPerHour(after, hours) <= parameters.maxSolidsPerHourForDrinkSwap + QS_EPS ||
                    solidsPerHour(after, hours) <= solidsPerHour(before, hours) + QS_EPS,
                why
            )
            if (ProposalIssue.UNIT_LIMIT_REACHED !in before.issues) {
                assertFalse(ProposalIssue.UNIT_LIMIT_REACHED in after.issues, why)
            }
            for (line in after.lines) {
                val limit = d.limits[line.item.id] ?: continue
                assertTrue(line.quantity <= limit + QS_EPS, "stock $why")
            }
        }
        assertTrue(changed > 0, "aucun plan changé : propriété vide")
    }
}

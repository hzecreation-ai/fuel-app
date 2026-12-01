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
import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val P_EPS = 1e-6

/** Bas de la zone « dans la cible » de la jauge sodium (− 20 %, décision du porteur du 30/11/2026). */
private const val SODIUM_LOWER = 0.20

/** Nombre de tirages aléatoires (graine fixe : le test est reproductible). */
private const val P_RUNS = 3_000

/** Un tirage : favoris et cibles. */
private data class Draw(val favorites: List<FuelItem>, val targets: CompositionTargets)

/**
 * BUG-042 (QA) : propriétés de `proposePlan` sur des favoris tirés au hasard (graine fixe) — boissons avec ou sans
 * glucides ni sodium, barres et gels salés ou non, pastilles, eau salée ; séances de 30 min à 10 h, de 0 à 40 °C,
 * avec ou sans estimation hydratation. Référence « avant » : [LegacyPlanComposerBug042].
 */
class ProposalSodiumPropertiesTest {
    private val composer = PlanComposer()
    private val legacy = LegacyPlanComposerBug042()
    private val parameters = EngineParameters.DEFAULT.composition

    private fun ok(result: EngineResult<PlanProposal>): PlanProposal {
        assertTrue(result is EngineResult.Success, "$result")
        return (result as EngineResult.Success).value
    }

    private fun Random.item(id: String): FuelItem {
        val salty = nextBoolean()
        val fructose = if (nextBoolean()) null else listOf(0.0, 0.5, 0.8, 1.0)[nextInt(4)]
        return when (nextInt(5)) {
            // Boisson : bidon de 250 à 1 000 mL, glucides 0 à 80 g, sodium 0 à 1 000 mg.
            0, 1 -> FuelItem(
                id,
                carbsGrams = if (nextInt(4) == 0) 0.0 else nextInt(5, 81).toDouble(),
                sodiumMg = if (salty) nextInt(1, 21) * 50.0 else 0.0,
                waterMl = listOf(250.0, 330.0, 500.0, 600.0, 750.0, 1_000.0)[nextInt(6)],
                fructoseRatio = fructose
            )

            // Pastille : sodium seul.
            2 -> FuelItem(id, carbsGrams = 0.0, sodiumMg = nextInt(1, 11) * 50.0)

            // Gel, barre, aliment : 5 à 60 g, salé ou non.
            else -> FuelItem(
                id,
                carbsGrams = nextInt(5, 61).toDouble(),
                sodiumMg = if (salty) nextInt(1, 9) * 25.0 else 0.0,
                fructoseRatio = fructose
            )
        }
    }

    private fun Random.hydration(minutes: Double): HydrationResult {
        val input = HydrationInput(
            minutes,
            HydrationIntensity.Level(IntensityLevel.entries[nextInt(IntensityLevel.entries.size)]),
            nextInt(0, 41).toDouble(),
            nextInt(20, 96).toDouble(),
            SweatProfile.entries[nextInt(SweatProfile.entries.size)],
            SweatSaltiness.entries[nextInt(SweatSaltiness.entries.size)],
            nextInt(50, 96).toDouble()
        )
        return (HydrationCalculator().calculate(input) as EngineResult.Success).value
    }

    private val draws: List<Draw> by lazy {
        val random = Random(42)
        List(P_RUNS) { run ->
            val count = random.nextInt(1, 8)
            // Identifiants tirés au hasard : l'ordre par identifiant ne suit pas l'ordre de la liste.
            val ids = List(count) { "p${random.nextInt(1_000)}-$it" }
            val favorites = ids.map { random.item(it) }
            val minutes = listOf(30.0, 45.0, 60.0, 90.0, 120.0, 180.0, 240.0, 360.0, 600.0)[random.nextInt(9)]
            val hydration = if (run % 10 == 0) null else random.hydration(minutes)
            val carbs = listOf(0.0, 30.0, 45.0, 60.0, 75.0, 90.0, 110.0, 120.0, 130.0)[random.nextInt(9)]
            Draw(favorites, CompositionTargets(minutes / 60.0, carbs, hydration))
        }
    }

    private fun Draw.label() = "$favorites ${targets.durationHours} h ${targets.carbsGramsPerHour} g/h " +
        "${targets.hydration?.values}"

    /** Plafonds de sécurité : glucides 120 g/h, eau (plafond conseillé ou 1 200 mL/h), sodium maximal. */
    @Test
    fun `P-042-1 random favorites never exceed a cap`() {
        for (d in draws) {
            val p = ok(composer.proposePlan(d.favorites, d.targets))
            val perHour = p.evaluation.perHour
            val why = d.label()
            assertTrue(perHour.carbsGrams <= parameters.carbsSoftCapGramsPerHour + P_EPS, why)
            val h = d.targets.hydration
            if (h == null) {
                assertTrue(perHour.waterMl <= parameters.fallbackMaxWaterMlPerHour + P_EPS, why)
                assertTrue(perHour.sodiumMg <= parameters.fallbackMaxSodiumMgPerHour + P_EPS, why)
            } else {
                assertTrue(perHour.waterMl <= h.step(StepId.WATER_CEILING)!! + P_EPS, why)
                assertTrue(perHour.waterMl <= h.parameters.maxWaterMlPerHour + P_EPS, why)
                assertTrue(perHour.sodiumMg <= h.parameters.maxSodiumMgPerHour + P_EPS, why)
            }
            assertTrue(
                p.evaluation.warnings.none { it.name.startsWith("PLANNED_") && "_ABOVE_" in it.name },
                "${p.evaluation.warnings} $why"
            )
        }
    }

    /** Pas de 250 mL pour les boissons (ticket 028), unités entières pour le reste, borne de 200 unités. */
    @Test
    fun `P-042-2 drinks by 250 mL, whole units otherwise`() {
        for (d in draws) {
            val p = ok(composer.proposePlan(d.favorites, d.targets))
            var units = 0.0
            for (line in p.lines) {
                val item = line.item
                val steps = if (item.isDrink) line.quantity * item.waterMl / parameters.drinkStepMl else line.quantity
                assertEquals(steps.roundToInt().toDouble(), steps, P_EPS, "${line.item} ${line.quantity} ${d.label()}")
                assertTrue(steps > 0.0)
                units += line.quantity
            }
            assertTrue(units <= parameters.maxProposalUnits + P_EPS, d.label())
        }
    }

    /** Diagnostic vrai : jamais « aucun favori salé » s'il en existe un ; sens de l'écart d'eau respecté. */
    @Test
    fun `P-042-3 reasons are true on the final plan`() {
        for (d in draws) {
            val p = ok(composer.proposePlan(d.favorites, d.targets))
            val why = "${p.issues} ${p.evaluation.totals} ${d.label()}"
            val salty = d.favorites.any { it.sodiumMg > 0.0 }
            if (salty) assertFalse(ProposalIssue.NO_SODIUM_FAVORITE in p.issues, why)
            if (!salty) assertFalse(ProposalIssue.SODIUM_TARGET_NOT_REACHED in p.issues, why)
            if (!salty) assertFalse(ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS in p.issues, why)
            val water = p.evaluation.gauge(Nutrient.WATER)
            if (ProposalIssue.WATER_ABOVE_TARGET in p.issues) {
                assertEquals(GaugeStatus.ABOVE, water!!.status, why)
                // « C'est la quantité la plus proche » : 250 mL de moins serait au moins aussi loin de la cible.
                val target = water.targetTotal
                val planned = water.plannedTotal
                assertTrue(abs(target - (planned - parameters.drinkStepMl)) >= abs(target - planned) - P_EPS, why)
            }
            if (ProposalIssue.WATER_TARGET_NOT_REACHED in p.issues) assertEquals(GaugeStatus.BELOW, water!!.status, why)
            val sodium = p.evaluation.gauge(Nutrient.SODIUM)
            // BUG-070 : motif dédié quand le favori salé ne peut pas être proposé ; jamais sans favori salé.
            if (!salty) assertFalse(ProposalIssue.SODIUM_FAVORITE_NOT_USABLE in p.issues, why)
            val sodiumReason = ProposalIssue.SODIUM_TARGET_NOT_REACHED in p.issues ||
                ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS in p.issues ||
                ProposalIssue.NO_SODIUM_FAVORITE in p.issues ||
                ProposalIssue.SODIUM_FAVORITE_NOT_USABLE in p.issues
            if (sodium != null && d.targets.durationHours > 0.0) {
                assertEquals(sodium.status == GaugeStatus.BELOW, sodiumReason, why)
            }
        }
    }

    /** Déterminisme : même plan quel que soit l'ordre des favoris ; mêmes entrées ⇒ même plan. */
    @Test
    fun `P-042-4 deterministic whatever the order of favorites`() {
        val random = Random(7)
        for (d in draws) {
            val p = ok(composer.proposePlan(d.favorites, d.targets))
            val shuffled = ok(composer.proposePlan(d.favorites.shuffled(random), d.targets))
            val quantities = p.lines.associate { it.item.id to it.quantity }
            assertEquals(quantities, shuffled.lines.associate { it.item.id to it.quantity }, d.label())
            assertEquals(p.issues, shuffled.issues, d.label())
            assertEquals(p, ok(composer.proposePlan(d.favorites, d.targets)), d.label())
        }
    }

    /** Écarts avant / après sur un tirage avec estimation hydratation. */
    private class Comparison(val draw: Draw, val before: PlanTotals, val after: PlanTotals, h: HydrationResult) {
        val carbsTarget = draw.targets.carbsGramsPerHour * draw.targets.durationHours
        val waterTarget = h.values.waterMlPerHour * draw.targets.durationHours
        val sodiumTarget = h.values.sodiumMgPerHour * draw.targets.durationHours
        val sameCarbsAndWater = abs(after.carbsGrams - before.carbsGrams) <= P_EPS &&
            abs(after.waterMl - before.waterMl) <= P_EPS
        private val inBandBefore = inRange(before.sodiumMg, sodiumTarget, SODIUM_LOWER)
        private val inBandAfter = inRange(after.sodiumMg, sodiumTarget, SODIUM_LOWER)
        private val closer = abs(sodiumTarget - after.sodiumMg) < abs(sodiumTarget - before.sodiumMg) - P_EPS
        private val farther = abs(sodiumTarget - after.sodiumMg) > abs(sodiumTarget - before.sodiumMg) + P_EPS

        /**
         * Sodium pire : sorti de la zone de la jauge (− 20 % / + 10 %, décision du porteur du 30/11/2026), ou plus
         * loin de la cible en restant hors de la zone. Dans la zone, tous les plans se valent (le moteur départage
         * alors par le nombre d'unités, puis en préférant la boisson salée : cas n° 1). Un sodium entré dans la zone
         * est meilleur, même un peu plus loin de la cible.
         */
        val sodiumWorse = (inBandBefore && !inBandAfter) || (!inBandBefore && !inBandAfter && farther)
        val sodiumBetter = (!inBandBefore && inBandAfter) || (!inBandBefore && !inBandAfter && closer)

        /** Dans la cible avant, hors de la cible après. */
        fun left(target: Double, before: Double, after: Double, lower: Double = 0.1) =
            inRange(before, target, lower) && !inRange(after, target, lower)

        override fun toString() = "avant $before / après $after ; cibles $carbsTarget g, $waterTarget mL, " +
            "$sodiumTarget mg ; ${draw.favorites} ${draw.targets.durationHours} h"

        private fun inRange(v: Double, t: Double, lower: Double) = v >= t * (1 - lower) - P_EPS && v <= t * 1.1 + P_EPS
    }

    private val comparisons: List<Comparison> by lazy {
        draws.mapNotNull { d ->
            d.targets.hydration?.let { h ->
                val after = ok(composer.proposePlan(d.favorites, d.targets)).evaluation.totals
                val before = ok(legacy.proposePlan(d.favorites, d.targets)).evaluation.totals
                Comparison(d, before, after, h)
            }
        }
    }

    /**
     * Propriété demandée : à glucides et eau égaux, le sodium n'est jamais pire qu'avant la correction (zone de la
     * jauge, puis distance à la cible). Échouait sur 10 tirages des 2 445 comparables avant la correction de BUG-067
     * et BUG-068 (plan de l'ordre habituel désormais pris comme référence).
     */
    @Test
    fun `P-042-5 sodium never worse than before at equal carbs and water`() {
        val comparable = comparisons.filter { it.sameCarbsAndWater }
        assertTrue(comparable.size > 2_000, "${comparable.size}")
        assertEquals(emptyList<String>(), comparable.filter { it.sodiumWorse }.map { it.toString() })
    }

    /**
     * Bilan de la correction sur les mêmes tirages (actif) : le sodium se rapproche de la cible bien plus souvent
     * qu'il ne s'en éloigne, et les sorties de cible restent rares. Mesuré sur 2 700 tirages, avant la correction de
     * BUG-067/068 : plus près 259, plus loin 34, sorties sodium 7, glucides 6, eau 2. Après (zone sodium − 20 % /
     * + 10 %) : meilleur 125, pire 0, aucune sortie de cible.
     */
    @Test
    fun `P-042-6 overall the fix brings sodium closer far more often than farther`() {
        val better = comparisons.count { it.sodiumBetter }
        val worse = comparisons.count { it.sodiumWorse }
        assertTrue(better >= 5 * worse, "plus près $better, plus loin $worse")
        val leftSodium =
            comparisons.count { it.left(it.sodiumTarget, it.before.sodiumMg, it.after.sodiumMg, SODIUM_LOWER) }
        val leftCarbs = comparisons.count { it.left(it.carbsTarget, it.before.carbsGrams, it.after.carbsGrams) }
        val leftWater = comparisons.count { it.left(it.waterTarget, it.before.waterMl, it.after.waterMl) }
        assertTrue(leftSodium + leftCarbs + leftWater <= comparisons.size / 100, "$leftSodium $leftCarbs $leftWater")
    }

    /** 20 °C, 50 %, profil et salinité moyens (ou [saltiness]) : eau 300 mL/h, sodium 255 mg/h en salinité moyenne. */
    private fun mildHydration(minutes: Double, saltiness: SweatSaltiness = SweatSaltiness.AVERAGE): HydrationResult {
        val input = HydrationInput(
            minutes,
            HydrationIntensity.Level(IntensityLevel.EASY),
            20.0,
            50.0,
            SweatProfile.MEDIUM,
            saltiness,
            70.0
        )
        return (HydrationCalculator().calculate(input) as EngineResult.Success).value
    }

    private fun beforeAndAfter(favorites: List<FuelItem>, targets: CompositionTargets) =
        ok(legacy.proposePlan(favorites, targets)) to ok(composer.proposePlan(favorites, targets))

    /**
     * BUG-067 corrigé (3 h ; cibles 180 g, 900 mL, 765 mg) : eau plate, eau salée 250 mg / 500 mL, barre salée
     * 30 g / 100 mg. Avant la correction de BUG-067 : eau salée puis 6 barres salées, 1 100 mg (144 %). Désormais le
     * plan de l'ordre habituel (eau plate, 600 mg) est gardé : l'essai avec préférence sodium est plus loin de la cible.
     * BUG-084 : les 600 mg (78 %) restent sous la zone ; l'essai « glucides d'abord » compose les 6 barres salées, puis
     * l'eau en complétant le sodium : 250 mL d'eau salée seulement, 725 mg (95 %, dans la zone), mêmes glucides et eau.
     */
    @Test
    fun `BUG-067 and BUG-084 salty bars first, then a single portion of salty water brings the sodium in range`() {
        val favorites = listOf(
            FuelItem("1", 0.0, 0.0, 500.0),
            FuelItem("2", 0.0, 250.0, 500.0),
            FuelItem("3", 30.0, 100.0)
        )
        val (before, after) = beforeAndAfter(favorites, CompositionTargets(3.0, 60.0, mildHydration(180.0)))
        assertEquals(before.evaluation.totals.carbsGrams, after.evaluation.totals.carbsGrams, P_EPS)
        assertEquals(before.evaluation.totals.waterMl, after.evaluation.totals.waterMl, P_EPS)
        assertEquals(600.0, before.evaluation.totals.sodiumMg, P_EPS)
        // Ni 1 100 mg (BUG-067) ni 600 mg : une seule portion d'eau salée (BUG-084).
        assertEquals(725.0, after.evaluation.totals.sodiumMg, P_EPS)
        assertEquals(0.5, after.lines.single { it.item.id == "2" }.quantity, P_EPS)
        assertEquals(GaugeStatus.IN_RANGE, after.evaluation.gauge(Nutrient.SODIUM)!!.status)
    }

    /**
     * BUG-068 corrigé (1 h ; cibles 30 g, 300 mL, 255 mg) : eau plate, boisson légère 150 mg / 500 mL, pastille
     * 250 mg, gel 25 g. Avant : boisson légère (75 mg) qui bloquait la pastille. Désormais : eau plate, pastille et
     * gel, 250 mg (98 %), comme avant BUG-042.
     */
    @Test
    fun `BUG-068 a lightly salted drink no longer blocks the salt capsule`() {
        val favorites = listOf(
            FuelItem("1", 0.0, 0.0, 500.0),
            FuelItem("2", 0.0, 150.0, 500.0),
            FuelItem("3", 0.0, 250.0),
            FuelItem("4", 25.0)
        )
        val (before, after) = beforeAndAfter(favorites, CompositionTargets(1.0, 30.0, mildHydration(60.0)))
        assertEquals(250.0, before.evaluation.totals.sodiumMg, P_EPS)
        assertEquals(250.0, after.evaluation.totals.sodiumMg, P_EPS)
        assertEquals(GaugeStatus.IN_RANGE, after.evaluation.gauge(Nutrient.SODIUM)!!.status)
        assertEquals(before.issues, after.issues)
    }

    /**
     * BUG-069 corrigé (30 min, sueur peu salée ; cibles 37,5 g et 100 mg) : gel 34 g / 175 mg et gel 32 g / 50 mg,
     * « comparables » à ± 10 %. Le gel de 32 g ferait sortir les glucides de la cible : le choix habituel est gardé,
     * 34 g (91 %).
     */
    @Test
    fun `BUG-069 a comparable product never moves carbs out of range`() {
        val favorites = listOf(FuelItem("1", 34.0, 175.0, fructoseRatio = 0.8), FuelItem("2", 32.0, 50.0))
        val targets = CompositionTargets(0.5, 75.0, mildHydration(30.0, SweatSaltiness.LOW))
        val (before, after) = beforeAndAfter(favorites, targets)
        assertEquals(GaugeStatus.IN_RANGE, before.evaluation.gauge(Nutrient.CARBS)!!.status)
        assertEquals(34.0, after.evaluation.totals.carbsGrams, P_EPS)
        assertEquals(GaugeStatus.IN_RANGE, after.evaluation.gauge(Nutrient.CARBS)!!.status)
        assertFalse(ProposalIssue.CARB_TARGET_NOT_REACHED in after.issues, "${after.issues}")
    }

    /**
     * BUG-070 corrigé : avec les paramètres de la version 5, le seul favori salé est une boisson sans glucides, jamais
     * proposée pour une sortie de 45 min (ticket 028). La raison n'est plus « plus de sel t'éloignerait… » mais
     * `SODIUM_FAVORITE_NOT_USABLE`. Même chose pour une barre salée quand la cible de glucides est de 0 g. Depuis
     * BUG-082 (version 6), la boisson salée est proposée aussi en sortie courte.
     */
    @Test
    fun `BUG-070 sodium reason is true when the salty favorite is not usable`() {
        val favorites = listOf(FuelItem("1", 25.0), FuelItem("2", 0.0, 300.0, 500.0))
        val targets = CompositionTargets(0.75, 40.0, mildHydration(45.0))
        val v5 = PlanComposer(CompositionParameters(minDrinkPlanMinutes = 60.0))
        val p = ok(v5.proposePlan(favorites, targets))
        assertEquals(0.0, p.evaluation.totals.sodiumMg, P_EPS)
        assertTrue(ProposalIssue.SODIUM_FAVORITE_NOT_USABLE in p.issues, "${p.issues}")
        assertFalse(ProposalIssue.SODIUM_TARGET_NOT_REACHED in p.issues, "${p.issues}")
        val v6 = ok(composer.proposePlan(favorites, targets))
        assertTrue(v6.lines.any { it.item.id == "2" }, "${v6.lines}")
        assertFalse(ProposalIssue.SODIUM_FAVORITE_NOT_USABLE in v6.issues, "${v6.issues}")
        val bar =
            ok(
                composer.proposePlan(
                    listOf(FuelItem("3", 30.0, 200.0)),
                    CompositionTargets(0.75, 0.0, mildHydration(45.0))
                )
            )
        // Depuis BUG-082, l'eau est attendue aussi en sortie courte : sans boisson en favori, la raison s'ajoute.
        assertEquals(listOf(ProposalIssue.NO_DRINK_FAVORITE, ProposalIssue.SODIUM_FAVORITE_NOT_USABLE), bar.issues)
        // Une pastille, elle, est toujours proposable : la raison reste « plus de sel… » si elle ne suffit pas.
        val capsule = FuelItem("4", 0.0, 5_000.0)
        val blocked = ok(composer.proposePlan(listOf(capsule), CompositionTargets(0.75, 0.0, mildHydration(45.0))))
        assertEquals(listOf(ProposalIssue.NO_DRINK_FAVORITE, ProposalIssue.SODIUM_TARGET_NOT_REACHED), blocked.issues)
    }
}

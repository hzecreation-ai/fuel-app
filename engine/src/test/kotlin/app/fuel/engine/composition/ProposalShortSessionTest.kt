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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val SH_EPS = 1e-6

// Favoris du cas réel de BUG-082 (porteur, S25, 01/12/2026) : ceux du cas n° 1 de BUG-042, plus « EAU ».
private val GAUME = FuelItem("1", carbsGrams = 15.0)
private val ISO = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
private val ISO_SODIUM = FuelItem("3", carbsGrams = 30.0, sodiumMg = 200.0, waterMl = 750.0)
private val BAR = FuelItem("4", carbsGrams = 20.0)
private val BAR_SALTY = FuelItem("5", carbsGrams = 20.0, sodiumMg = 200.0)
private val WATER = FuelItem("6", carbsGrams = 0.0, waterMl = 750.0)
private val CASE = listOf(WATER, ISO, ISO_SODIUM, GAUME, BAR, BAR_SALTY)

private fun shortHydration(minutes: Double): HydrationResult = (
    HydrationCalculator().calculate(
        HydrationInput(
            minutes,
            HydrationIntensity.Level(IntensityLevel.EASY),
            20.0,
            50.0,
            SweatProfile.MEDIUM,
            SweatSaltiness.AVERAGE
        )
    ) as EngineResult.Success
    ).value

/** 55 min : 300 mL/h (plancher) et 255 mg/h ⇒ 275 mL et 233,75 mg ; 19 g de glucides, les cibles du cas réel. */
private val HYDRATION_55 = shortHydration(55.0)
private val TARGETS_55 = CompositionTargets(55.0 / 60.0, 19.0 / (55.0 / 60.0), HYDRATION_55)

/**
 * BUG-082 : en sortie courte, « Proposer un plan » propose aussi une boisson pour approcher la cible d'eau (décision du
 * porteur du 01/12/2026), de préférence l'eau seule quand les glucides sont déjà couverts.
 */
class ProposalShortSessionTest {
    private val composer = PlanComposer()

    private fun propose(
        favorites: List<FuelItem>,
        targets: CompositionTargets = TARGETS_55,
        with: PlanComposer = composer
    ): PlanProposal = (with.proposePlan(favorites, targets) as EngineResult.Success).value

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun PlanProposal.status(nutrient: Nutrient) = evaluation.gauge(nutrient)!!.status

    private fun PlanProposal.assertSafe() = assertTrue(
        evaluation.warnings.none { it.name.startsWith("PLANNED_") && "_ABOVE_" in it.name },
        "${evaluation.warnings}"
    )

    @Test
    fun `targets of the real case come from the hydration estimate`() {
        assertEquals(275.0, HYDRATION_55.values.waterTotalMl, SH_EPS)
        assertEquals(233.75, HYDRATION_55.values.sodiumTotalMg, SH_EPS)
    }

    /**
     * CA1, cas réel. Avant : Protein bar X × 1 seule (20 g, 0 mL, 200 mg), jauge eau « sous la cible ». Attendu :
     * Protein bar X × 1 et EAU 250 mL, soit 20 g, 250 mL et 200 mg, les trois jauges dans la cible.
     */
    @Test
    fun `real case - salty bar and plain water`() {
        val p = propose(CASE)
        assertEquals(mapOf("5" to 1.0, "6" to 250.0 / 750.0), p.quantities())
        val totals = p.evaluation.totals
        assertEquals(20.0, totals.carbsGrams, SH_EPS)
        assertEquals(250.0, totals.waterMl, SH_EPS)
        assertEquals(200.0, totals.sodiumMg, SH_EPS)
        Nutrient.entries.forEach { assertEquals(GaugeStatus.IN_RANGE, p.status(it), "$it") }
        assertEquals(emptyList<ProposalIssue>(), p.issues)
        p.assertSafe()
        // Indépendant de l'ordre et des identifiants (EAU créée en premier).
        val firstWater = WATER.copy(id = "0")
        val reordered = propose(listOf(BAR_SALTY, BAR, GAUME, ISO_SODIUM, ISO, firstWater))
        assertEquals(mapOf("5" to 1.0, "0" to 250.0 / 750.0), reordered.quantities())
    }

    /** CA3 : sans favori salé, la barre couvre les glucides et l'eau seule complète (pas d'ISO ta qui les dépasserait). */
    @Test
    fun `carbs covered by a bar - plain water rather than a sugary drink`() {
        val p = propose(listOf(WATER, ISO, BAR))
        assertEquals(mapOf("4" to 1.0, "6" to 250.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.WATER))
        p.assertSafe()
    }

    /** CA3 : sans eau ni solide, la boisson sucrée apporte l'eau et une partie des glucides. */
    @Test
    fun `only a sugary drink - it is proposed by 250 mL`() {
        val p = propose(listOf(ISO))
        assertEquals(mapOf("2" to 250.0 / 750.0), p.quantities())
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.WATER))
        assertEquals(listOf(ProposalIssue.CARB_TARGET_NOT_REACHED, ProposalIssue.NO_SODIUM_FAVORITE), p.issues)
        p.assertSafe()
    }

    /** CA2 : sans boisson en favori, la raison « aucune boisson » s'affiche aussi en sortie courte. */
    @Test
    fun `no drink favorite is reported on a short session`() {
        val p = propose(listOf(BAR_SALTY))
        assertEquals(mapOf("5" to 1.0), p.quantities())
        assertEquals(listOf(ProposalIssue.NO_DRINK_FAVORITE), p.issues)
    }

    /**
     * CA2 : pas de 250 mL et plafond conseillé (R5) de 10 à 55 min. Le premier pas de 250 mL est proposé dès qu'il
     * tient sous le plafond conseillé de la séance ; sinon aucune boisson, raison neutre « effort court » et jauge Eau
     * neutre (décision du porteur, recette PO point 4).
     */
    @Test
    fun `short sessions - steps of 250 mL, never above the advised ceiling`() {
        for (minutes in 10..55 step 5) {
            val hydration = shortHydration(minutes.toDouble())
            val hours = minutes / 60.0
            val p = propose(listOf(WATER, BAR), CompositionTargets(hours, 20.0, hydration))
            val water = p.evaluation.totals.waterMl
            val ceiling = hydration.step(StepId.WATER_CEILING)!! * hours
            val why = "$minutes min, plafond $ceiling mL : ${p.lines} ${p.issues}"
            assertEquals(0.0, water % 250.0, SH_EPS, why)
            assertTrue(water <= ceiling + SH_EPS, why)
            assertEquals(if (ceiling >= 250.0 - SH_EPS) 250.0 else 0.0, water, SH_EPS, why)
            if (water == 0.0) {
                assertTrue(ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST in p.issues, why)
                assertFalse(ProposalIssue.WATER_TARGET_NOT_REACHED in p.issues, why)
                assertEquals(GaugeStatus.BY_THIRST, p.status(Nutrient.WATER), why)
            } else {
                assertFalse(ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST in p.issues, why)
                assertTrue(p.status(Nutrient.WATER) != GaugeStatus.BY_THIRST, why)
            }
            p.assertSafe()
        }
    }

    /**
     * Décision du porteur (recette PO, point 4) : effort de 20 min (plafond 160 mL), sans boisson en favori. Raison
     * neutre seule (ni « aucune boisson en favori », ni « eau sous la cible ») ; la boisson salée n'est pas comptée
     * comme proposable pour le sodium (BUG-070).
     */
    @Test
    fun `very short effort - neutral reason replaces drink reasons`() {
        val targets = CompositionTargets(20.0 / 60.0, 0.0, shortHydration(20.0))
        val noDrink = propose(listOf(BAR), targets)
        assertEquals(
            listOf(ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST, ProposalIssue.NO_SODIUM_FAVORITE),
            noDrink.issues
        )
        val saltyWater = FuelItem("7", carbsGrams = 0.0, sodiumMg = 300.0, waterMl = 500.0)
        val salty = propose(listOf(saltyWater), targets)
        assertEquals(
            listOf(ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST, ProposalIssue.SODIUM_FAVORITE_NOT_USABLE),
            salty.issues
        )
        assertEquals(GaugeStatus.BY_THIRST, salty.status(Nutrient.WATER))
    }

    /** La jauge neutre ne cache jamais une boisson ajoutée à la main : 250 mL en 20 min reste « au-dessus ». */
    @Test
    fun `a drink added by hand on a very short effort keeps a normal gauge`() {
        val targets = CompositionTargets(20.0 / 60.0, 0.0, shortHydration(20.0))
        val evaluation = (composer.evaluate(listOf(PlanLine(WATER, 1.0 / 3.0)), targets) as EngineResult.Success).value
        assertEquals(GaugeStatus.ABOVE, evaluation.gauge(Nutrient.WATER)!!.status)
        val empty = (composer.evaluate(emptyList(), targets) as EngineResult.Success).value
        assertEquals(GaugeStatus.BY_THIRST, empty.gauge(Nutrient.WATER)!!.status)
    }

    /** ADR 006 : une séance enregistrée avec les paramètres de la version 5 garde l'ancienne règle (reproductible). */
    @Test
    fun `version 5 parameters keep the former short session rule`() {
        val v5 = PlanComposer(CompositionParameters(minDrinkPlanMinutes = 60.0))
        val p = propose(CASE, with = v5)
        assertEquals(mapOf("5" to 1.0), p.quantities())
        assertEquals(0.0, EngineParameters.DEFAULT.composition.minDrinkPlanMinutes, SH_EPS)
        // Pas de boisson attendue sur cette séance : la jauge Eau est neutre, plus « sous la cible ».
        assertEquals(GaugeStatus.BY_THIRST, p.status(Nutrient.WATER))
    }
}

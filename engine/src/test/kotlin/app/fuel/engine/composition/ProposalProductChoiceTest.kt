package app.fuel.engine.composition

import app.fuel.engine.EngineResult
import app.fuel.engine.HydrationParameters
import app.fuel.engine.IntensityLevel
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

// Favoris du cas réel n° 1 du porteur (BUG-042, S25, 30/11/2026), identifiants dans l'ordre de création.
private val GAUME = FuelItem("1", carbsGrams = 15.0)
private val ISO = FuelItem("2", carbsGrams = 30.0, waterMl = 750.0)
private val ISO_SODIUM = FuelItem("3", carbsGrams = 30.0, sodiumMg = 200.0, waterMl = 750.0)
private val BAR = FuelItem("4", carbsGrams = 20.0)
private val BAR_SALTY = FuelItem("5", carbsGrams = 20.0, sodiumMg = 200.0)

private const val EPS = 1e-6

private fun hydration(input: HydrationInput): HydrationResult =
    (HydrationCalculator().calculate(input) as EngineResult.Success).value

/**
 * 3 h, 20 °C, 50 %, profil moyen, sueur moyenne (850 mg/L) ⇒ eau 300 mL/h (plancher), sodium 255 mg/h :
 * 900 mL et 765 mg sur la séance, les cibles du cas n° 1.
 */
private val HYDRATION_3H = hydration(
    HydrationInput(
        180.0,
        HydrationIntensity.Level(IntensityLevel.EASY),
        20.0,
        50.0,
        SweatProfile.MEDIUM,
        SweatSaltiness.AVERAGE
    )
)

/** Cas n° 1 : 167 g de glucides sur 3 h. */
private val TARGETS_CASE_1 = CompositionTargets(3.0, 167.0 / 3.0, HYDRATION_3H)

/**
 * BUG-042 : la proposition choisit le meilleur produit entre deux favoris équivalents en glucides et en eau, en
 * tenant compte du sodium (boisson comme aliment solide), et son diagnostic sur le sodium est vrai.
 */
class ProposalProductChoiceTest {
    private val composer = PlanComposer()

    private fun propose(favorites: List<FuelItem>, targets: CompositionTargets = TARGETS_CASE_1): PlanProposal =
        (composer.proposePlan(favorites, targets) as EngineResult.Success).value

    private fun PlanProposal.quantities(): Map<String, Double> = lines.associate { it.item.id to it.quantity }

    private fun PlanProposal.status(nutrient: Nutrient) = evaluation.gauge(nutrient)!!.status

    /** Plafonds de sécurité jamais dépassés (R5, BUG-006 / BUG-007). */
    private fun PlanProposal.assertSafe() = assertTrue(
        evaluation.warnings.none { it.name.startsWith("PLANNED_") && "_ABOVE_" in it.name },
        "${evaluation.warnings}"
    )

    @Test
    fun `case 1 targets come from the hydration estimate`() {
        assertEquals(900.0, HYDRATION_3H.values.waterTotalMl, EPS)
        assertEquals(765.0, HYDRATION_3H.values.sodiumTotalMg, EPS)
    }

    /**
     * Cas n° 1. Avant : ISO ta 1 000 mL + Protein bar × 6 ⇒ 160 g, 1 000 mL, 0 mg et « aucun favori ne permet de
     * compléter le sodium ». Attendu : ISO ta sodium (même glucides, même eau, 266,7 mg) et deux barres salées.
     */
    @Test
    fun `case 1 - the drink with sodium and salty bars are chosen`() {
        val p = propose(listOf(GAUME, ISO, ISO_SODIUM, BAR, BAR_SALTY))
        assertEquals(mapOf("3" to 4.0 / 3.0, "4" to 4.0, "5" to 2.0), p.quantities())
        val totals = p.evaluation.totals
        assertEquals(160.0, totals.carbsGrams, EPS)
        assertEquals(1_000.0, totals.waterMl, EPS)
        assertEquals(2_000.0 / 3.0, totals.sodiumMg, EPS)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        // 667 mg pour 765 : une 3ᵉ barre salée donnerait 867 mg, plus loin de la cible.
        assertEquals(GaugeStatus.BELOW, p.status(Nutrient.SODIUM))
        // Le diagnostic dit vrai : des favoris salés existent ; l'eau dépasse à cause du pas de 250 mL.
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET, ProposalIssue.SODIUM_TARGET_NOT_REACHED), p.issues)
        p.assertSafe()
        // Indépendant de l'ordre des favoris et des identifiants.
        assertEquals(p.quantities(), propose(listOf(BAR_SALTY, BAR, ISO_SODIUM, ISO, GAUME)).quantities())
    }

    /** Boisson sans / avec sodium, sans barre salée : la boisson salée est choisie, le reste est inchangé. */
    @Test
    fun `drink with sodium preferred over the same drink without sodium`() {
        val p = propose(listOf(GAUME, ISO, ISO_SODIUM, BAR))
        assertEquals(mapOf("3" to 4.0 / 3.0, "4" to 6.0), p.quantities())
        assertEquals(160.0, p.evaluation.totals.carbsGrams, EPS)
        assertEquals(800.0 / 3.0, p.evaluation.totals.sodiumMg, EPS)
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET, ProposalIssue.SODIUM_TARGET_NOT_REACHED), p.issues)
        p.assertSafe()
    }

    /** Aucune source de sodium parmi les favoris : le message « aucun favori » est vrai. */
    @Test
    fun `no sodium at all in the favorites is reported as such`() {
        val p = propose(listOf(GAUME, ISO, BAR))
        assertEquals(0.0, p.evaluation.totals.sodiumMg, EPS)
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET, ProposalIssue.NO_SODIUM_FAVORITE), p.issues)
        assertFalse(ProposalIssue.SODIUM_TARGET_NOT_REACHED in p.issues)
    }

    /** Sodium seulement dans une barre : les barres salées remplacent les barres nature tant que ça rapproche. */
    @Test
    fun `sodium only from a salty bar`() {
        val p = propose(listOf(GAUME, ISO, BAR, BAR_SALTY))
        // 0 → 200 → 400 → 600 → 800 mg (800 est plus près de 765 que 600) ; 1 000 serait plus loin.
        assertEquals(mapOf("2" to 4.0 / 3.0, "4" to 2.0, "5" to 4.0), p.quantities())
        assertEquals(800.0, p.evaluation.totals.sodiumMg, EPS)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.SODIUM))
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET), p.issues)
        p.assertSafe()
    }

    /**
     * Forte chaleur (32 °C, 60 %, gros transpireur, sueur salée) : la boisson salée est préférée, sans jamais
     * dépasser le sodium maximal ni le plafond d'eau conseillé ; les pastilles complètent.
     */
    @Test
    fun `hot conditions - salty drink first, caps respected`() {
        val hot = hydration(
            HydrationInput(
                180.0,
                HydrationIntensity.Level(IntensityLevel.TEMPO),
                32.0,
                60.0,
                SweatProfile.HEAVY,
                SweatSaltiness.HIGH,
                70.0
            )
        )
        val caps = FuelItem("6", carbsGrams = 0.0, sodiumMg = 250.0)
        val targets = CompositionTargets(3.0, 80.0, hot)
        val p = propose(listOf(GAUME, ISO, ISO_SODIUM, BAR, BAR_SALTY, caps), targets)
        val q = p.quantities()
        assertFalse("2" in q, "$q")
        assertTrue(q.getValue("3") > 0.0, "$q")
        assertTrue(Nutrient.entries.all { p.status(it) == GaugeStatus.IN_RANGE }, "${p.evaluation.gauges}")
        val maxSodium = HydrationParameters().maxSodiumMgPerHour
        assertTrue(p.evaluation.perHour.sodiumMg <= maxSodium + EPS)
        p.assertSafe()
    }

    /**
     * Décision à valider (PO) : une eau salée sans glucides remplace la boisson sucrée seulement si les solides
     * gardent les glucides dans la cible (ici 8 barres au lieu de 6) et que le sodium s'en rapproche.
     */
    @Test
    fun `a salty drink without carbs is chosen when solids keep the carbs in range`() {
        val salted = FuelItem("7", carbsGrams = 0.0, sodiumMg = 300.0, waterMl = 500.0)
        val p = propose(listOf(ISO, salted, BAR))
        assertEquals(mapOf("7" to 2.0, "4" to 8.0), p.quantities())
        assertEquals(600.0, p.evaluation.totals.sodiumMg, EPS)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET, ProposalIssue.SODIUM_TARGET_NOT_REACHED), p.issues)
        p.assertSafe()
    }

    /** Sans solide, la boisson sucrée reste : l'eau salée ferait perdre les glucides de la boisson. */
    @Test
    fun `a salty drink without carbs does not replace the only carb source`() {
        val salted = FuelItem("7", carbsGrams = 0.0, sodiumMg = 300.0, waterMl = 500.0)
        val p = propose(listOf(ISO, salted))
        assertEquals(mapOf("2" to 4.0 / 3.0), p.quantities())
        assertTrue(ProposalIssue.CARB_TARGET_NOT_REACHED in p.issues, "${p.issues}")
    }
}

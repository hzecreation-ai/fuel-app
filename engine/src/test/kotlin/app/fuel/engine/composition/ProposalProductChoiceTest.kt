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
        // 667 mg pour 765 (87 %) : dans la zone sodium (− 20 % / + 10 %, décision du porteur du 30/11/2026). Une 3ᵉ
        // barre salée donnerait 867 mg (113 %), au-dessus.
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.SODIUM))
        // Seule raison : l'eau dépasse à cause du pas de 250 mL.
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET), p.issues)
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
     * Forte chaleur (32 °C, 60 %, gros transpireur, sueur salée ; cible 4 500 mg = 1 500 mg/h) : aucun plafond
     * dépassé, les trois jauges dans la cible. Le plan de l'ordre habituel (ISO ta + barres nature + 17 pastilles,
     * 4 250 mg) et celui qui préfère le sodium (ISO ta sodium + barres salées + 9 pastilles, 4 117 mg) sont tous deux
     * dans la zone sodium : le plus court (8 pastilles de moins) l'emporte.
     */
    @Test
    fun `hot conditions - salty drink and fewer capsules, caps respected`() {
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
        assertEquals(mapOf("3" to 13.0 / 3.0, "5" to 5.0, "6" to 9.0), p.quantities())
        assertEquals(3_250.0 * 200.0 / 750.0 + 5 * 200.0 + 9 * 250.0, p.evaluation.totals.sodiumMg, EPS)
        assertTrue(Nutrient.entries.all { p.status(it) == GaugeStatus.IN_RANGE }, "${p.evaluation.gauges}")
        val maxSodium = HydrationParameters().maxSodiumMgPerHour
        assertTrue(p.evaluation.perHour.sodiumMg <= maxSodium + EPS)
        p.assertSafe()
    }

    /**
     * D2 et décision du porteur (30/11/2026) : une eau salée sans glucides remplace la boisson sucrée si les solides
     * gardent les glucides dans la cible, si le sodium s'en rapproche, et si le plan reste à 2 solides par heure au
     * plus. Barres de 40 g : 4 barres en 3 h (1,3/h) ⇒ échange accepté.
     */
    @Test
    fun `a salty drink without carbs is chosen when at most 2 solids per hour`() {
        val salted = FuelItem("7", carbsGrams = 0.0, sodiumMg = 300.0, waterMl = 500.0)
        val bar40 = FuelItem("8", carbsGrams = 40.0)
        val p = propose(listOf(ISO, salted, bar40))
        assertEquals(mapOf("7" to 2.0, "8" to 4.0), p.quantities())
        assertEquals(600.0, p.evaluation.totals.sodiumMg, EPS)
        assertEquals(GaugeStatus.IN_RANGE, p.status(Nutrient.CARBS))
        assertEquals(listOf(ProposalIssue.WATER_ABOVE_TARGET, ProposalIssue.SODIUM_TARGET_NOT_REACHED), p.issues)
        p.assertSafe()
    }

    /**
     * Même échange avec des barres de 20 g : 8 barres en 3 h (2,7/h) ⇒ refusé, la boisson sucrée reste. BUG-071 : la
     * raison dit que l'eau salée est écartée par le garde-fou des solides (plus « plus de sel t'éloignerait… »).
     */
    @Test
    fun `a salty drink without carbs is refused above 2 solids per hour`() {
        val salted = FuelItem("7", carbsGrams = 0.0, sodiumMg = 300.0, waterMl = 500.0)
        val p = propose(listOf(ISO, salted, BAR))
        assertEquals(mapOf("2" to 4.0 / 3.0, "4" to 6.0), p.quantities())
        assertEquals(0.0, p.evaluation.totals.sodiumMg, EPS)
        assertEquals(
            listOf(ProposalIssue.WATER_ABOVE_TARGET, ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS),
            p.issues
        )
        // Même raison quand le stock limite un favori sans changer le plan (ticket 052).
        val stocked = (
            composer.proposePlan(listOf(ISO, salted, BAR), TARGETS_CASE_1, mapOf("4" to 6.0)) as
                EngineResult.Success
            ).value
        assertEquals(p.quantities(), stocked.quantities())
        assertEquals(p.issues, stocked.issues)
    }

    /**
     * BUG-071 : sans barre (aucun solide), l'eau salée n'est pas écartée par le garde-fou des solides mais parce
     * qu'elle ferait perdre les glucides : la raison dédiée n'apparaît pas. Avec des barres de 40 g, l'échange est
     * retenu : pas de raison dédiée non plus.
     */
    @Test
    fun `the too many solids reason only when the solids rule alone blocks the salty drink`() {
        val salted = FuelItem("7", carbsGrams = 0.0, sodiumMg = 300.0, waterMl = 500.0)
        val noSolid = propose(listOf(ISO, salted))
        assertFalse(ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS in noSolid.issues, "${noSolid.issues}")
        val bigBars = propose(listOf(ISO, salted, FuelItem("8", carbsGrams = 40.0)))
        assertFalse(ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS in bigBars.issues, "${bigBars.issues}")
        // Une pastille comble le sodium : plus de raison sodium du tout.
        val tablet = propose(listOf(ISO, salted, BAR, FuelItem("9", carbsGrams = 0.0, sodiumMg = 250.0)))
        assertFalse(ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS in tablet.issues, "${tablet.issues}")
    }

    /** Sans solide, la boisson sucrée reste : l'eau salée ferait perdre les glucides de la boisson. */
    @Test
    fun `a salty drink without carbs does not replace the only carb source`() {
        val salted = FuelItem("7", carbsGrams = 0.0, sodiumMg = 300.0, waterMl = 500.0)
        val p = propose(listOf(ISO, salted))
        assertEquals(mapOf("2" to 4.0 / 3.0), p.quantities())
        assertTrue(ProposalIssue.CARB_TARGET_NOT_REACHED in p.issues, "${p.issues}")
    }

    /** Jauge sodium : − 20 % / + 10 % (décision du porteur), les autres jauges restent à ± 10 %. */
    @Test
    fun `sodium gauge is in range from 80 to 110 percent`() {
        fun sodium(mg: Double) = (
            composer.evaluate(listOf(PlanLine(FuelItem("s", 0.0, mg), 1.0)), TARGETS_CASE_1) as EngineResult.Success
            ).value.gauge(Nutrient.SODIUM)!!.status
        assertEquals(GaugeStatus.BELOW, sodium(611.0))
        assertEquals(GaugeStatus.IN_RANGE, sodium(612.0))
        assertEquals(GaugeStatus.IN_RANGE, sodium(841.5))
        assertEquals(GaugeStatus.ABOVE, sodium(842.0))
        val carbs = (
            composer.evaluate(listOf(PlanLine(GAUME, 10.0)), TARGETS_CASE_1) as EngineResult.Success
            ).value.gauge(Nutrient.CARBS)!!
        assertEquals(GaugeStatus.BELOW, carbs.status) // 150 g pour 167 : 89,8 %
    }
}

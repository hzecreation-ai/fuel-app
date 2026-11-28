package app.fuel.engine.composition

import app.fuel.engine.CompositionParameters
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.HomemadeGelParameters
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.WarningCode
import app.fuel.engine.cycling.CyclingCarbCalculator
import app.fuel.engine.cycling.CyclingInput
import app.fuel.engine.cycling.CyclingIntensity
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.HydrationResult
import kotlin.math.abs
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private fun <T> qaOk(result: EngineResult<T>): T {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

private fun qaKo(result: EngineResult<*>): List<InputError> {
    assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
    return (result as EngineResult.Invalid).errors
}

private const val NAN = Double.NaN
private const val INF = Double.POSITIVE_INFINITY
private const val EPS = 1e-6

private val Q_GEL = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)
private val Q_BAR = FuelItem("bar", carbsGrams = 40.0, sodiumMg = 100.0)
private val Q_BOTTLE = FuelItem("bottle", carbsGrams = 30.0, sodiumMg = 250.0, waterMl = 500.0, fructoseRatio = 0.5)
private val Q_WATER = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)
private val Q_CAPS = FuelItem("caps", carbsGrams = 0.0, sodiumMg = 200.0)

/** Jeux de favoris de la grille (Q-P01). */
private val FAVORITE_SETS: Map<String, List<FuelItem>> = mapOf(
    "reference" to listOf(Q_GEL, Q_BAR, Q_BOTTLE, Q_WATER, Q_CAPS),
    "gels" to listOf(Q_GEL),
    "drinks" to listOf(FuelItem("b750", 45.0, 300.0, 750.0, 0.5), FuelItem("w330", 0.0, 0.0, 330.0)),
    "big" to listOf(
        FuelItem("rice", 150.0, 300.0),
        FuelItem("caps1000", 0.0, 1_000.0),
        FuelItem("b1000", 60.0, 500.0, 1_000.0, 0.0)
    ),
    "tiny" to listOf(FuelItem("sip", 1.0, 5.0, 20.0, 1.0), FuelItem("crumb", 2.0), FuelItem("pinch", 0.0, 10.0)),
    "ors" to listOf(FuelItem("ors", 10.0, 750.0, 500.0, 0.0), Q_GEL),
    "none" to emptyList()
)

private fun PlanTotals.values() =
    listOf(carbsGrams, waterMl, sodiumMg, fructoseGrams, glucoseGrams, unknownTypeCarbsGrams)

/**
 * Tests QA de la composition du ravito et des gels maison (ticket 006, RAV-2, RAV-3, R5). Identifiants `Q-…`
 * repris dans `docs/tests.md` § 7.
 */
class PlanComposerQaTest {
    private val composer = PlanComposer()
    private val hydrationCalculator = HydrationCalculator()

    private fun hydration(
        minutes: Double,
        rpe: Int,
        temperature: Double,
        humidity: Double,
        profile: SweatProfile,
        saltiness: SweatSaltiness
    ): HydrationResult = qaOk(
        hydrationCalculator.calculate(
            HydrationInput(minutes, HydrationIntensity.Rpe(rpe), temperature, humidity, profile, saltiness, 70.0)
        )
    )

    /** H-R02 du ticket 005 : 4 h Tempo, 30 °C, 50 %, 70 kg ⇒ eau 690 mL/h (plafond 832), sodium 586,5 mg/h. */
    private fun referenceHydration(): HydrationResult = qaOk(
        hydrationCalculator.calculate(
            HydrationInput(
                240.0,
                HydrationIntensity.Level(IntensityLevel.TEMPO),
                30.0,
                50.0,
                SweatProfile.MEDIUM,
                SweatSaltiness.AVERAGE,
                70.0
            )
        )
    )

    /** Estimations hydratation de la grille (576) + absence d'estimation. */
    private val hydrationGrid: List<HydrationResult?> by lazy {
        val list = mutableListOf<HydrationResult?>(null)
        for (minutes in listOf(30.0, 90.0, 240.0, 600.0)) {
            for (rpe in listOf(3, 8)) {
                for (t in listOf(5.0, 20.0, 30.0, 40.0)) {
                    for (rh in listOf(50.0, 90.0)) {
                        for (profile in SweatProfile.entries) {
                            for (salt in SweatSaltiness.entries) list += hydration(minutes, rpe, t, rh, profile, salt)
                        }
                    }
                }
            }
        }
        list
    }

    private val hoursWithoutHydration = listOf(0.5, 1.5, 4.0, 10.0)
    private val carbTargets = listOf(0.0, 30.0, 60.0, 90.0, 120.0)

    /** Parcourt la grille : (nom du jeu, favoris, cibles, proposition). */
    private fun forEachProposal(block: (String, List<FuelItem>, CompositionTargets, PlanProposal) -> Unit) {
        for (h in hydrationGrid) {
            val hoursList = if (h == null) hoursWithoutHydration else listOf(h.conditions.durationHours)
            for (hours in hoursList) {
                for (carbs in carbTargets) {
                    val targets = CompositionTargets(hours, carbs, h)
                    for ((name, favorites) in FAVORITE_SETS) {
                        block(name, favorites, targets, qaOk(composer.proposePlan(favorites, targets)))
                    }
                }
            }
        }
    }

    private fun label(name: String, t: CompositionTargets) =
        "$name ${t.durationHours} h ${t.carbsGramsPerHour} g/h ${t.hydration?.conditions}"

    /** Q-P01 à Q-P08 : propriétés vérifiées sur 2 305 cibles × 7 jeux de favoris (≈ 16 000 propositions). */
    @Nested
    inner class ProposalProperties {
        @Test
        fun `Q-P01 water never above the recommended ceiling nor sweat loss nor 1200 mL per h`() {
            var checked = 0
            forEachProposal { name, _, t, p ->
                val h = t.hydration ?: return@forEachProposal
                val ceiling = h.step(StepId.WATER_CEILING)!!
                val why = label(name, t)
                assertTrue(p.evaluation.perHour.waterMl <= ceiling + EPS, why)
                assertTrue(p.evaluation.perHour.waterMl <= h.parameters.maxWaterMlPerHour + EPS, why)
                val forbidden = listOf(
                    WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING,
                    WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS,
                    WarningCode.PLANNED_WATER_ABOVE_MAX
                )
                assertTrue(forbidden.none { it in p.evaluation.warnings }, why)
                checked++
            }
            assertTrue(checked > 10_000, "$checked")
        }

        @Test
        fun `Q-P02 totals are the sum of the lines and rates are totals over duration`() {
            forEachProposal { name, _, t, p ->
                val e = p.evaluation
                val why = label(name, t)
                assertEquals(p.lines, e.lines, why)
                assertEquals(p.lines.sumOf { it.item.carbsGrams * it.quantity }, e.totals.carbsGrams, EPS, why)
                assertEquals(p.lines.sumOf { it.item.waterMl * it.quantity }, e.totals.waterMl, EPS, why)
                assertEquals(p.lines.sumOf { it.item.sodiumMg * it.quantity }, e.totals.sodiumMg, EPS, why)
                val fructose = p.lines.sumOf { l ->
                    l.item.fructoseRatio?.let { r -> l.item.carbsGrams * l.quantity * r / (1 + r) } ?: 0.0
                }
                assertEquals(fructose, e.totals.fructoseGrams, EPS, why)
                assertEquals(e.totals.carbsGrams - fructose, e.totals.glucoseGrams, EPS, why)
                e.totals.values().zip(e.perHour.values()).forEach { (total, rate) ->
                    assertEquals(total / t.durationHours, rate, EPS, why)
                }
                // L'évaluation de la proposition est celle du plan proposé.
                assertEquals(e, qaOk(composer.evaluate(p.lines, t)), why)
            }
        }

        @Test
        fun `Q-P03 no NaN nor infinite output, whole units or half drinks, unit bound`() {
            forEachProposal { name, _, t, p ->
                val e = p.evaluation
                val why = label(name, t)
                val numbers = e.totals.values() + e.perHour.values() +
                    e.gauges.flatMap { listOfNotNull(it.plannedTotal, it.targetTotal, it.ratio) }
                assertTrue(numbers.all { it.isFinite() }, why)
                // Unités entières, ½ bidon pour une boisson (BUG-030).
                val step = { line: PlanLine -> if (line.item.isDrink) 0.5 else 1.0 }
                assertTrue(
                    p.lines.all {
                        it.quantity > 0.0 && (it.quantity / step(it)).let { q -> q == Math.rint(q) }
                    },
                    why
                )
                assertTrue(p.lines.sumOf { it.quantity } <= EngineParameters.DEFAULT.composition.maxProposalUnits, why)
            }
        }

        @Test
        fun `Q-P04 gauges are consistent with ratio and tolerance`() {
            forEachProposal { name, _, t, p ->
                for (g in p.evaluation.gauges) {
                    val expected = when {
                        g.targetTotal == 0.0 -> if (g.plannedTotal == 0.0) GaugeStatus.IN_RANGE else GaugeStatus.ABOVE
                        g.plannedTotal < g.targetTotal * 0.9 - EPS -> GaugeStatus.BELOW
                        g.plannedTotal > g.targetTotal * 1.1 + EPS -> GaugeStatus.ABOVE
                        else -> GaugeStatus.IN_RANGE
                    }
                    assertEquals(expected, g.status, "${label(name, t)} $g")
                }
                val expectedGauges = if (t.hydration == null) 1 else 3
                assertEquals(expectedGauges, p.evaluation.gauges.size)
            }
        }

        @Test
        fun `Q-P05 issues explain every carb and water target that is not met`() {
            forEachProposal { name, favorites, t, p ->
                val why = "${label(name, t)} ${p.issues}"
                val carbs = p.evaluation.gauge(Nutrient.CARBS)!!
                if (carbs.status != GaugeStatus.IN_RANGE) {
                    val explained = listOf(
                        ProposalIssue.CARB_TARGET_NOT_REACHED,
                        ProposalIssue.NO_CARB_FAVORITE,
                        ProposalIssue.UNIT_LIMIT_REACHED
                    )
                    assertTrue(explained.any { it in p.issues }, why)
                } else {
                    assertFalse(ProposalIssue.CARB_TARGET_NOT_REACHED in p.issues, why)
                }
                if (favorites.none { it.carbsGrams > 0.0 } && t.carbsGramsPerHour > 0.0) {
                    assertTrue(ProposalIssue.NO_CARB_FAVORITE in p.issues, why)
                }
                val water = p.evaluation.gauge(Nutrient.WATER) ?: return@forEachProposal
                if (water.status != GaugeStatus.IN_RANGE && water.targetTotal > 0.0) {
                    val explained = listOf(
                        ProposalIssue.WATER_TARGET_NOT_REACHED,
                        ProposalIssue.NO_DRINK_FAVORITE,
                        ProposalIssue.UNIT_LIMIT_REACHED
                    )
                    assertTrue(explained.any { it in p.issues }, why)
                }
                val sodium = p.evaluation.gauge(Nutrient.SODIUM)!!
                if (sodium.status == GaugeStatus.BELOW) {
                    val explained = listOf(ProposalIssue.SODIUM_TARGET_NOT_REACHED, ProposalIssue.UNIT_LIMIT_REACHED)
                    assertTrue(explained.any { it in p.issues }, why)
                }
            }
        }

        @Test
        fun `Q-P06 deterministic and independent of the order of favorites`() {
            forEachProposal { name, favorites, t, p ->
                assertEquals(p, qaOk(composer.proposePlan(favorites, t)))
                val reversed = qaOk(composer.proposePlan(favorites.reversed(), t))
                assertEquals(
                    p.lines.associate { it.item.id to it.quantity },
                    reversed.lines.associate { it.item.id to it.quantity },
                    label(name, t)
                )
                assertEquals(p.issues, reversed.issues)
                // Lignes dans l'ordre des favoris.
                assertEquals(
                    reversed.lines.map { it.item.id },
                    favorites.reversed().map { it.id }.filter { id ->
                        reversed.lines.any { it.item.id == id }
                    }
                )
            }
        }

        @Test
        fun `Q-P07 reachable carb targets are reached with fine-grained products`() {
            // Avec un produit de 1 g, toute cible ≤ 200 g est atteignable : la proposition doit être IN_RANGE.
            val fine = listOf(FuelItem("g1", 1.0, fructoseRatio = 0.8))
            for (hours in listOf(0.5, 1.0, 2.0)) {
                for (carbs in listOf(10.0, 45.0, 90.0)) {
                    val p = qaOk(composer.proposePlan(fine, CompositionTargets(hours, carbs)))
                    assertEquals(GaugeStatus.IN_RANGE, p.evaluation.gauge(Nutrient.CARBS)!!.status, "$hours $carbs")
                    assertTrue(p.issues.isEmpty(), "${p.issues}")
                }
            }
        }

        /** BUG-006 : la proposition peut dépasser 120 g/h (borne haute = cible + 10 %, puis « dernier ajout »). */
        @Test
        fun `Q-P08 proposals never exceed 120 g per hour`() {
            forEachProposal { name, _, t, p ->
                if (t.carbsGramsPerHour > 120.0) return@forEachProposal
                assertTrue(p.evaluation.perHour.carbsGrams <= 120.0 + EPS, label(name, t))
                assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in p.evaluation.warnings, label(name, t))
            }
        }

        /** BUG-007 : le sodium des boissons (étape eau) et le « dernier ajout » de pastilles ne sont pas bornés. */
        @Test
        fun `Q-P09 proposals never exceed the sodium maximum`() {
            forEachProposal { name, _, t, p ->
                val h = t.hydration ?: return@forEachProposal
                assertTrue(p.evaluation.perHour.sodiumMg <= h.parameters.maxSodiumMgPerHour + EPS, label(name, t))
                assertFalse(WarningCode.PLANNED_SODIUM_ABOVE_MAX in p.evaluation.warnings, label(name, t))
            }
        }

        /** BUG-008 : sans estimation hydratation, l'eau des boissons n'est pas bornée (ni contrôlée). */
        @Test
        fun `Q-P10 without hydration estimate water stays under 1200 mL per h`() {
            forEachProposal { name, _, t, p ->
                if (t.hydration != null) return@forEachProposal
                val max = EngineParameters.DEFAULT.hydration.maxWaterMlPerHour
                assertTrue(p.evaluation.perHour.waterMl <= max + EPS, label(name, t))
            }
        }
    }

    /** Reproductions minimales des bugs (également désactivées). */
    @Nested
    inner class BugReproductions {
        @Test
        fun `BUG-006 120 g per h target with 25 g gels gives 125 g per h`() {
            val p = qaOk(composer.proposePlan(listOf(Q_GEL), CompositionTargets(1.0, 120.0)))
            // Obtenu : 5 gels = 125 g/h et PLANNED_CARBS_ABOVE_SOFT_CAP sur le plan proposé.
            assertTrue(p.evaluation.perHour.carbsGrams <= 120.0, "${p.lines}")
            val big = qaOk(composer.proposePlan(listOf(FuelItem("rice", 150.0)), CompositionTargets(1.0, 100.0)))
            // Obtenu : 1 × 150 g (« dernier ajout » plus proche de 100 que 0).
            assertTrue(big.evaluation.perHour.carbsGrams <= 120.0, "${big.lines}")
        }

        @Test
        fun `BUG-007 salty drink or big capsule exceeds 1500 mg per h`() {
            val heavy = hydration(240.0, 8, 30.0, 50.0, SweatProfile.HEAVY, SweatSaltiness.HIGH)
            val drink = FuelItem("ors", 10.0, 750.0, 500.0, 0.0) // 1 500 mg/L : pas d'alerte par produit
            val p = qaOk(composer.proposePlan(listOf(drink, Q_GEL), CompositionTargets(4.0, 60.0, heavy)))
            assertTrue(p.evaluation.perHour.sodiumMg <= 1_500.0, "${p.lines} ${p.evaluation.perHour}")
            val oneHour = hydration(60.0, 8, 40.0, 90.0, SweatProfile.HEAVY, SweatSaltiness.HIGH)
            val caps = FuelItem("caps2500", 0.0, 2_500.0)
            val q = qaOk(composer.proposePlan(listOf(caps), CompositionTargets(1.0, 0.0, oneHour)))
            assertTrue(q.evaluation.perHour.sodiumMg <= 1_500.0, "${q.lines} ${q.evaluation.perHour}")
        }

        @Test
        fun `BUG-008 drinks only without hydration estimate`() {
            val p = qaOk(composer.proposePlan(listOf(Q_BOTTLE), CompositionTargets(4.0, 90.0)))
            // Obtenu : 11 bidons = 5,5 L en 4 h (1 375 mL/h), aucun avertissement.
            assertTrue(p.evaluation.perHour.waterMl <= 1_200.0, "${p.lines}")
        }

        @Test
        fun `BUG-009 tiny duration gives infinite rates`() {
            val r = composer.evaluate(listOf(PlanLine(Q_BAR, 1.0)), CompositionTargets(1e-320, 60.0))
            if (r is EngineResult.Success) {
                assertTrue(r.value.perHour.values().all { it.isFinite() }, "${r.value.perHour}")
            }
        }

        /**
         * Comportement corrigé (BUG-006 à BUG-009, développeur) — remplace le constat de l'ancien comportement :
         * 120 g/h avec des gels de 25 g ⇒ 4 gels (100 g/h, sous le plafond, cible non atteinte expliquée) ;
         * bidons seuls sans estimation ⇒ 9,5 bidons (½ bidons, BUG-030 : 4,75 L ≤ 1 200 mL/h × 4 h) ; durée infime ⇒
         * `DURATION_TOO_SHORT`.
         */
        @Test
        fun `observed behaviour documented in the bug tickets`() {
            val gels = qaOk(composer.proposePlan(listOf(Q_GEL), CompositionTargets(1.0, 120.0)))
            assertEquals(listOf(PlanLine(Q_GEL, 4.0)), gels.lines)
            assertEquals(listOf(ProposalIssue.CARB_TARGET_NOT_REACHED), gels.issues)
            assertFalse(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in gels.evaluation.warnings)
            val bottles = qaOk(composer.proposePlan(listOf(Q_BOTTLE), CompositionTargets(4.0, 90.0)))
            assertEquals(listOf(PlanLine(Q_BOTTLE, 9.5)), bottles.lines)
            assertEquals(listOf(ProposalIssue.CARB_TARGET_NOT_REACHED), bottles.issues)
            assertTrue(bottles.evaluation.warnings.none { it.name.startsWith("PLANNED_WATER") })
            assertEquals(
                listOf(InputError.DURATION_TOO_SHORT),
                qaKo(composer.evaluate(listOf(PlanLine(Q_BAR, 1.0)), CompositionTargets(1e-320, 60.0)))
            )
        }
    }

    /** Q-L01 à Q-L10 : cas limites et entrées invalides. */
    @Nested
    inner class EdgeCases {
        private val h4 = referenceHydration()

        @Test
        fun `Q-L01 no favorite at all with hydration explains every target`() {
            val p = qaOk(composer.proposePlan(emptyList(), CompositionTargets(4.0, 60.0, h4)))
            assertTrue(p.lines.isEmpty())
            assertEquals(
                listOf(
                    ProposalIssue.NO_DRINK_FAVORITE,
                    ProposalIssue.NO_CARB_FAVORITE,
                    ProposalIssue.SODIUM_TARGET_NOT_REACHED
                ),
                p.issues
            )
        }

        @Test
        fun `Q-L02 invalid favorites are all reported together`() {
            val favorites = listOf(
                FuelItem("", 10.0),
                FuelItem("a", NAN),
                FuelItem("b", 10.0, -1.0),
                FuelItem("c", 10.0, 0.0, INF),
                FuelItem("d", 10.0, fructoseRatio = NAN),
                FuelItem("d", 10.0)
            )
            val errors = qaKo(composer.proposePlan(favorites, CompositionTargets(-1.0, -INF)))
            assertEquals(
                setOf(
                    InputError.DURATION_NOT_POSITIVE,
                    InputError.TARGET_CARBS_OUT_OF_RANGE,
                    InputError.ITEM_ID_BLANK,
                    InputError.ITEM_ID_DUPLICATE,
                    InputError.ITEM_CARBS_OUT_OF_RANGE,
                    InputError.ITEM_SODIUM_OUT_OF_RANGE,
                    InputError.ITEM_WATER_OUT_OF_RANGE,
                    InputError.FRUCTOSE_RATIO_OUT_OF_RANGE
                ),
                errors.toSet()
            )
            assertEquals(errors.distinct(), errors)
        }

        @Test
        fun `Q-L03 non finite durations and targets`() {
            fun errs(hours: Double, carbs: Double) =
                qaKo(composer.evaluate(emptyList(), CompositionTargets(hours, carbs)))
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errs(NAN, 60.0))
            assertEquals(listOf(InputError.DURATION_TOO_LONG), errs(INF, 60.0))
            assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errs(-INF, 60.0))
            assertEquals(listOf(InputError.TARGET_CARBS_OUT_OF_RANGE), errs(1.0, INF))
            assertEquals(listOf(InputError.TARGET_CARBS_OUT_OF_RANGE), errs(1.0, -0.1))
            for (q in listOf(INF, -INF, -0.0001)) {
                assertEquals(
                    listOf(InputError.QUANTITY_OUT_OF_RANGE),
                    qaKo(composer.evaluate(listOf(PlanLine(Q_GEL, q)), CompositionTargets(1.0, 60.0)))
                )
            }
            // Limites exactes acceptées.
            qaOk(composer.evaluate(listOf(PlanLine(Q_GEL, 1_000.0)), CompositionTargets(48.0, 60.0)))
            val max = FuelItem("max", 500.0, 5_000.0, 3_000.0, 2.0)
            qaOk(composer.evaluate(listOf(PlanLine(max, 1.0)), CompositionTargets(1.0, 60.0)))
        }

        @Test
        fun `Q-L04 duration of the hydration estimate must match`() {
            qaOk(composer.evaluate(emptyList(), CompositionTargets(4.0 + 1e-7, 60.0, h4)))
            assertEquals(
                listOf(InputError.TARGET_DURATION_MISMATCH),
                qaKo(composer.evaluate(emptyList(), CompositionTargets(4.0 + 1e-5, 60.0, h4)))
            )
        }

        @Test
        fun `Q-L05 extreme plan over one minute stays finite and checked`() {
            val oneMinute = qaOk(hydrationCalculator.calculate(HydrationInput(1.0, HydrationIntensity.Rpe(5))))
            val huge = FuelItem("huge", 500.0, 5_000.0, 3_000.0, 2.0)
            val targets = CompositionTargets(1.0 / 60.0, 120.0, oneMinute)
            val e = qaOk(composer.evaluate(listOf(PlanLine(huge, 1_000.0)), targets))
            assertTrue((e.totals.values() + e.perHour.values()).all { it.isFinite() })
            assertTrue(WarningCode.PLANNED_WATER_ABOVE_MAX in e.warnings)
            assertTrue(WarningCode.PLANNED_SODIUM_ABOVE_MAX in e.warnings)
            assertTrue(WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP in e.warnings)
        }

        @Test
        fun `Q-L06 unit bound of 200 always terminates`() {
            val crumbs = listOf(FuelItem("crumb", 1e-6), FuelItem("drop", 0.0, 0.0, 1e-6), FuelItem("salt", 0.0, 1e-6))
            val h48 = qaOk(hydrationCalculator.calculate(HydrationInput(48 * 60.0, HydrationIntensity.Rpe(9), 40.0)))
            val start = System.nanoTime()
            val p = qaOk(composer.proposePlan(crumbs, CompositionTargets(48.0, 120.0, h48)))
            val ms = (System.nanoTime() - start) / 1e6
            assertEquals(200.0, p.lines.sumOf { it.quantity })
            assertTrue(ProposalIssue.UNIT_LIMIT_REACHED in p.issues)
            assertTrue(ms < 2_000.0, "$ms ms")
        }

        @Test
        fun `Q-L07 drinks with carbs are refused when the carb target is zero`() {
            val p = qaOk(composer.proposePlan(listOf(Q_BOTTLE, Q_WATER), CompositionTargets(4.0, 0.0, h4)))
            assertEquals(listOf(PlanLine(Q_WATER, 5.0)), p.lines)
            assertEquals(0.0, p.evaluation.totals.carbsGrams)
        }

        @Test
        fun `Q-L08 fractional quantities and zero lines in evaluate`() {
            val e = qaOk(
                composer.evaluate(
                    listOf(PlanLine(Q_BOTTLE, 0.5), PlanLine(Q_GEL, 0.0), PlanLine(Q_BAR, 2.5)),
                    CompositionTargets(2.0, 60.0)
                )
            )
            assertEquals(listOf("bottle", "bar"), e.lines.map { it.item.id })
            assertEquals(15.0 + 100.0, e.totals.carbsGrams, 1e-9)
            assertEquals(250.0, e.totals.waterMl, 1e-9)
            assertEquals(100.0, e.totals.unknownTypeCarbsGrams, 1e-9)
        }

        @Test
        fun `Q-L09 drink concentration thresholds just above the limit`() {
            val carb = FuelItem("c", 40.0 + 1e-6, 0.0, 500.0)
            val sodium = FuelItem("s", 0.0, 750.0 + 1e-6, 500.0)
            val lines = listOf(PlanLine(carb, 1.0), PlanLine(sodium, 1.0))
            val e = qaOk(composer.evaluate(lines, CompositionTargets(1.0, 40.0)))
            assertEquals(
                listOf(
                    ItemWarning("c", WarningCode.DRINK_CARB_CONCENTRATION_HIGH),
                    ItemWarning("s", WarningCode.DRINK_SODIUM_CONCENTRATION_HIGH)
                ),
                e.itemWarnings
            )
        }

        @Test
        fun `Q-L10 composition parameters must be finite and coherent`() {
            val builders = listOf<() -> CompositionParameters>(
                { CompositionParameters(inRangeTolerance = NAN) },
                { CompositionParameters(inRangeTolerance = -0.1) },
                { CompositionParameters(carbsSoftCapGramsPerHour = INF) },
                { CompositionParameters(drinkHighSodiumMgPerLiter = 0.0) },
                { CompositionParameters(maxItemCarbsGrams = NAN) },
                { CompositionParameters(maxItemSodiumMg = -1.0) },
                { CompositionParameters(maxItemWaterMl = INF) },
                { CompositionParameters(maxItemFructoseRatio = 0.0) },
                { CompositionParameters(maxQuantity = INF) },
                { CompositionParameters(maxProposalUnits = -5) },
                { CompositionParameters(maxDurationHours = NAN) },
                { CompositionParameters(durationMatchTolerance = 0.0) }
            )
            builders.forEachIndexed { i, b -> assertThrows<IllegalArgumentException>("case $i") { b() } }
        }
    }

    /** Q-G01 à Q-G05 : gels maison (RAV-3 CA1, PRO-2). */
    @Nested
    inner class HomemadeGels {
        private val calculator = HomemadeGelCalculator()

        private fun recipe(input: HomemadeGelInput) = qaOk(calculator.calculate(input)).recipe

        @Test
        fun `Q-G01 conservation of carbs on a grid`() {
            for (count in listOf(1, 7, 100)) {
                for (carbs in listOf(0.5, 25.0, 100.0)) {
                    for (ratio in listOf(0.0, 0.25, 0.5, 0.8, 1.0)) {
                        for (sodium in listOf(0.0, 100.0, 1_000.0)) {
                            val r = recipe(HomemadeGelInput(count, carbs, ratio, sodium))
                            val why = "$count $carbs $ratio $sodium"
                            val values = listOf(
                                r.totalCarbsGrams,
                                r.maltodextrinPowderGrams,
                                r.fructosePowderGrams,
                                r.waterMl,
                                r.saltGrams,
                                r.gelUnitMassGrams
                            )
                            assertTrue(values.all { it.isFinite() && it >= 0.0 }, why)
                            assertEquals(count * carbs, r.totalCarbsGrams, 1e-9, why)
                            val carbsBack = r.maltodextrinPowderGrams * 0.95 + r.fructosePowderGrams
                            assertEquals(r.totalCarbsGrams, carbsBack, 1e-9, why)
                            assertEquals(ratio, r.fructosePowderGrams / (r.maltodextrinPowderGrams * 0.95), 1e-9, why)
                            assertEquals(r.totalCarbsGrams * 0.6, r.waterMl, 1e-9, why)
                            assertEquals(count * sodium / (1_000.0 * 22.99 / 58.44), r.saltGrams, 1e-9, why)
                            val batch = r.maltodextrinPowderGrams + r.fructosePowderGrams + r.waterMl + r.saltGrams
                            val mass = batch / count
                            assertEquals(mass, r.gelUnitMassGrams, 1e-9, why)
                            assertTrue(r.gelUnitMassGrams > carbs, why)
                            assertEquals(FuelItem("homemade-gel", carbs, sodium, 0.0, ratio), r.gel)
                        }
                    }
                }
            }
        }

        @Test
        fun `Q-G02 ratio 0 and 1`() {
            val glucose = recipe(HomemadeGelInput(4, 30.0, 0.0))
            assertEquals(0.0, glucose.fructosePowderGrams)
            assertEquals(120.0 / 0.95, glucose.maltodextrinPowderGrams, 1e-9)
            val even = recipe(HomemadeGelInput(4, 30.0, 1.0))
            assertEquals(60.0, even.fructosePowderGrams, 1e-9)
            assertEquals(60.0 / 0.95, even.maltodextrinPowderGrams, 1e-9)
        }

        @Test
        fun `Q-G03 invalid inputs, all reported together`() {
            val errors = qaKo(calculator.calculate(HomemadeGelInput(0, NAN, INF, -1.0)))
            assertEquals(
                listOf(
                    InputError.GEL_COUNT_OUT_OF_RANGE,
                    InputError.CARBS_PER_GEL_OUT_OF_RANGE,
                    InputError.FRUCTOSE_RATIO_OUT_OF_RANGE,
                    InputError.SODIUM_PER_GEL_OUT_OF_RANGE
                ),
                errors
            )
            assertEquals(
                listOf(InputError.GEL_COUNT_OUT_OF_RANGE),
                qaKo(calculator.calculate(HomemadeGelInput(101, 25.0)))
            )
            assertEquals(
                listOf(InputError.GEL_COUNT_OUT_OF_RANGE),
                qaKo(calculator.calculate(HomemadeGelInput(-3, 25.0)))
            )
            for (carbs in listOf(0.0, -1.0, 100.0001, INF)) {
                assertEquals(
                    listOf(InputError.CARBS_PER_GEL_OUT_OF_RANGE),
                    qaKo(calculator.calculate(HomemadeGelInput(1, carbs)))
                )
            }
            for (ratio in listOf(-0.01, 1.0001, NAN)) {
                assertEquals(
                    listOf(InputError.FRUCTOSE_RATIO_OUT_OF_RANGE),
                    qaKo(calculator.calculate(HomemadeGelInput(1, 25.0, ratio)))
                )
            }
            for (sodium in listOf(NAN, 1_000.01)) {
                assertEquals(
                    listOf(InputError.SODIUM_PER_GEL_OUT_OF_RANGE),
                    qaKo(calculator.calculate(HomemadeGelInput(1, 25.0, sodiumPerGelMg = sodium)))
                )
            }
        }

        @Test
        fun `Q-G04 gel parameters must be finite and coherent`() {
            val builders = listOf<() -> HomemadeGelParameters>(
                { HomemadeGelParameters(maxFructoseRatio = NAN) },
                { HomemadeGelParameters(maxFructoseRatio = INF) },
                { HomemadeGelParameters(defaultFructoseRatio = 1.2) },
                { HomemadeGelParameters(defaultFructoseRatio = NAN) },
                { HomemadeGelParameters(maltodextrinCarbFraction = 0.0) },
                { HomemadeGelParameters(maltodextrinCarbFraction = NAN) },
                { HomemadeGelParameters(fructoseCarbFraction = 1.01) },
                { HomemadeGelParameters(waterMlPerGramCarb = INF) },
                { HomemadeGelParameters(waterMlPerGramCarb = -0.1) },
                { HomemadeGelParameters(maxGelCount = 0) },
                { HomemadeGelParameters(maxCarbsPerGelGrams = INF) },
                { HomemadeGelParameters(maxSodiumPerGelMg = NAN) }
            )
            builders.forEachIndexed { i, b -> assertThrows<IllegalArgumentException>("case $i") { b() } }
        }

        @Test
        fun `Q-G05 a homemade gel in a plan counts its fructose`() {
            val gel = recipe(HomemadeGelInput(10, 25.0)).gel
            val e = qaOk(PlanComposer().evaluate(listOf(PlanLine(gel, 10.0)), CompositionTargets(3.0, 90.0)))
            assertEquals(250.0 * 0.8 / 1.8, e.totals.fructoseGrams, 1e-9)
            assertTrue(e.warnings.isEmpty())
            assertTrue(e.assumptions.isEmpty())
        }
    }

    /** Q-S01, Q-NR1 : sérialisation et non-régression. */
    @Nested
    inner class ParametersAndNonRegression {
        @Test
        fun `Q-S01 modified composition blocks survive a persistence round trip`() {
            val json = Json { encodeDefaults = true }
            val custom = EngineParameters(
                composition = CompositionParameters(inRangeTolerance = 0.15, maxProposalUnits = 50),
                homemadeGel = HomemadeGelParameters(defaultFructoseRatio = 0.5, waterMlPerGramCarb = 0.8)
            )
            val text = json.encodeToString(EngineParameters.serializer(), custom)
            assertEquals(custom, json.decodeFromString(EngineParameters.serializer(), text))
            // Les défauts sont écrits (reproductibilité, ADR 006).
            val defaults = json.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
            val keys = listOf("inRangeTolerance", "maxProposalUnits", "maltodextrinCarbFraction", "waterMlPerGramCarb")
            for (key in keys) {
                assertTrue("\"$key\"" in defaults, key)
            }
            // Un bloc invalide est refusé au décodage.
            val invalid = defaults.replace("\"inRangeTolerance\":0.1", "\"inRangeTolerance\":1.5")
            assertTrue(invalid != defaults)
            assertThrows<IllegalArgumentException> { json.decodeFromString(EngineParameters.serializer(), invalid) }
        }

        @Test
        fun `Q-NR1 cycling CAL-1 CA2 is unchanged`() {
            val input = CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70))
            val r = CyclingCarbCalculator().calculate(input)
            val v = (r as EngineResult.Success).value
            assertEquals(35.06, v.values.targetGramsPerHour, 0.005)
            assertEquals(49.67, v.values.totalGrams, 0.005)
        }

        @Test
        fun `Q-NR2 the proposal of the ticket reference is stable`() {
            val ref = referenceHydration()
            assertTrue(abs(ref.values.waterMlPerHour - 690.0) < 1e-6)
            val p = qaOk(composer.proposePlan(FAVORITE_SETS.getValue("reference"), CompositionTargets(4.0, 60.0, ref)))
            assertEquals(listOf(PlanLine(Q_BAR, 2.0), PlanLine(Q_BOTTLE, 5.0), PlanLine(Q_CAPS, 4.0)), p.lines)
        }
    }
}

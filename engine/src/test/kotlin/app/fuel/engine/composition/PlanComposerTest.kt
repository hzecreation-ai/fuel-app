package app.fuel.engine.composition

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CompositionParameters
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.WarningCode
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.HydrationResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private val GEL = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)
private val BAR = FuelItem("bar", carbsGrams = 40.0, sodiumMg = 100.0)
private val BOTTLE = FuelItem("bottle", carbsGrams = 30.0, sodiumMg = 250.0, waterMl = 500.0, fructoseRatio = 0.5)
private val WATER = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)
private val CAPS = FuelItem("caps", carbsGrams = 0.0, sodiumMg = 200.0)

private fun <T> ok(result: EngineResult<T>): T {
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

private fun ko(result: EngineResult<*>): List<InputError> {
    assertTrue(result is EngineResult.Invalid, "expected invalid, got $result")
    return (result as EngineResult.Invalid).errors
}

/** H-R02 du ticket 005 : 4 h Tempo, 30 °C, 50 %, 70 kg ⇒ eau 690 mL/h (plafond 832), sodium 586,5 mg/h. */
private val HYDRATION_4H: HydrationResult = ok(
    HydrationCalculator().calculate(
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

/** Composition du ravito (RAV-2, ticket 006) : cas calculés à la main dans le ticket. */
class PlanComposerTest {
    private val composer = PlanComposer()

    private fun evaluate(targets: CompositionTargets, vararg lines: Pair<FuelItem, Double>) =
        ok(composer.evaluate(lines.map { (item, q) -> PlanLine(item, q) }, targets))

    @Nested
    inner class Evaluation {
        /**
         * C-E01 : 2 h à 60 g/h (120 g) ; 2 gels + 1 barre + 1 bidon = 50 + 40 + 30 = 120 g ⇒ IN_RANGE ;
         * fructose 50 × 0,8/1,8 + 30 × 0,5/1,5 = 32,22 g ; glucose 87,78 g (43,9 g/h) ; barre de type inconnu.
         */
        @Test
        fun `reference plan`() {
            val e = evaluate(CompositionTargets(2.0, 60.0), GEL to 2.0, BAR to 1.0, BOTTLE to 1.0)
            assertEquals(120.0, e.totals.carbsGrams, 1e-9)
            assertEquals(32.2222, e.totals.fructoseGrams, 1e-4)
            assertEquals(87.7778, e.totals.glucoseGrams, 1e-4)
            assertEquals(40.0, e.totals.unknownTypeCarbsGrams, 1e-9)
            assertEquals(500.0, e.totals.waterMl, 1e-9)
            assertEquals(450.0, e.totals.sodiumMg, 1e-9)
            assertEquals(60.0, e.perHour.carbsGrams, 1e-9)
            val carbs = requireNotNull(e.gauge(Nutrient.CARBS))
            assertEquals(GaugeStatus.IN_RANGE, carbs.status)
            assertEquals(1.0, carbs.ratio!!, 1e-9)
            assertNull(e.gauge(Nutrient.WATER))
            assertTrue(e.warnings.isEmpty())
            assertTrue(e.itemWarnings.isEmpty())
            assertEquals(listOf(AssumptionCode.CARB_TYPE_UNKNOWN), e.assumptions)
            assertEquals(ENGINE_VERSION, e.engineVersion)
        }

        /** C-E02 : seuils ± 10 % inclus (RAV-2 CA1) ; quantités fractionnaires et lignes à 0 acceptées. */
        @Test
        fun `gauge thresholds`() {
            fun status(carbs: Double) = requireNotNull(
                evaluate(CompositionTargets(1.0, 100.0), FuelItem("x", carbs) to 1.0).gauge(Nutrient.CARBS)
            ).status
            assertEquals(GaugeStatus.BELOW, status(89.0))
            assertEquals(GaugeStatus.IN_RANGE, status(90.0))
            assertEquals(GaugeStatus.IN_RANGE, status(110.0))
            assertEquals(GaugeStatus.ABOVE, status(111.0))
            val zero = evaluate(CompositionTargets(1.0, 0.0), GEL to 0.0)
            assertEquals(GaugeStatus.IN_RANGE, zero.gauge(Nutrient.CARBS)!!.status)
            assertNull(zero.gauge(Nutrient.CARBS)!!.ratio)
            assertTrue(zero.lines.isEmpty())
            assertEquals(
                GaugeStatus.ABOVE,
                evaluate(CompositionTargets(1.0, 0.0), GEL to 0.5).gauge(Nutrient.CARBS)!!.status
            )
            assertEquals(12.5, evaluate(CompositionTargets(1.0, 0.0), GEL to 0.5).totals.carbsGrams, 1e-9)
        }

        /** C-E03 : glucose > 60 g/h sans fructose ⇒ avertissement ; avec gels 1:0,8 ⇒ non. */
        @Test
        fun `multiple transportable carbs`() {
            val bars = evaluate(CompositionTargets(3.0, 90.0), BAR to 7.0)
            assertEquals(93.333, bars.perHour.glucoseGrams, 1e-3)
            assertEquals(listOf(WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT), bars.warnings)
            val gels = evaluate(CompositionTargets(3.0, 90.0), GEL to 11.0)
            assertEquals(50.926, gels.perHour.glucoseGrams, 1e-3)
            assertTrue(gels.warnings.isEmpty())
            assertTrue(gels.assumptions.isEmpty())
            val glucoseOnly = evaluate(
                CompositionTargets(1.0, 70.0),
                FuelItem("malto", 70.0, fructoseRatio = 0.0) to 1.0
            )
            assertEquals(listOf(WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT), glucoseOnly.warnings)
            val exactly60 = evaluate(CompositionTargets(1.0, 60.0), FuelItem("malto", 60.0, fructoseRatio = 0.0) to 1.0)
            assertTrue(exactly60.warnings.isEmpty())
        }

        /** C-E04 : 200 g/h ⇒ plafond doux dépassé (et glucose). */
        @Test
        fun `soft cap`() {
            val e = evaluate(CompositionTargets(1.0, 100.0), BAR to 5.0)
            assertEquals(
                listOf(WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT, WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP),
                e.warnings
            )
        }

        /** C-E05 : boisson à 100 g/L et à 2 000 mg/L de sodium signalées ; 80 g/L et 1 500 mg/L pile non. */
        @Test
        fun `drink concentration checks`() {
            val thick = FuelItem("thick", carbsGrams = 50.0, waterMl = 500.0)
            val salty = FuelItem("salty", carbsGrams = 0.0, sodiumMg = 1_000.0, waterMl = 500.0)
            val edge = FuelItem("edge", carbsGrams = 40.0, sodiumMg = 750.0, waterMl = 500.0)
            val e = evaluate(CompositionTargets(2.0, 45.0), thick to 1.0, salty to 1.0, edge to 1.0, BOTTLE to 1.0)
            assertEquals(
                listOf(
                    ItemWarning("thick", WarningCode.DRINK_CARB_CONCENTRATION_HIGH),
                    ItemWarning("salty", WarningCode.DRINK_SODIUM_CONCENTRATION_HIGH)
                ),
                e.itemWarnings
            )
        }

        /**
         * C-E06 : avec l'estimation H-R02 (4 h, eau 690 mL/h, sodium 586,5 mg/h, plafond 832 mL/h).
         * 6 bidons ⇒ 3 000 mL (750 mL/h, 1,087 ⇒ IN_RANGE), sodium 1 500 mg (0,64 ⇒ BELOW), aucune alerte ;
         * 7 bidons ⇒ 875 mL/h > 832 ⇒ alerte plafond conseillé ; 6 bouteilles d'eau ⇒ beaucoup d'eau sans sodium.
         */
        @Test
        fun `hydration gauges and safety checks`() {
            val targets = CompositionTargets(4.0, 60.0, HYDRATION_4H)
            val six = evaluate(targets, BOTTLE to 6.0, GEL to 2.0)
            assertEquals(GaugeStatus.IN_RANGE, six.gauge(Nutrient.WATER)!!.status)
            assertEquals(3_000.0 / 2_760.0, six.gauge(Nutrient.WATER)!!.ratio!!, 1e-9)
            assertEquals(GaugeStatus.BELOW, six.gauge(Nutrient.SODIUM)!!.status)
            assertEquals(1_600.0, six.totals.sodiumMg, 1e-9)
            assertTrue(six.warnings.isEmpty(), "${six.warnings}")
            val seven = evaluate(targets, BOTTLE to 7.0)
            assertEquals(listOf(WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING), seven.warnings)
            assertEquals(GaugeStatus.ABOVE, seven.gauge(Nutrient.WATER)!!.status)
            val plain = evaluate(targets, WATER to 6.0, GEL to 9.0)
            assertEquals(listOf(WarningCode.HIGH_WATER_LOW_SODIUM), plain.warnings)
        }

        @Test
        fun `30 products are evaluated in well under 100 ms`() {
            val items = (1..30).map { FuelItem("p$it", it.toDouble(), it * 10.0, if (it % 3 == 0) 250.0 else 0.0, 0.5) }
            val lines = items.map { PlanLine(it, 2.0) }
            val targets = CompositionTargets(4.0, 60.0, HYDRATION_4H)
            repeat(50) { composer.evaluate(lines, targets) }
            val runs = 100
            val start = System.nanoTime()
            repeat(runs) { composer.evaluate(lines, targets) }
            val meanMs = (System.nanoTime() - start) / 1e6 / runs
            assertTrue(meanMs < 100.0, "mean $meanMs ms")
        }
    }

    @Nested
    inner class Proposal {
        /**
         * C-P01 : 4 h à 60 g/h (240 g) + H-R02 (eau 2 760 mL, plafond 3 328, sodium 2 346 mg).
         * Eau : 5 bidons (2 500 mL ≥ 2 484) ; glucides 150 + 2 barres = 230 g (≥ 216) ; sodium 1 450 + 4 pastilles
         * = 2 250 mg (≥ 2 111). Aucun échec, aucune alerte.
         */
        @Test
        fun `reference proposal`() {
            val favorites = listOf(GEL, BAR, BOTTLE, WATER, CAPS)
            val p = ok(composer.proposePlan(favorites, CompositionTargets(4.0, 60.0, HYDRATION_4H)))
            assertEquals(listOf(PlanLine(BAR, 2.0), PlanLine(BOTTLE, 5.0), PlanLine(CAPS, 4.0)), p.lines)
            assertTrue(p.issues.isEmpty(), "${p.issues}")
            val e = p.evaluation
            assertEquals(230.0, e.totals.carbsGrams, 1e-9)
            assertEquals(2_500.0, e.totals.waterMl, 1e-9)
            assertEquals(2_250.0, e.totals.sodiumMg, 1e-9)
            assertTrue(e.gauges.all { it.status == GaugeStatus.IN_RANGE }, "${e.gauges}")
            assertTrue(e.warnings.isEmpty())
            // Déterminisme (RAV-2 CA2).
            assertEquals(p, ok(composer.proposePlan(favorites, CompositionTargets(4.0, 60.0, HYDRATION_4H))))
        }

        @Test
        fun `no carb favorite is explained`() {
            val p = ok(composer.proposePlan(listOf(WATER, CAPS), CompositionTargets(1.0, 30.0)))
            assertEquals(listOf(ProposalIssue.NO_CARB_FAVORITE), p.issues)
            assertTrue(p.lines.isEmpty())
            val none = ok(composer.proposePlan(emptyList(), CompositionTargets(1.0, 0.0)))
            assertTrue(none.issues.isEmpty())
        }

        /** C-P03 : 1 h à 30 g/h avec seulement des barres de 40 g ⇒ 1 barre (plus proche), cible non atteinte. */
        @Test
        fun `units too large`() {
            val p = ok(composer.proposePlan(listOf(BAR), CompositionTargets(1.0, 30.0)))
            assertEquals(listOf(PlanLine(BAR, 1.0)), p.lines)
            assertEquals(listOf(ProposalIssue.CARB_TARGET_NOT_REACHED), p.issues)
        }

        /** C-P04 : 3 h à 90 g/h ⇒ produits avec fructose d'abord : 10 gels (250 g), glucose 46,3 g/h. */
        @Test
        fun `fructose products first above 60 g per hour`() {
            val p = ok(composer.proposePlan(listOf(BAR, GEL), CompositionTargets(3.0, 90.0)))
            assertEquals(listOf(PlanLine(GEL, 10.0)), p.lines)
            assertTrue(p.evaluation.warnings.isEmpty())
            val below = ok(composer.proposePlan(listOf(BAR, GEL), CompositionTargets(3.0, 50.0)))
            // BUG-030 : chaque solide essayé en premier ⇒ 6 gels (150 g, la cible) plutôt que 4 barres (160 g).
            assertEquals(listOf(PlanLine(GEL, 6.0)), below.lines)
        }

        /** C-P05 : sans boisson ni pastille ⇒ raisons explicites ; 9 gels (225 g). */
        @Test
        fun `missing drinks and sodium are explained`() {
            val p = ok(composer.proposePlan(listOf(GEL), CompositionTargets(4.0, 60.0, HYDRATION_4H)))
            assertEquals(listOf(PlanLine(GEL, 9.0)), p.lines)
            assertEquals(listOf(ProposalIssue.NO_DRINK_FAVORITE, ProposalIssue.SODIUM_TARGET_NOT_REACHED), p.issues)
        }

        /** Revue 006 I1/I2 : cible 130 g/h ⇒ proposition ≤ 120 g/h + explication ; > 150 g/h ⇒ erreur typée. */
        @Test
        fun `carb target above the soft cap`() {
            val p = ok(composer.proposePlan(listOf(GEL), CompositionTargets(2.0, 130.0)))
            assertEquals(listOf(PlanLine(GEL, 9.0)), p.lines)
            assertTrue(p.evaluation.perHour.carbsGrams <= 120.0)
            assertEquals(
                listOf(ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP, ProposalIssue.CARB_TARGET_NOT_REACHED),
                p.issues
            )
            assertEquals(
                listOf(InputError.TARGET_CARBS_OUT_OF_RANGE),
                ko(composer.proposePlan(listOf(GEL), CompositionTargets(2.0, 150.1)))
            )
            ok(composer.proposePlan(listOf(GEL), CompositionTargets(2.0, 150.0)))
        }

        /** Revue 006 M2 : les boissons complètent les glucides quand les solides ne suffisent pas. */
        @Test
        fun `drinks complete the carbs when solids are too big`() {
            // 1 h à 30 g/h : barre de 40 g trop grosse (> 33 g), bidon de 30 g pile ⇒ 1 bidon.
            val p = ok(composer.proposePlan(listOf(BAR, BOTTLE), CompositionTargets(1.0, 30.0)))
            assertEquals(listOf(PlanLine(BOTTLE, 1.0)), p.lines)
            assertTrue(p.issues.isEmpty())
        }

        /** Revue 006 B2 : sans estimation, eau bornée à 1 200 mL/h et plan saisi contrôlé. */
        @Test
        fun `water is bounded and checked without hydration estimate`() {
            val p = ok(composer.proposePlan(listOf(BOTTLE), CompositionTargets(4.0, 90.0)))
            assertTrue(p.evaluation.perHour.waterMl <= 1_200.0)
            val e = evaluate(CompositionTargets(1.0, 60.0), WATER to 3.0)
            assertEquals(listOf(WarningCode.PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE), e.warnings)
            val salty = evaluate(CompositionTargets(1.0, 0.0), CAPS to 8.0)
            assertEquals(listOf(WarningCode.PLANNED_SODIUM_ABOVE_MAX), salty.warnings)
        }

        @Test
        fun `unit limit`() {
            val small = PlanComposer(CompositionParameters(maxProposalUnits = 3))
            val p = ok(small.proposePlan(listOf(GEL), CompositionTargets(4.0, 60.0)))
            assertEquals(listOf(PlanLine(GEL, 3.0)), p.lines)
            assertEquals(listOf(ProposalIssue.CARB_TARGET_NOT_REACHED, ProposalIssue.UNIT_LIMIT_REACHED), p.issues)
        }

        /** Sécurité : la proposition ne dépasse jamais le plafond d'eau conseillé, sur une grille. */
        @Test
        fun `proposals never exceed the recommended water ceiling`() {
            val calculator = HydrationCalculator()
            val drinks = listOf(
                FuelItem("b750", 45.0, 300.0, 750.0, 0.5),
                FuelItem("b500", 30.0, 250.0, 500.0, 0.5),
                FuelItem("w330", 0.0, 0.0, 330.0)
            )
            for (t in listOf(5.0, 20.0, 35.0)) {
                for (profile in SweatProfile.entries) {
                    for (minutes in listOf(30.0, 90.0, 240.0, 600.0)) {
                        val h = ok(
                            calculator.calculate(
                                HydrationInput(minutes, HydrationIntensity.Rpe(6), t, 60.0, profile)
                            )
                        )
                        val targets = CompositionTargets(minutes / 60.0, 70.0, h)
                        val p = ok(composer.proposePlan(drinks + listOf(GEL, BAR, CAPS), targets))
                        val ceiling = h.step(StepId.WATER_CEILING)!!
                        assertTrue(p.evaluation.perHour.waterMl <= ceiling + 1e-9, "$t $profile $minutes")
                        assertTrue(WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS !in p.evaluation.warnings)
                    }
                }
            }
        }
    }

    @Nested
    inner class Validation {
        @Test
        fun `invalid items, quantities and targets`() {
            val t = CompositionTargets(1.0, 30.0)
            fun errs(vararg items: FuelItem) = ko(composer.evaluate(items.map { PlanLine(it, 1.0) }, t))
            assertEquals(listOf(InputError.ITEM_ID_BLANK), errs(FuelItem(" ", 10.0)))
            assertEquals(listOf(InputError.ITEM_ID_DUPLICATE), errs(GEL, GEL))
            assertEquals(listOf(InputError.ITEM_CARBS_OUT_OF_RANGE), errs(FuelItem("a", -1.0)))
            assertEquals(listOf(InputError.ITEM_CARBS_OUT_OF_RANGE), errs(FuelItem("a", 501.0)))
            assertEquals(listOf(InputError.ITEM_SODIUM_OUT_OF_RANGE), errs(FuelItem("a", 10.0, Double.NaN)))
            assertEquals(
                listOf(InputError.ITEM_WATER_OUT_OF_RANGE),
                errs(FuelItem("a", 10.0, 0.0, Double.POSITIVE_INFINITY))
            )
            assertEquals(listOf(InputError.FRUCTOSE_RATIO_OUT_OF_RANGE), errs(FuelItem("a", 10.0, fructoseRatio = 2.5)))
            assertEquals(
                listOf(InputError.FRUCTOSE_RATIO_OUT_OF_RANGE),
                errs(FuelItem("a", 10.0, fructoseRatio = -0.1))
            )
            for (q in listOf(-1.0, Double.NaN, 1_001.0)) {
                assertEquals(
                    listOf(InputError.QUANTITY_OUT_OF_RANGE),
                    ko(composer.evaluate(listOf(PlanLine(GEL, q)), t))
                )
            }
            assertEquals(
                listOf(InputError.DURATION_NOT_POSITIVE),
                ko(composer.evaluate(emptyList(), CompositionTargets(0.0, 30.0)))
            )
            assertEquals(
                listOf(InputError.DURATION_TOO_LONG),
                ko(composer.evaluate(emptyList(), CompositionTargets(49.0, 30.0)))
            )
            assertEquals(
                listOf(InputError.TARGET_CARBS_OUT_OF_RANGE),
                ko(composer.evaluate(emptyList(), CompositionTargets(1.0, Double.NaN)))
            )
            assertEquals(
                listOf(InputError.TARGET_DURATION_MISMATCH),
                ko(composer.proposePlan(listOf(GEL), CompositionTargets(3.0, 60.0, HYDRATION_4H)))
            )
            assertEquals(listOf(InputError.ITEM_ID_DUPLICATE), ko(composer.proposePlan(listOf(GEL, GEL), t)))
            // BUG-009 : durée minimale 1 min.
            assertEquals(
                listOf(InputError.DURATION_TOO_SHORT),
                ko(composer.evaluate(emptyList(), CompositionTargets(0.5 / 60.0, 30.0)))
            )
            ok(composer.evaluate(emptyList(), CompositionTargets(1.0 / 60.0, 30.0)))
        }

        @Test
        fun `invalid parameters are rejected`() {
            val builders = listOf<() -> CompositionParameters>(
                { CompositionParameters(inRangeTolerance = 0.0) },
                { CompositionParameters(inRangeTolerance = 1.0) },
                { CompositionParameters(singleTransporterGlucoseLimitGramsPerHour = Double.NaN) },
                { CompositionParameters(drinkHighCarbGramsPerLiter = Double.POSITIVE_INFINITY) },
                { CompositionParameters(maxProposalUnits = 0) },
                { CompositionParameters(minDurationHours = 49.0) },
                { CompositionParameters(fallbackMaxWaterMlPerHour = Double.NaN) }
            )
            builders.forEachIndexed { i, b -> assertThrows<IllegalArgumentException>("case $i") { b() } }
            // Revue 006 M6 : un gel maison doit rester accepté par la composition.
            assertThrows<IllegalArgumentException> {
                app.fuel.engine.EngineParameters(composition = CompositionParameters(maxItemFructoseRatio = 0.5))
            }
        }
    }
}

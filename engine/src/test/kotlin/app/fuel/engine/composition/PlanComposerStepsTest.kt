package app.fuel.engine.composition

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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

private val STEP_BAR = FuelItem("bar", carbsGrams = 40.0, sodiumMg = 100.0)
private val STEP_GEL = FuelItem("gel", carbsGrams = 25.0, sodiumMg = 50.0, fructoseRatio = 0.8)
private val STEP_BOTTLE = FuelItem("bottle", carbsGrams = 30.0, sodiumMg = 250.0, waterMl = 500.0)
private val STEP_WATER = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)
private val STEP_SALTY_WATER = FuelItem("salty", carbsGrams = 0.0, sodiumMg = 500.0, waterMl = 500.0)

private fun hydration(minutes: Double): HydrationResult {
    val result = HydrationCalculator().calculate(
        HydrationInput(
            minutes,
            HydrationIntensity.Level(IntensityLevel.TEMPO),
            30.0,
            50.0,
            SweatProfile.MEDIUM,
            SweatSaltiness.AVERAGE,
            70.0
        )
    )
    assertTrue(result is EngineResult.Success, "expected success, got $result")
    return (result as EngineResult.Success).value
}

/**
 * Ticket 095 : étapes nommées de la proposition automatique ([PlanComposer.bounds], [PlanComposer.PlanRun],
 * [PlanComposer.proposalIssues] et contrôles des essais), testées une à une. Le comportement d'ensemble reste couvert
 * par les tests de [PlanComposer.proposePlan].
 */
class PlanComposerStepsTest {
    private val composer = PlanComposer()
    private val hydration4h = hydration(240.0)

    @Nested
    inner class Bounds {
        /** Sans estimation : pas de cible d'eau ni de sodium, garde-fous 1 200 mL/h et 1 500 mg/h. */
        @Test
        fun `without hydration estimate`() {
            val b = composer.bounds(CompositionTargets(2.0, 60.0))
            assertEquals(2.0, b.hours, 1e-9)
            assertEquals(120.0, b.carbsTarget, 1e-9)
            assertEquals(240.0, b.carbsCap, 1e-9)
            assertEquals(132.0, b.carbsUpper, 1e-9)
            assertEquals(0.0, b.waterTarget, 1e-9)
            assertEquals(2_400.0, b.waterUpper, 1e-9)
            assertEquals(2_400.0, b.waterCeiling, 1e-9)
            assertFalse(b.waterPlanned)
            assertTrue(b.drinkFits)
            assertNull(b.sodiumTarget)
            assertEquals(3_000.0, b.sodiumCap, 1e-9)
            assertEquals(3_000.0, b.sodiumUpper, 1e-9)
        }

        /** Avec estimation : cibles de l'estimation, bornes + 10 % sous les plafonds (eau conseillée, 1 500 mg/h). */
        @Test
        fun `with hydration estimate`() {
            val b = composer.bounds(CompositionTargets(4.0, 30.0, hydration4h))
            val water = hydration4h.values.waterMlPerHour * 4.0
            val sodium = hydration4h.values.sodiumMgPerHour * 4.0
            val ceiling = requireNotNull(hydration4h.step(StepId.WATER_CEILING)) * 4.0
            assertEquals(water, b.waterTarget, 1e-9)
            assertEquals(minOf(water * 1.1, ceiling), b.waterUpper, 1e-9)
            assertEquals(ceiling, b.waterCeiling, 1e-9)
            assertTrue(b.waterPlanned)
            assertTrue(b.drinkFits)
            assertEquals(sodium, requireNotNull(b.sodiumTarget), 1e-9)
            assertEquals(6_000.0, b.sodiumCap, 1e-9)
            assertEquals(minOf(sodium * 1.1, 6_000.0), b.sodiumUpper, 1e-9)
        }

        /** La borne haute des glucides ne dépasse jamais 120 g/h, même si la cible est au-dessus. */
        @Test
        fun `carbs upper bound is capped at 120 g per hour`() {
            val b = composer.bounds(CompositionTargets(2.0, 150.0))
            assertEquals(300.0, b.carbsTarget, 1e-9)
            assertEquals(240.0, b.carbsUpper, 1e-9)
        }

        /** BUG-082 : sur 5 min, une portion de 250 mL ne tient pas sous le plafond conseillé. */
        @Test
        fun `drink does not fit on a very short effort`() {
            val b = composer.bounds(CompositionTargets(5.0 / 60.0, 30.0, hydration(5.0)))
            assertTrue(b.waterPlanned)
            assertFalse(b.drinkFits)
        }
    }

    @Nested
    inner class Run {
        /** Ordre habituel sans estimation : étape glucides seule, la barre (plus gros pas) atteint 120 g pile. */
        @Test
        fun `usual order without hydration`() {
            val run = composer.PlanRun(listOf(STEP_GEL, STEP_BAR), CompositionTargets(2.0, 60.0), emptyMap())
            run.compose(PlanComposer.Choice(PlanComposer.DrinkChoice.USUAL, false))
            assertEquals(listOf(PlanLine(STEP_BAR, 3.0)), run.lines())
            assertEquals(120.0, run.totals().carbsGrams, 1e-9)
            assertFalse(run.limitReached)
        }

        /**
         * Eau d'abord : la boisson sucrée remplit l'eau jusqu'à la borne des glucides (8 pas = 120 g), l'eau plate
         * complète. Glucides d'abord (BUG-082) : 3 barres, puis l'eau plate seule (la boisson sucrée dépasserait).
         */
        @Test
        fun `carbs first changes the order of the steps`() {
            val favorites = listOf(STEP_BOTTLE, STEP_WATER, STEP_BAR)
            val run = composer.PlanRun(favorites, CompositionTargets(4.0, 30.0, hydration4h), emptyMap())

            run.compose(PlanComposer.Choice(PlanComposer.DrinkChoice.USUAL, false))
            assertEquals(listOf(PlanLine(STEP_BOTTLE, 4.0), PlanLine(STEP_WATER, 1.0)), run.lines())

            run.compose(PlanComposer.Choice(PlanComposer.DrinkChoice.USUAL, false, carbsFirst = true))
            assertEquals(listOf(PlanLine(STEP_WATER, 5.0), PlanLine(STEP_BAR, 3.0)), run.lines())
        }

        /** Sans cible de sodium ni eau prévue, les étapes d'essai rendent le plan de référence tel quel. */
        @Test
        fun `trial steps keep the reference when they do not apply`() {
            val run = composer.PlanRun(listOf(STEP_GEL, STEP_BAR), CompositionTargets(2.0, 60.0), emptyMap())
            val blocked = PlanComposer.BlockedSwap()
            val reference = run.compose(PlanComposer.Choice(PlanComposer.DrinkChoice.USUAL, false))
            assertSame(reference, run.carbsFirstWhenCarbsOut(reference, blocked))
            assertSame(reference, run.sodiumTrials(reference, blocked))
            assertSame(reference, run.carbsFirstWhenSodiumOut(reference, blocked))
            assertEquals(listOf(PlanLine(STEP_BAR, 3.0)), run.lines())
            assertEquals(Double.MAX_VALUE, blocked.score)
        }

        /** Chaque étape d'essai laisse l'état sur le plan qu'elle rend, quel que soit l'état de départ. */
        @Test
        fun `trial steps leave the state on the returned plan`() {
            val run = composer.PlanRun(
                listOf(STEP_BOTTLE, STEP_WATER, STEP_BAR),
                CompositionTargets(4.0, 30.0, hydration4h),
                emptyMap()
            )
            val blocked = PlanComposer.BlockedSwap()
            val reference = run.compose(PlanComposer.Choice(PlanComposer.DrinkChoice.USUAL, false))
            val expected = run.lines()
            run.compose(PlanComposer.Choice(PlanComposer.DrinkChoice.USUAL, false, carbsFirst = true))
            val kept = run.carbsFirstWhenCarbsOut(reference, blocked)
            assertSame(reference, kept)
            assertEquals(expected, run.lines())
        }
    }

    @Nested
    inner class Issues {
        /** Ordre fixe des raisons : plafond de glucides, eau, glucides, sodium, limite d'unités. */
        @Test
        fun `issues come in a fixed order`() {
            val targets = CompositionTargets(4.0, 150.0, hydration4h)
            val issues = composer.proposalIssues(
                emptyList(),
                targets,
                composer.bounds(targets),
                emptyList(),
                limitReached = true,
                blocked = PlanComposer.BlockedSwap()
            )
            assertEquals(
                listOf(
                    ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP,
                    ProposalIssue.NO_DRINK_FAVORITE,
                    ProposalIssue.NO_CARB_FAVORITE,
                    ProposalIssue.NO_SODIUM_FAVORITE,
                    ProposalIssue.UNIT_LIMIT_REACHED
                ),
                issues
            )
        }

        /** Plan dans toutes ses zones : aucune raison. */
        @Test
        fun `no issue when every gauge is in range`() {
            val targets = CompositionTargets(2.0, 60.0)
            val issues = composer.proposalIssues(
                listOf(STEP_BAR),
                targets,
                composer.bounds(targets),
                listOf(PlanLine(STEP_BAR, 3.0)),
                limitReached = false,
                blocked = PlanComposer.BlockedSwap()
            )
            assertTrue(issues.isEmpty(), "got $issues")
        }

        /** BUG-070 : aliment salé sans cible de glucides ⇒ favori salé inutilisable. */
        @Test
        fun `salty food without carb target is not usable`() {
            val targets = CompositionTargets(4.0, 0.0, hydration4h)
            val issues = composer.proposalIssues(
                listOf(STEP_BAR, STEP_WATER),
                targets,
                composer.bounds(targets),
                emptyList(),
                limitReached = false,
                blocked = PlanComposer.BlockedSwap()
            )
            assertEquals(
                listOf(ProposalIssue.WATER_TARGET_NOT_REACHED, ProposalIssue.SODIUM_FAVORITE_NOT_USABLE),
                issues
            )
        }

        /**
         * BUG-071 : un échange de boisson écarté par la seule règle des solides donne sa raison dédiée. Plan : eau dans
         * sa zone (2 750 mL), sodium 1 000 mg, sous sa zone.
         */
        @Test
        fun `blocked drink swap gives its dedicated reason`() {
            val targets = CompositionTargets(4.0, 0.0, hydration4h)
            val favorites = listOf(STEP_SALTY_WATER, STEP_WATER)
            val lines = listOf(PlanLine(STEP_SALTY_WATER, 2.0), PlanLine(STEP_WATER, 3.5))
            val bounds = composer.bounds(targets)
            fun issues(blocked: PlanComposer.BlockedSwap) =
                composer.proposalIssues(favorites, targets, bounds, lines, limitReached = false, blocked = blocked)

            assertEquals(listOf(ProposalIssue.SODIUM_TARGET_NOT_REACHED), issues(PlanComposer.BlockedSwap()))
            val blocked = PlanComposer.BlockedSwap().apply { record(0.0, 9.0) }
            assertEquals(listOf(ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS), issues(blocked))
        }
    }

    @Nested
    inner class TrialChecks {
        private val bounds = composer.bounds(CompositionTargets(2.0, 60.0))

        private fun totals(carbs: Double, water: Double = 0.0) = PlanTotals(carbs, water, 0.0, 0.0, carbs, 0.0)

        /** Référence dans la zone des glucides : l'essai doit y rester. */
        @Test
        fun `carbs must stay in range when the reference is`() {
            assertTrue(composer.keepsCarbsAndWater(totals(120.0), totals(110.0), bounds))
            assertFalse(composer.keepsCarbsAndWater(totals(120.0), totals(100.0), bounds))
        }

        /** Référence hors zone : l'essai ne doit pas s'éloigner de la cible. */
        @Test
        fun `carbs must not move away when the reference is out of range`() {
            assertTrue(composer.keepsCarbsAndWater(totals(80.0), totals(90.0), bounds))
            assertTrue(composer.keepsCarbsAndWater(totals(80.0), totals(160.0), bounds))
            assertFalse(composer.keepsCarbsAndWater(totals(80.0), totals(70.0), bounds))
        }

        /** L'eau ne doit pas s'éloigner de sa cible (0 sans estimation). */
        @Test
        fun `water must not move away from its target`() {
            assertTrue(composer.keepsCarbsAndWater(totals(120.0, 500.0), totals(120.0, 500.0), bounds))
            assertFalse(composer.keepsCarbsAndWater(totals(120.0, 0.0), totals(120.0, 250.0), bounds))
        }

        /** D2 : au plus 2 solides par heure. */
        @Test
        fun `at most two solids per hour`() {
            assertTrue(composer.solidsPerHourAllowed(4.0, 2.0))
            assertFalse(composer.solidsPerHourAllowed(5.0, 2.0))
        }
    }
}

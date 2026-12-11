package app.fuel.engine.multisport

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.MultisportParameters
import app.fuel.engine.RecoveryParameters
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WaterVenue
import app.fuel.engine.multisport.MultisportFixtures.FULL
import app.fuel.engine.multisport.MultisportFixtures.HALF
import app.fuel.engine.multisport.MultisportFixtures.PRESETS
import app.fuel.engine.multisport.MultisportFixtures.SPRINT
import app.fuel.engine.multisport.MultisportFixtures.STANDARD
import app.fuel.engine.multisport.MultisportFixtures.alone
import app.fuel.engine.multisport.MultisportFixtures.bike
import app.fuel.engine.multisport.MultisportFixtures.preset
import app.fuel.engine.multisport.MultisportFixtures.run
import app.fuel.engine.multisport.MultisportFixtures.success
import app.fuel.engine.multisport.MultisportFixtures.swim
import app.fuel.engine.multisport.MultisportFixtures.triathlon
import app.fuel.engine.multisport.MultisportFixtures.withShare
import app.fuel.engine.recovery.RecoveryAdvice
import app.fuel.engine.session.AfterAdvice
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.CarbSnackAdvice
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.NoIntakeReason
import app.fuel.engine.session.SessionAdvice
import app.fuel.engine.session.SessionIntensity
import app.fuel.engine.session.WaterConditions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * `MultisportEngine` (ticket 085-c ; ADR 014 § 2 et 3 ; valeurs du PO du 09/12/2026) avec `EngineParameters.DEFAULT` :
 * les règles livrées, aucune construite dans le test (sauf mention).
 */
class MultisportEngineTest {
    private val delta = 1e-9

    // --- Porte d'entrée : un appel de SessionEngine par segment, durée du segment ---------------------------------

    @Test
    fun `each sport segment is SessionEngine on its own duration, before the triathlon rules`() {
        for (p in PRESETS) {
            val input = preset(p)
            val result = success(input)
            assertEquals(alone(input.bike).carbs.values.targetGramsPerHour, result.bike.baseCarbsGramsPerHour, p.name)
            assertEquals(alone(input.run).carbs.values.targetGramsPerHour, result.run.baseCarbsGramsPerHour, p.name)
            assertEquals(p.bike, result.bike.result.durationMinutes)
            assertEquals(p.run, result.run.result.durationMinutes)
            assertEquals(p.swim, result.swim.result.durationMinutes)
            assertEquals(p.total, result.totalDurationMinutes, delta)
            // Tables lues sur la durée du segment (valeur 10 du PO) : la durée du calcul du vélo est la sienne.
            assertEquals(p.bike / 60.0, result.bike.result.carbs.step(StepId.DURATION)!!, delta)
        }
    }

    @Test
    fun `without catch-up nor short format, bike and run are the simple sessions with their water share`() {
        // Natation très facile de 10 min : besoin théorique nul, donc aucun rattrapage ; total > 150 min.
        // Intestin entraîné : plafond de la course du triathlon à 90 g/h, sans effet ici (plafond de la course ≤ 90).
        val input = triathlon(
            10.0,
            4.0,
            120.0,
            2.0,
            60.0,
            swimLevel = IntensityLevel.VERY_EASY,
            athlete = Athlete(bodyMassKg = 70.0, trainedGut = true)
        )
        val result = success(input)
        assertEquals(0.0, result.catchUp.deficitGrams)
        // Ticket 124 (moteur v12) : seule l'eau change, par la part de la marge du triathlon ; les glucides sont ceux
        // de la séance simple.
        val margin = result.sharedFluidDeficit
        assertEquals(withShare(input.bike, margin.bikeMl), result.bike.result)
        assertEquals(withShare(input.run, margin.runMl), result.run.result)
        assertEquals(alone(input.bike).carbs, result.bike.result.carbs)
        assertEquals(alone(input.run).carbs, result.run.result.carbs)
        assertEquals(emptyList<CarbAdjustment>(), result.bike.adjustments)
        assertEquals(emptyList<CarbAdjustment>(), result.run.adjustments)
    }

    @Test
    fun `legs and their positions follow the fixed triathlon order`() {
        assertEquals(listOf(0, 1, 2, 3, 4), MultisportLeg.entries.map { it.position })
        assertEquals(
            listOf(Sport.SWIMMING, null, Sport.CYCLING, null, Sport.RUNNING),
            MultisportLeg.entries.map { it.sport }
        )
        val result = success(preset(HALF))
        assertEquals(listOf(MultisportLeg.SWIM, MultisportLeg.BIKE, MultisportLeg.RUN), result.segments.map { it.leg })
        assertEquals(12, result.engineVersion)
        assertEquals(EngineParameters.DEFAULT, result.parameters)
    }

    // --- Natation : aucune prise, ni conseil, ni accompagnateur, ni détail de la sueur ---------------------------

    @Test
    fun `the swim has no intake and keeps none of its own advice, warnings or sweat detail`() {
        // 130 min : au-delà du seuil « accompagnateur » (120 min) d'une séance simple en eau libre sans ravitaillement.
        val input = triathlon(130.0, 5.0, 300.0, 3.0, 240.0)
        val simple = alone(input.swim)
        assertTrue(simple.advice.warnings.isNotEmpty(), "séance simple : accompagnateur")
        assertTrue(simple.hydration.steps.isNotEmpty() && simple.hydration.assumptions.isNotEmpty())

        val swim = success(input).swim
        assertEquals(IntakesDuringEffort.None(NoIntakeReason.NO_FEED_SUPPORT), swim.result.intakesDuring)
        assertEquals(0.0, swim.result.carbs.values.targetGramsPerHour)
        assertEquals(0.0, swim.result.hydration.values.waterTotalMl)
        assertEquals(0.0, swim.result.hydration.values.sodiumTotalMg)
        assertEquals(SessionAdvice.NONE, swim.result.advice)
        assertEquals(emptyList<Any>(), swim.result.hydration.steps)
        assertEquals(emptyList<Any>(), swim.result.hydration.warnings)
        assertEquals(emptyList<Any>(), swim.result.hydration.assumptions)
        assertEquals(emptyList<CarbAdjustment>(), swim.adjustments)
        assertEquals(0.0, swim.baseCarbsGramsPerHour)
        assertNull(swim.compositionTargets().stopLimits)
        assertEquals(EngineParameters.DEFAULT.scheduleFor(Sport.SWIMMING), swim.schedule)
    }

    @Test
    fun `the swim theoretical need is the deficit`() {
        val input = preset(FULL)
        val result = success(input)
        val theoretical = alone(input.swim).theoreticalCarbs!!
        assertEquals(theoretical, result.swim.result.theoreticalCarbs)
        assertEquals(theoretical.totalGrams, result.catchUp.deficitGrams)
        assertTrue(theoretical.totalGrams > 0.0)
    }

    // --- Rattrapage ----------------------------------------------------------------------------------------------

    @Test
    fun `the swim deficit is spread evenly over the whole bike, below its cap`() {
        val input = preset(HALF)
        val result = success(input)
        val bikeAlone = alone(input.bike)
        val hours = HALF.bike / 60.0
        val deficit = result.catchUp.deficitGrams
        assertTrue(deficit > 0.0)
        assertEquals(deficit, result.catchUp.addedGrams, delta)
        assertEquals(0.0, result.catchUp.droppedGrams, delta)
        val target = bikeAlone.carbs.values.targetGramsPerHour + deficit / hours
        assertEquals(target, result.bike.result.carbs.values.targetGramsPerHour, delta)
        assertEquals(target * hours, result.bike.result.carbs.values.totalGrams, delta)
        assertEquals(target, result.bike.result.carbs.step(StepId.TARGET_PER_HOUR)!!, delta)
        assertEquals(target * hours, result.bike.result.carbs.step(StepId.TOTAL)!!, delta)
        assertEquals(deficit / hours, result.catchUp.addedGramsPerHour(HALF.bike), delta)
        assertTrue(target <= result.bike.result.carbs.step(StepId.SOFT_CAP)!!)
        assertEquals(listOf(CarbAdjustment.CATCH_UP), result.bike.adjustments)
        assertEquals(emptyList<MultisportWarning>(), result.warnings)
    }

    @Test
    fun `water and sodium are never carried over to the bike`() {
        for (p in PRESETS) {
            val input = preset(p)
            val result = success(input)
            // Ticket 124 : chaque segment avec sa part de la marge, rien de l'eau de la natation (nulle) reporté.
            val margin = result.sharedFluidDeficit
            assertEquals(withShare(input.bike, margin.bikeMl).hydration, result.bike.result.hydration, p.name)
            assertEquals(withShare(input.run, margin.runMl).hydration, result.run.result.hydration, p.name)
        }
    }

    @Test
    fun `the catch-up stops at the bike cap and the rest is dropped`() {
        // Ironman, vélo IF 0,70 : 82,6 g/h, plafond 90 g/h sur 6 h 15 ⇒ 46,3 g de place pour 53,3 g de déficit.
        val result = success(preset(FULL))
        val cap = result.bike.result.carbs.step(StepId.SOFT_CAP)!!
        assertEquals(90.0, cap, delta)
        assertEquals(cap, result.bike.result.carbs.values.targetGramsPerHour, delta)
        val headroom = (cap - result.bike.baseCarbsGramsPerHour) * FULL.bike / 60.0
        assertEquals(headroom, result.catchUp.addedGrams, delta)
        assertEquals(result.catchUp.deficitGrams - headroom, result.catchUp.droppedGrams, delta)
        assertTrue(result.catchUp.droppedGrams in 0.0..10.0, "${result.catchUp.droppedGrams}")
        assertEquals(emptyList<MultisportWarning>(), result.warnings)
    }

    @Test
    fun `a bike already at its cap takes nothing and a surplus above 10 g is signalled`() {
        // Vélo au plafond (IF 1,0 sur 5 h : bien au-dessus de 90 g/h brut) ; natation Course de 80 min, déficit > 10 g.
        val result = success(triathlon(80.0, 8.0, 300.0, 5.0, 200.0, bikeIf = 1.0))
        assertEquals(result.bike.baseCarbsGramsPerHour, result.bike.result.carbs.values.targetGramsPerHour)
        assertEquals(0.0, result.catchUp.addedGrams)
        assertEquals(result.catchUp.deficitGrams, result.catchUp.droppedGrams)
        assertTrue(result.catchUp.droppedGrams > 10.0)
        assertEquals(listOf(MultisportWarning.CATCH_UP_SURPLUS_DROPPED), result.warnings)
        assertEquals(emptyList<CarbAdjustment>(), result.bike.adjustments)
    }

    @Test
    fun `the surplus warning is strictly above its threshold`() {
        // Intestin entraîné : le plafond de la course du triathlon (90 g/h) ne lie pas ; sans : voir `MultisportRunCapTest`.
        val input =
            triathlon(
                80.0,
                8.0,
                300.0,
                5.0,
                200.0,
                bikeIf = 1.0,
                athlete = Athlete(bodyMassKg = 70.0, trainedGut = true)
            )
        val dropped = success(input).catchUp.droppedGrams
        val at = EngineParameters.DEFAULT.copy(multisport = MultisportParameters(catchUpSurplusWarningGrams = dropped))
        assertEquals(emptyList<MultisportWarning>(), success(input, at).warnings)
        val below = EngineParameters.DEFAULT.copy(
            multisport = MultisportParameters(catchUpSurplusWarningGrams = dropped - 0.001)
        )
        assertEquals(listOf(MultisportWarning.CATCH_UP_SURPLUS_DROPPED), success(input, below).warnings)
    }

    // --- Course, transitions ---------------------------------------------------------------------------------------

    @Test
    fun `the run gets no catch-up and keeps its own caps`() {
        // Intestin entraîné : le plafond de la course du triathlon (90 g/h) ne lie pas ; sans : voir `MultisportRunCapTest`.
        val input =
            triathlon(
                80.0,
                8.0,
                300.0,
                5.0,
                200.0,
                bikeIf = 1.0,
                athlete = Athlete(bodyMassKg = 70.0, trainedGut = true)
            )
        val result = success(input)
        assertTrue(result.catchUp.droppedGrams > 0.0)
        assertEquals(withShare(input.run, result.sharedFluidDeficit.runMl), result.run.result)
        assertEquals(alone(input.run).carbs, result.run.result.carbs)
        assertEquals(EngineParameters.DEFAULT.scheduleFor(Sport.RUNNING), result.run.schedule)
    }

    @Test
    fun `transitions take no intake but count in the total duration`() {
        val with = success(triathlon(40.0, 5.0, 175.0, 3.0, 125.0))
        val without = success(triathlon(40.0, 0.0, 175.0, 0.0, 125.0))
        assertEquals(5.0, with.t1Minutes)
        assertEquals(3.0, with.t2Minutes)
        assertEquals(without.totalDurationMinutes + 8.0, with.totalDurationMinutes, delta)
        assertEquals(without.totals.carbsGrams, with.totals.carbsGrams, delta)
        // Ticket 124 : sans boisson, mais leur perte entame la marge du triathlon, d'où un peu plus d'eau prévue.
        assertEquals(0.0, without.sharedFluidDeficit.transitionsMl)
        assertEquals(
            with.expectedBodyMassLoss.t1Ml + with.expectedBodyMassLoss.t2Ml,
            with.sharedFluidDeficit.transitionsMl,
            delta
        )
        assertTrue(with.totals.waterMl > without.totals.waterMl)
        assertTrue(with.totals.sodiumMg > without.totals.sodiumMg)
    }

    @Test
    fun `a negative or non finite transition is refused, zero is accepted`() {
        val engine = MultisportEngine()
        for (bad in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals(
                EngineResult.Invalid(listOf(InputError.DURATION_NOT_POSITIVE)),
                engine.calculate(triathlon(40.0, bad, 175.0, 3.0, 125.0))
            )
            assertEquals(
                EngineResult.Invalid(listOf(InputError.DURATION_NOT_POSITIVE)),
                engine.calculate(triathlon(40.0, 5.0, 175.0, bad, 125.0))
            )
        }
        assertTrue(engine.calculate(triathlon(40.0, 0.0, 175.0, 0.0, 125.0)) is EngineResult.Success)
    }

    @Test
    fun `segment errors are gathered in the segment order, without duplicates`() {
        val input = MultisportInput(
            swim(40.0).copy(intensity = SessionIntensity.Perceived.Rpe(0)),
            -1.0,
            bike(175.0, intensityFactor = 3.0),
            -2.0,
            run(125.0).copy(intensity = SessionIntensity.Perceived.Rpe(11))
        )
        assertEquals(
            EngineResult.Invalid(
                listOf(
                    InputError.RPE_OUT_OF_RANGE,
                    InputError.DURATION_NOT_POSITIVE,
                    InputError.INTENSITY_FACTOR_OUT_OF_RANGE
                )
            ),
            MultisportEngine().calculate(input)
        )
        // Une seule erreur, sur la course : le triathlon est refusé.
        val runOnly = triathlon(40.0, 5.0, 175.0, 3.0, -10.0)
        assertEquals(
            EngineResult.Invalid(listOf(InputError.DURATION_NOT_POSITIVE)),
            MultisportEngine().calculate(runOnly)
        )
        val bikeOnly = triathlon(40.0, 5.0, 175.0, 3.0, 125.0, bikeIf = 0.0)
        assertTrue(MultisportEngine().calculate(bikeOnly) is EngineResult.Invalid)
    }

    /** Contrat de l'entrée vérifié par le moteur : erreur propre, jamais d'exception (remarque 8 de la QA, BUG-211). */
    @Test
    fun `an inconsistent triathlon input gives a clean error`() {
        val ok = triathlon(40.0, 5.0, 175.0, 3.0, 125.0)
        val inconsistent = listOf(
            ok.copy(swim = ok.run),
            ok.copy(bike = ok.run),
            ok.copy(run = ok.bike),
            ok.copy(swim = ok.swim.copy(feedSupport = true)),
            ok.copy(swim = ok.swim.copy(water = WaterConditions(WaterVenue.POOL))),
            ok.copy(swim = ok.swim.copy(water = null)),
            // Incohérent et invalide à la fois : l'incohérence seule est rendue.
            ok.copy(swim = ok.run, t1Minutes = -1.0)
        )
        for (input in inconsistent) {
            assertEquals(
                EngineResult.Invalid(listOf(InputError.MULTISPORT_INCONSISTENT)),
                MultisportEngine().calculate(input),
                input.toString()
            )
        }
    }

    // --- Fenêtres sans glucides ------------------------------------------------------------------------------------

    @Test
    fun `bike windows are 15 min at the start and none at the end, run keeps 10 and 15, scheduleFor unchanged`() {
        val parameters = EngineParameters.DEFAULT
        val result = success(preset(HALF))
        assertEquals(
            parameters.scheduleFor(Sport.CYCLING).copy(noCarbFirstMinutes = 15.0, noCarbLastMinutes = 0.0),
            result.bike.schedule
        )
        assertEquals(10.0, result.run.schedule.noCarbFirstMinutes)
        assertEquals(15.0, result.run.schedule.noCarbLastMinutes)
        // Séances simples : 10 / 15 min, inchangé.
        assertEquals(10.0, parameters.scheduleFor(Sport.CYCLING).noCarbFirstMinutes)
        assertEquals(15.0, parameters.scheduleFor(Sport.CYCLING).noCarbLastMinutes)
        // Les fenêtres ne bloquent que les glucides : piste « boire en continu » du vélo.
        assertFalse(result.bike.schedule.windowsApplyToAllIntakes)
    }

    // --- Avant / après, récupération -------------------------------------------------------------------------------

    @Test
    fun `before and after advice are given once, from the swimming rules on the total duration`() {
        val result = success(preset(STANDARD))
        assertEquals(
            SessionAdvice(
                before = listOf(BeforeAdvice.CARB_MEAL, BeforeAdvice.WATER_GLASS, BeforeAdvice.CARB_SNACK),
                snack = CarbSnackAdvice(30.0, 60.0, 60.0, latestMinutesBefore = 15.0),
                after = listOf(AfterAdvice.DRINK_TO_THIRST, AfterAdvice.USUAL_MEAL),
                warnings = emptyList()
            ),
            result.advice
        )
        assertEquals(SessionAdvice.NONE, result.bike.result.advice)
        assertEquals(SessionAdvice.NONE, result.run.result.advice)
        val defaults = RecoveryParameters()
        assertEquals(
            RecoveryAdvice(defaults.minCarbGrams, defaults.maxCarbGrams, defaults.withinMinutes),
            result.recovery
        )
    }

    @Test
    fun `the snack threshold reads the total duration, not the swim`() {
        // Natation de 18 min (pas de collation en séance simple : < 75 min) ; total 75 min pile : collation.
        val atThreshold = success(triathlon(18.0, 2.0, 30.0, 2.0, 23.0))
        assertEquals(75.0, atThreshold.totalDurationMinutes)
        assertTrue(BeforeAdvice.CARB_SNACK in atThreshold.advice.before)
        assertTrue(alone(swim(18.0)).advice.snack == null)
        val below = success(triathlon(18.0, 2.0, 30.0, 2.0, 22.0))
        assertFalse(BeforeAdvice.CARB_SNACK in below.advice.before)
        assertNull(below.advice.snack)
        assertEquals(listOf(BeforeAdvice.CARB_MEAL, BeforeAdvice.WATER_GLASS), below.advice.before)
    }

    @Test
    fun `no escort warning for a long swim in a triathlon`() {
        val result = success(triathlon(150.0, 5.0, 300.0, 3.0, 240.0))
        assertEquals(emptyList<Any>(), result.advice.warnings)
    }

    // --- Résultat : totaux, composition ----------------------------------------------------------------------------

    @Test
    fun `totals are the sum of the segments, averaged over the total duration`() {
        for (p in PRESETS) {
            val result = success(preset(p))
            val segments = result.segments.map { it.result }
            val carbs = segments.sumOf { it.carbs.values.totalGrams }
            val water = segments.sumOf { it.hydration.values.waterTotalMl }
            val sodium = segments.sumOf { it.hydration.values.sodiumTotalMg }
            assertEquals(MultisportTotals(p.total, carbs, water, sodium), result.totals)
            assertEquals(carbs / (p.total / 60.0), result.totals.carbsGramsPerHour, delta)
            assertEquals(water / (p.total / 60.0), result.totals.waterMlPerHour, delta)
            assertEquals(sodium / (p.total / 60.0), result.totals.sodiumMgPerHour, delta)
        }
    }

    @Test
    fun `composition targets are given per segment, without stop limits`() {
        val result = success(preset(HALF))
        for (segment in listOf(result.bike, result.run)) {
            val targets = segment.compositionTargets()
            assertEquals(segment.result.durationMinutes / 60.0, targets.durationHours, delta)
            assertEquals(segment.result.carbs.values.targetGramsPerHour, targets.carbsGramsPerHour)
            assertEquals(segment.result.carbs.step(StepId.SOFT_CAP), targets.sessionCarbsSoftCapGramsPerHour)
            assertNull(targets.stopLimits)
        }
    }

    @Test
    fun `trained gut raises the bike cap read on the bike duration`() {
        val gut = success(preset(FULL, Athlete(bodyMassKg = 70.0, trainedGut = true)))
        // Intestin entraîné : 120 g/h au-delà de 2 h 30 ⇒ tout le déficit de l'Ironman passe sur le vélo.
        assertEquals(gut.catchUp.deficitGrams, gut.catchUp.addedGrams, delta)
        assertEquals(120.0, gut.totalCarbsCap.gramsPerHour)
        assertEquals(120.0, gut.bike.result.carbs.step(StepId.SOFT_CAP)!!, delta)
    }

    @Test
    fun `the sprint preset is in short format and the standard one is not`() {
        assertTrue(success(preset(SPRINT)).shortFormat)
        assertFalse(success(preset(STANDARD)).shortFormat)
    }

    @Test
    fun `catch-up per hour is the added grams over the bike hours`() {
        assertEquals(10.0, CatchUp(30.0, 20.0, 10.0).addedGramsPerHour(120.0), delta)
    }
}

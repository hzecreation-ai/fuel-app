package app.fuel.engine.multisport

import app.fuel.engine.CyclingParameters
import app.fuel.engine.DuringEffortPolicy
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.MultisportParameters
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.multisport.MultisportFixtures.FULL
import app.fuel.engine.multisport.MultisportFixtures.HALF
import app.fuel.engine.multisport.MultisportFixtures.PRESETS
import app.fuel.engine.multisport.MultisportFixtures.alone
import app.fuel.engine.multisport.MultisportFixtures.bikePerceived
import app.fuel.engine.multisport.MultisportFixtures.preset
import app.fuel.engine.multisport.MultisportFixtures.run
import app.fuel.engine.multisport.MultisportFixtures.success
import app.fuel.engine.multisport.MultisportFixtures.swim
import app.fuel.engine.multisport.MultisportFixtures.triathlon
import app.fuel.engine.session.Athlete
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * BUG-211 : les glucides d'un segment du triathlon (`capped`, `rawTargetGramsPerHour`, avertissements) sont cohérents
 * avec la cible finale (contrat de `MultisportSegmentResult.result`) ; règles des sports inadaptées : erreur propre.
 */
class MultisportSegmentConsistencyTest {
    private val delta = 1e-9
    private val untrained = Athlete(bodyMassKg = 70.0)
    private val trained = Athlete(bodyMassKg = 70.0, trainedGut = true)

    private fun MultisportSegmentResult.capped() = result.carbs.values.capped
    private fun MultisportSegmentResult.warnings() = result.carbs.warnings
    private fun MultisportSegmentResult.target() = result.carbs.values.targetGramsPerHour
    private fun MultisportSegmentResult.raw() = result.carbs.values.rawTargetGramsPerHour

    @Test
    fun `an Ironman run without a trained gut is capped at 60 and says so`() {
        val result = success(preset(FULL, untrained))
        assertEquals(60.0, result.run.target(), delta)
        assertEquals(88.75, result.run.raw(), 1e-6)
        assertTrue(result.run.capped())
        assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in result.run.warnings())
        assertEquals(listOf(CarbAdjustment.RUN_CAP), result.run.adjustments)
        // Vélo : 90 g/h, sous son besoin avec tout le déficit de la natation (82,59 + 53,33 / 6,25 = 91,13 g/h).
        assertEquals(90.0, result.bike.target(), delta)
        assertEquals(
            alone(preset(FULL, untrained).bike).carbs.values.rawTargetGramsPerHour + 53.333333333 / 6.25,
            result.bike.raw(),
            1e-6
        )
        assertTrue(result.bike.capped())
        assertEquals(1, result.bike.warnings().count { it == WarningCode.CAPPED_AT_SOFT_CAP })
    }

    @Test
    fun `with a trained gut nothing caps the 70_3 nor the Ironman run`() {
        for (p in listOf(HALF, FULL)) {
            val result = success(preset(p, trained))
            assertFalse(result.run.capped(), p.name)
            assertTrue(WarningCode.CAPPED_AT_SOFT_CAP !in result.run.warnings(), p.name)
            assertEquals(result.run.raw(), result.run.target(), delta, p.name)
            // Tout le déficit rattrapé : la cible du vélo est son besoin, rien n'est plafonné.
            assertEquals(result.catchUp.deficitGrams, result.catchUp.addedGrams, delta, p.name)
            assertFalse(result.bike.capped(), p.name)
            assertEquals(result.bike.raw(), result.bike.target(), 1e-9, p.name)
        }
        // 70.3 sans intestin entraîné : course plafonnée (61,7 → 60), vélo non (rattrapage complet).
        val half = success(preset(HALF, untrained))
        assertTrue(half.run.capped())
        assertFalse(half.bike.capped())
    }

    /** Pour tous les formats préremplis : `capped` ⇔ `CAPPED_AT_SOFT_CAP` ⇔ 0 < cible < besoin. */
    @Test
    fun `capped, its warning and the raw target agree on every preset`() {
        for (p in PRESETS) {
            for (athlete in listOf(untrained, trained)) {
                val result = success(preset(p, athlete))
                for (segment in listOf(result.bike, result.run)) {
                    val name = "${p.name} ${athlete.trainedGut} ${segment.leg}"
                    val expected = segment.target() > 0.0 && segment.target() < segment.raw() - delta
                    assertEquals(expected, segment.capped(), name)
                    assertEquals(expected, WarningCode.CAPPED_AT_SOFT_CAP in segment.warnings(), name)
                }
            }
        }
    }

    @Test
    fun `the short format cap is a cap, a zero rule is not`() {
        // Vélo 1 h 40 à IF 1,0 en format court : ramené à 60 g/h.
        val capped = success(triathlon(15.0, 3.0, 100.0, 2.0, 30.0, bikeIf = 1.0))
        assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_CAP), capped.bike.adjustments)
        assertTrue(capped.bike.capped())
        assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in capped.bike.warnings())

        // 74 min au total, vélo seul plafonné (plafond du vélo abaissé à 10 g/h) : cible 0, ni « plafonné » ni avertissement.
        val input = triathlon(10.0, 2.0, 31.0, 2.0, 29.0, bikeIf = 1.0)
        val lowBikeCap = EngineParameters.DEFAULT.copy(cycling = CyclingParameters(softCapGramsPerHour = 10.0))
        assertTrue(alone(input.bike, lowBikeCap).carbs.values.capped, "le vélo seul doit être plafonné")
        val zero = success(input, lowBikeCap)
        assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_NO_CARBS), zero.bike.adjustments)
        assertEquals(0.0, zero.bike.target())
        assertFalse(zero.bike.capped())
        assertTrue(WarningCode.CAPPED_AT_SOFT_CAP !in zero.bike.warnings())
    }

    @Test
    fun `the short format floor is not a cap and removes the no intake warning`() {
        // Course très facile de 40 min, 135 min au total : la matrice donne 0 g/h, le plancher impose 30.
        val input = triathlon(20.0, 3.0, 70.0, 2.0, 40.0, runLevel = IntensityLevel.VERY_EASY)
        assertTrue(WarningCode.SHORT_SESSION_NO_INTAKE in alone(input.run).carbs.warnings, "course seule à 0 g/h")
        val result = success(input)
        assertEquals(listOf(CarbAdjustment.SHORT_FORMAT_FLOOR), result.run.adjustments)
        assertEquals(30.0, result.run.target())
        assertFalse(result.run.capped())
        assertTrue(WarningCode.SHORT_SESSION_NO_INTAKE !in result.run.warnings())

        // Segment de 30 min mis à 0 : l'avertissement « 0 g/h » de la méthode reste vrai, il est gardé.
        val shortRun = triathlon(15.0, 3.0, 50.0, 2.0, 30.0, runLevel = IntensityLevel.EASY)
        val aloneWarnings = alone(shortRun.run).carbs.warnings
        assertEquals(aloneWarnings, success(shortRun).run.warnings())
    }

    @Test
    fun `a total cap reduction marks bike and run as capped`() {
        val parameters = EngineParameters.DEFAULT.copy(
            cycling = CyclingParameters(softCapGramsPerHour = 40.0),
            multisport = MultisportParameters(runCarbCapGramsPerHour = 120.0, trainedGutRunCarbCapGramsPerHour = 120.0)
        )
        val input = MultisportInput(
            swim(10.0, IntensityLevel.VERY_EASY),
            2.0,
            bikePerceived(240.0, IntensityLevel.RACE),
            2.0,
            run(240.0)
        )
        val result = success(input, parameters)
        assertTrue(CarbAdjustment.TOTAL_CAP in result.run.adjustments)
        for (segment in listOf(result.bike, result.run)) {
            assertTrue(segment.capped(), "${segment.leg}")
            assertTrue(WarningCode.CAPPED_AT_SOFT_CAP in segment.warnings(), "${segment.leg}")
        }
    }

    /** Règles des sports inadaptées au triathlon : erreur propre (remarque 8 de la QA), jamais d'exception. */
    @Test
    fun `sport rules that do not fit a triathlon give a clean error`() {
        fun with(sport: Sport, policy: DuringEffortPolicy): EngineParameters {
            val rules = EngineParameters.DEFAULT.rulesFor(sport).copy(duringEffort = policy)
            return EngineParameters.DEFAULT.copy(sportRules = EngineParameters.DEFAULT.sportRules + (sport to rules))
        }
        // Natation de 100 min : au-delà de la durée minimale des prises de la natation (90 min).
        val input = triathlon(100.0, 5.0, 175.0, 3.0, 125.0)
        for (parameters in listOf(
            with(Sport.SWIMMING, DuringEffortPolicy.ALWAYS),
            with(Sport.CYCLING, DuringEffortPolicy.NEVER),
            with(Sport.RUNNING, DuringEffortPolicy.NEVER)
        )) {
            assertEquals(
                EngineResult.Invalid(listOf(InputError.MULTISPORT_INCONSISTENT)),
                MultisportEngine(parameters).calculate(input)
            )
        }
    }
}

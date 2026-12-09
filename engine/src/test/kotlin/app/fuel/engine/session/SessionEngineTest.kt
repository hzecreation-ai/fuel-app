package app.fuel.engine.session

import app.fuel.engine.AssumptionCode
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.StepId
import app.fuel.engine.SweatProfile
import app.fuel.engine.SweatSaltiness
import app.fuel.engine.cycling.CarbValues
import app.fuel.engine.cycling.CyclingCarbCalculator
import app.fuel.engine.cycling.CyclingInput
import app.fuel.engine.cycling.CyclingIntensity
import app.fuel.engine.hydration.HydrationCalculator
import app.fuel.engine.hydration.HydrationInput
import app.fuel.engine.hydration.HydrationIntensity
import app.fuel.engine.hydration.HydrationResult
import app.fuel.engine.perceived.PerceivedEffortCarbCalculator
import app.fuel.engine.perceived.PerceivedEffortInput
import app.fuel.engine.perceived.PerceivedIntensity
import app.fuel.engine.perceived.TrailCourse
import app.fuel.engine.recovery.RecoveryAdvice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * Porte d'entrée `SessionEngine` (ticket 110, ADR 013 § 2) : chaque branche de l'aiguillage repris de l'appli
 * (moteur v7), comparée aux calculateurs appelés directement. Le corpus figé du ticket 109 (`:app`) prouve en plus
 * l'identité sur 2 553 cas.
 */
class SessionEngineTest {
    private val engine = SessionEngine()
    private val cycling = CyclingCarbCalculator()
    private val perceived = PerceivedEffortCarbCalculator()
    private val hydration = HydrationCalculator()

    private fun success(input: SessionInput): SessionResult {
        val result = engine.calculate(input)
        check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
        return result.value
    }

    private fun errors(input: SessionInput): List<InputError> {
        val result = engine.calculate(input)
        check(result is EngineResult.Invalid) { "attendu des erreurs, obtenu $result" }
        return result.errors
    }

    private fun hydrationOf(input: HydrationInput): HydrationResult =
        (hydration.calculate(input) as EngineResult.Success).value

    @Test
    fun `cycling with an intensity factor uses the power method and its intensity factor for hydration`() {
        val input = SessionInput(
            sport = Sport.CYCLING,
            intensity = SessionIntensity.Power.ByIntensityFactor(
                intensityFactor = 0.70,
                ftpWatts = 210.0,
                variabilityIndex = 1.05,
                plannedWorkJoules = 800_000.0
            ),
            durationMinutes = 150.0,
            air = AirConditions(28.0, 60.0, 33.0, 50.0),
            athlete = Athlete(SweatProfile.HEAVY, SweatSaltiness.HIGH, 72.0, trainedGut = true)
        )

        val result = success(input)

        val expectedCarbs = (
            cycling.calculate(
                CyclingInput(150.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70, 1.05), 800_000.0, trainedGut = true)
            ) as EngineResult.Success
            ).value
        assertEquals(expectedCarbs.values, result.carbs.values)
        assertEquals(expectedCarbs.steps, result.carbs.steps)
        assertEquals(expectedCarbs.warnings, result.carbs.warnings)
        assertEquals(expectedCarbs.assumptions, result.carbs.assumptions)
        assertEquals(expectedCarbs.recovery, result.carbs.recovery)
        val expectedHydration = hydrationOf(
            HydrationInput(
                durationMinutes = 150.0,
                intensity = HydrationIntensity.IntensityFactor(expectedCarbs.step(StepId.INTENSITY_FACTOR)!!),
                temperatureCelsius = 28.0,
                relativeHumidityPercent = 60.0,
                sweatProfile = SweatProfile.HEAVY,
                sweatSaltiness = SweatSaltiness.HIGH,
                bodyMassKg = 72.0,
                peakTemperatureCelsius = 33.0,
                peakRelativeHumidityPercent = 50.0
            )
        )
        assertEquals(expectedHydration, result.hydration)
        assertEquals(150.0, result.durationMinutes)
        assertEquals(ENGINE_VERSION, result.engineVersion)
        assertSame(EngineParameters.DEFAULT, result.parameters)
    }

    @Test
    fun `average power and VI give hydration the intensity factor computed by the cycling method`() {
        // L'IF déclaré (hors plage) est ignoré : seule l'étape INTENSITY_FACTOR du vélo compte.
        val input = SessionInput(
            sport = Sport.CYCLING,
            intensity = SessionIntensity.Power.ByAveragePower(
                averagePowerWatts = 180.0,
                ftpWatts = 250.0,
                variabilityIndex = 1.10,
                intensityFactor = 9.0
            ),
            durationMinutes = 120.0
        )

        val result = success(input)

        val expectedCarbs = (
            cycling.calculate(CyclingInput(120.0, 250.0, CyclingIntensity.ByAveragePower(180.0, 1.10))) as
                EngineResult.Success
            ).value
        assertEquals(expectedCarbs.steps, result.carbs.steps)
        assertEquals(
            hydrationOf(HydrationInput(120.0, HydrationIntensity.IntensityFactor(180.0 * 1.10 / 250.0))).values,
            result.hydration.values
        )
    }

    /**
     * Ticket 111 (D1) : oracle déplacé de `MethodFactsEngineEntryQaTest` (`:app`), qui ne voit plus le calculateur
     * vélo (`internal`). Exemple de la page « méthode » (1 h 25, IF 0,70, FTP 210 W), paramètres par défaut et
     * plafond absolu ramené à 30 g/h : `SessionEngine` = calcul vélo direct, exactement.
     */
    @Test
    fun `the method page cycling example equals the direct cycling calculation, default and custom parameters`() {
        val defaults = EngineParameters.DEFAULT
        val custom = defaults.copy(cycling = defaults.cycling.copy(softCapGramsPerHour = 30.0))
        for (parameters in listOf(defaults, custom)) {
            val direct = (
                CyclingCarbCalculator(parameters.cycling, parameters.recovery)
                    .calculate(CyclingInput(85.0, 210.0, CyclingIntensity.ByIntensityFactor(0.70))) as
                    EngineResult.Success
                ).value
            val viaEngine = (
                SessionEngine(parameters).calculate(
                    SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(0.70, ftpWatts = 210.0), 85.0)
                ) as EngineResult.Success
                ).value
            assertEquals(direct.values, viaEngine.carbs.values)
        }
    }

    @Test
    fun `cycling with a perceived effort uses the perceived method`() {
        val rpe = success(SessionInput(Sport.CYCLING, SessionIntensity.Perceived.Rpe(6), 120.0))
        val expectedRpe = (
            perceived.calculate(PerceivedEffortInput(Sport.CYCLING, PerceivedIntensity.Rpe(6), 120.0)) as
                EngineResult.Success
            ).value
        assertEquals(expectedRpe.steps, rpe.carbs.steps)
        assertEquals(hydrationOf(HydrationInput(120.0, HydrationIntensity.Rpe(6))), rpe.hydration)

        val level = success(SessionInput(Sport.CYCLING, SessionIntensity.Perceived.Level(IntensityLevel.TEMPO), 120.0))
        val expectedLevel = (
            perceived.calculate(
                PerceivedEffortInput(Sport.CYCLING, PerceivedIntensity.Level(IntensityLevel.TEMPO), 120.0)
            ) as EngineResult.Success
            ).value
        assertEquals(expectedLevel.steps, level.carbs.steps)
        assertEquals(
            hydrationOf(HydrationInput(120.0, HydrationIntensity.Level(IntensityLevel.TEMPO))),
            level.hydration
        )
    }

    @Test
    fun `a missing level counts as easy`() {
        val result = success(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Level(null), 90.0))

        val easy = success(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Level(IntensityLevel.EASY), 90.0))
        assertEquals(easy, result)
    }

    @Test
    fun `trail without duration estimates it from the course`() {
        val result = success(
            SessionInput(Sport.TRAIL, SessionIntensity.Perceived.Rpe(5), course = SessionCourse(20.0, 1_000.0))
        )

        val expected = (
            perceived.calculate(
                PerceivedEffortInput(Sport.TRAIL, PerceivedIntensity.Rpe(5), null, TrailCourse(20.0, 1_000.0))
            ) as EngineResult.Success
            ).value
        assertEquals(expected.steps, result.carbs.steps)
        assertEquals(expected.step(StepId.ESTIMATED_DURATION)!! * 60.0, result.durationMinutes)
        assertEquals(
            hydrationOf(HydrationInput(result.durationMinutes, HydrationIntensity.Rpe(5))),
            result.hydration
        )
    }

    @Test
    fun `trail course without elevation counts zero metres and an entered duration takes precedence`() {
        val result = success(
            SessionInput(Sport.TRAIL, SessionIntensity.Perceived.Rpe(5), 150.0, SessionCourse(20.0))
        )

        val expected = (
            perceived.calculate(
                PerceivedEffortInput(Sport.TRAIL, PerceivedIntensity.Rpe(5), 150.0, TrailCourse(20.0, 0.0))
            ) as EngineResult.Success
            ).value
        assertEquals(expected.assumptions, result.carbs.assumptions)
        assertEquals(150.0, result.durationMinutes)
        assertEquals(
            listOf(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE, AssumptionCode.ENTERED_DURATION_TAKES_PRECEDENCE),
            result.carbs.assumptions
        )
    }

    @Test
    fun `a course is ignored outside the sports that estimate a duration from it`() {
        val withCourse = SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(5), 90.0, SessionCourse(-1.0))

        assertEquals(success(withCourse.copy(course = null)), success(withCourse))
    }

    @Test
    fun `running in a power mode goes to the perceived method with the declared RPE`() {
        // Comportement v7 : la course n'a pas de méthode puissance ; l'hydratation garde l'IF déclaré.
        val result = success(
            SessionInput(Sport.RUNNING, SessionIntensity.Power.ByIntensityFactor(0.8, ftpWatts = 210.0, rpe = 7), 90.0)
        )

        val expected = (
            perceived.calculate(PerceivedEffortInput(Sport.RUNNING, PerceivedIntensity.Rpe(7), 90.0)) as
                EngineResult.Success
            ).value
        assertEquals(expected.steps, result.carbs.steps)
        assertEquals(hydrationOf(HydrationInput(90.0, HydrationIntensity.IntensityFactor(0.8))), result.hydration)
        assertNull(result.carbs.step(StepId.INTENSITY_FACTOR))
    }

    @Test
    fun `running in a power mode without RPE is refused like an RPE of zero`() {
        assertEquals(
            listOf(InputError.RPE_OUT_OF_RANGE),
            errors(SessionInput(Sport.RUNNING, SessionIntensity.Power.ByIntensityFactor(0.8, ftpWatts = 210.0), 90.0))
        )
    }

    @Test
    fun `running in average power mode gives hydration the declared intensity factor, or zero`() {
        val declared = success(
            SessionInput(
                Sport.RUNNING,
                SessionIntensity.Power.ByAveragePower(200.0, ftpWatts = 250.0, rpe = 6, intensityFactor = 0.75),
                120.0
            )
        )
        assertEquals(hydrationOf(HydrationInput(120.0, HydrationIntensity.IntensityFactor(0.75))), declared.hydration)

        val none = SessionInput(
            Sport.RUNNING,
            SessionIntensity.Power.ByAveragePower(200.0, ftpWatts = 250.0, rpe = 6),
            120.0
        )
        assertEquals(listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE), errors(none))
    }

    @Test
    fun `carb errors come first, then hydration errors, without duplicates`() {
        // BUG-013 : IF hors plage (glucides) + température hors plage (eau/sodium), dans cet ordre.
        val cumulated = SessionInput(
            Sport.CYCLING,
            SessionIntensity.Power.ByIntensityFactor(0.0, ftpWatts = 210.0),
            90.0,
            air = AirConditions(temperatureCelsius = 80.0, relativeHumidityPercent = 150.0)
        )
        assertEquals(
            listOf(
                InputError.INTENSITY_FACTOR_OUT_OF_RANGE,
                InputError.TEMPERATURE_OUT_OF_RANGE,
                InputError.HUMIDITY_OUT_OF_RANGE
            ),
            errors(cumulated)
        )

        // Durée nulle refusée par les deux calculs : une seule fois.
        val duplicated = SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(5), 0.0)
        assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errors(duplicated))
    }

    @Test
    fun `without an entered duration a carb failure adds no hydration error`() {
        val input = SessionInput(
            Sport.RUNNING,
            SessionIntensity.Perceived.Rpe(5),
            air = AirConditions(temperatureCelsius = 80.0)
        )

        assertEquals(listOf(InputError.DURATION_MISSING), errors(input))
    }

    @Test
    fun `hydration is checked with a usable entered intensity or a neutral one after a carb failure`() {
        val badDuration = -5.0
        // IF utilisable : gardé ; IF au-delà du maximum de l'hydratation : neutre (pas d'erreur d'intensité inventée).
        assertEquals(
            listOf(InputError.DURATION_NOT_POSITIVE),
            errors(
                SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(0.9, 210.0), badDuration)
            )
        )
        assertEquals(
            listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE),
            errors(SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(1.6, 210.0), 90.0))
        )
        assertEquals(
            listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE),
            errors(SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(null, 210.0), 90.0))
        )
        assertEquals(
            listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE),
            errors(SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(-0.5, 210.0), 90.0))
        )
        // Pmoy + VI : toujours neutre.
        assertEquals(
            listOf(InputError.FTP_OUT_OF_RANGE, InputError.AVERAGE_POWER_NOT_POSITIVE),
            errors(SessionInput(Sport.CYCLING, SessionIntensity.Power.ByAveragePower(null), 90.0))
        )
        // RPE hors plage, absent ou valide ; niveau absent ou donné.
        assertEquals(
            listOf(InputError.RPE_OUT_OF_RANGE),
            errors(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(11), 90.0))
        )
        assertEquals(
            listOf(InputError.RPE_OUT_OF_RANGE),
            errors(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(null), 90.0))
        )
        assertEquals(
            listOf(InputError.DURATION_NOT_POSITIVE),
            errors(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(5), badDuration))
        )
        assertEquals(
            listOf(InputError.DURATION_NOT_POSITIVE),
            errors(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Level(null), badDuration))
        )
        assertEquals(
            listOf(InputError.DURATION_NOT_POSITIVE),
            errors(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Level(IntensityLevel.RACE), badDuration))
        )
    }

    @Test
    fun `the neutral intensity never invents an RPE error`() {
        // Pmoy refusée + humidité hors plage : l'hydratation, validée en RPE neutre, n'ajoute que l'humidité.
        val input = SessionInput(
            Sport.CYCLING,
            SessionIntensity.Power.ByAveragePower(0.0, ftpWatts = 210.0),
            90.0,
            air = AirConditions(relativeHumidityPercent = 101.0)
        )

        assertEquals(listOf(InputError.AVERAGE_POWER_NOT_POSITIVE, InputError.HUMIDITY_OUT_OF_RANGE), errors(input))
    }

    @Test
    fun `hydration errors alone are reported once carbs are accepted`() {
        val input = SessionInput(
            Sport.RUNNING,
            SessionIntensity.Perceived.Rpe(5),
            90.0,
            athlete = Athlete(bodyMassKg = 0.0)
        )

        assertEquals(listOf(InputError.BODY_MASS_OUT_OF_RANGE), errors(input))
    }

    @Test
    fun `no known duration after accepted carbs is refused as missing`() {
        // Défensif : les calculateurs de glucides refusent déjà ce cas ; la porte d'entrée ne doit pas planter.
        val carbs = SessionCarbs(
            CarbValues(30.0, 0.0, 30.0, false),
            emptyList(),
            emptyList(),
            emptyList(),
            RecoveryAdvice(24.0, 30.0, 15.0)
        )

        assertEquals(
            EngineResult.Invalid(listOf(InputError.DURATION_MISSING)),
            engine.withCarbs(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(5)), carbs)
        )
    }

    @Test
    fun `cycling with power and no duration is refused by the cycling method alone`() {
        val input = SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(0.7, 210.0))

        assertEquals(listOf(InputError.DURATION_NOT_POSITIVE), errors(input))
    }

    @Test
    fun `an RPE below the scale gets the neutral intensity after a carb failure`() {
        assertEquals(
            listOf(InputError.RPE_OUT_OF_RANGE),
            errors(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(0), 90.0))
        )
    }

    @Test
    fun `a missing RPE after accepted carbs is checked by hydration as zero`() {
        // Défensif (la méthode sans capteur refuse déjà un RPE absent) : même règle « absent ⇒ 0 » que la v7.
        val carbs = (
            engine.calculate(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(5), 90.0)) as
                EngineResult.Success
            ).value.carbs

        assertEquals(
            EngineResult.Invalid(listOf(InputError.RPE_OUT_OF_RANGE)),
            engine.withCarbs(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(null), 90.0), carbs)
        )
    }

    @Test
    fun `the engine uses the parameters it was built with`() {
        val parameters = EngineParameters.DEFAULT.copy(
            perceivedEffort = EngineParameters.DEFAULT.perceivedEffort.copy(softCapGramsPerHour = 40.0)
        )

        val custom = SessionEngine(parameters)
        val result = custom.calculate(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(9), 240.0))

        assertSame(parameters, custom.parameters)
        assertSame(EngineParameters.DEFAULT, engine.parameters)
        result as EngineResult.Success
        assertEquals(40.0, result.value.carbs.values.targetGramsPerHour)
        assertSame(parameters, result.value.parameters)
    }

    @Test
    fun `composition targets carry duration, carbs, hydration and the session soft cap`() {
        val result = success(
            SessionInput(Sport.CYCLING, SessionIntensity.Power.ByIntensityFactor(0.75, 230.0), 105.0)
        )

        val targets = result.compositionTargets()

        assertEquals(105.0 / 60.0, targets.durationHours)
        assertEquals(result.carbs.values.targetGramsPerHour, targets.carbsGramsPerHour)
        assertSame(result.hydration, targets.hydration)
        assertEquals(result.carbs.step(StepId.SOFT_CAP), targets.sessionCarbsSoftCapGramsPerHour)
    }

    @Test
    fun `a result defaults to the current engine version and parameters`() {
        val result = success(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(5), 90.0))

        // Ticket 111 : méthode, règles et décision sans valeur par défaut (un oubli doit casser la compilation).
        assertEquals(
            result,
            SessionResult(
                result.durationMinutes,
                result.carbs,
                result.hydration,
                CarbMethod.PERCEIVED,
                SportRules.COMMON,
                IntakesDuringEffort.Allowed,
                SessionAdvice.NONE
            )
        )
    }

    /** Ticket 111 (CA14) : seule source de la règle « méthode puissance ». Chaque sport × 4 formes d'intensité. */
    @Test
    fun `the carb method is power only for a sport with power and a power intensity`() {
        val intensities = listOf(
            SessionIntensity.Power.ByIntensityFactor(0.7, ftpWatts = 210.0, rpe = 5),
            SessionIntensity.Power.ByAveragePower(150.0, ftpWatts = 210.0, rpe = 5, intensityFactor = 0.7),
            SessionIntensity.Perceived.Rpe(5),
            SessionIntensity.Perceived.Level(IntensityLevel.TEMPO)
        )
        val expected = mapOf(
            Sport.CYCLING to listOf(CarbMethod.POWER, CarbMethod.POWER, CarbMethod.PERCEIVED, CarbMethod.PERCEIVED),
            Sport.RUNNING to List(4) { CarbMethod.PERCEIVED },
            Sport.TRAIL to List(4) { CarbMethod.PERCEIVED },
            Sport.SWIMMING to List(4) { CarbMethod.PERCEIVED }
        )
        for (sport in Sport.entries) {
            val methods = intensities.map { engine.carbMethod(SessionInput(sport, it, 90.0)) }
            assertEquals(expected.getValue(sport), methods, "$sport")
            for (intensity in intensities) {
                // Natation (084-c) : une variante d'eau est exigée.
                val water = sport.waterVenues.firstOrNull()?.let { WaterConditions(it) }
                val input = SessionInput(sport, intensity, 90.0, water = water)
                assertEquals(engine.carbMethod(input), success(input).carbMethod, "$sport $intensity")
            }
        }
    }

    @Test
    fun `composition targets have no session soft cap without the cap step`() {
        val result = success(SessionInput(Sport.RUNNING, SessionIntensity.Perceived.Rpe(5), 90.0))
        val withoutCap = result.copy(carbs = result.carbs.copy(steps = emptyList()))

        assertNull(withoutCap.compositionTargets().sessionCarbsSoftCapGramsPerHour)
    }
}

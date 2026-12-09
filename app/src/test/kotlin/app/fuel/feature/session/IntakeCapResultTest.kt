package app.fuel.feature.session

import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.golden.GoldenParameters
import app.fuel.domain.storedParameters
import app.fuel.domain.storedRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.feature.fueling.SessionTargets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 119 (CA9, CA11) : textes du plafond par prise sur le résultat et le détail du calcul (T1, T2, T3, T4), valeurs
 * lues dans le résultat et les paramètres de la séance ; séance enregistrée en v8 relue sans plafond.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IntakeCapResultTest {
    private val resources = RuntimeEnvironment.getApplication().resources
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private fun swim(minutes: Double, level: IntensityLevel, waterCelsius: Double) = SessionRequest(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = minutes,
        level = level,
        bodyMassKg = 70.0,
        waterVenue = WaterVenue.OPEN_WATER,
        waterTemperatureCelsius = waterCelsius,
        feedSupport = true
    )

    private fun calculate(request: SessionRequest, parameters: EngineParameters = EngineParameters.DEFAULT) =
        (SessionCalculator(parameters).calculate(request) as SessionOutcome.Success).calculation

    private fun SessionCalculation.warningTexts() = warnings.map { it.text(resources, this).replace(NBSP, ' ') }

    @Test
    fun `1 h 35 race - carbs and water limited, one stop, singular texts with the session values`() {
        val calculation = calculate(swim(95.0, IntensityLevel.RACE, 22.0))
        val texts = calculation.warningTexts()
        assertTrue(
            texts.toString(),
            "Glucides limités à 60 g par arrêt (1 arrêt possible) : la cible de la séance est ramenée à 60 g." in texts
        )
        assertTrue(
            texts.toString(),
            "Eau limitée à 300 mL par arrêt (1 arrêt possible) : l'eau de la séance est ramenée à 300 mL." in texts
        )
    }

    @Test
    fun `2 h 10 race at 30 degrees - two stops, plural texts`() {
        val calculation = calculate(swim(130.0, IntensityLevel.RACE, 30.0))
        val texts = calculation.warningTexts()
        assertTrue(
            texts.toString(),
            "Glucides limités à 60 g par arrêt (2 arrêts possibles) : la cible de la séance est ramenée à 120 g." in
                texts
        )
        assertTrue(
            texts.toString(),
            "Eau limitée à 300 mL par arrêt (2 arrêts possibles) : l'eau de la séance est ramenée à 600 mL." in texts
        )
    }

    @Test
    fun `without a session, the plural texts use the swimming caps and one stop`() {
        val p = EngineParameters.DEFAULT
        assertEquals(
            "Glucides limités à 60 g par arrêt (1 arrêt possible) : la cible de la séance est ramenée à 60 g.",
            WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE.text(resources, p).replace(NBSP, ' ')
        )
        assertEquals(
            "Eau limitée à 300 mL par arrêt (1 arrêt possible) : l'eau de la séance est ramenée à 300 mL.",
            WarningCode.WATER_LIMITED_BY_INTAKE_SIZE.text(resources, p).replace(NBSP, ' ')
        )
        assertEquals(
            "Grosse prise d'un coup (66 g de glucides) : raccourcis l'intervalle pour la répartir sur plus d'arrêts.",
            WarningCode.LARGE_INTAKE.text(resources, p).replace(NBSP, ' ')
        )
    }

    @Test
    fun `detail labels of the new steps, in the engine order`() {
        val calculation = calculate(swim(95.0, IntensityLevel.RACE, 22.0))
        val p = calculation.parameters
        val label = { id: StepId -> id.label(resources, p, waterSport).replace(NBSP, ' ') }
        assertEquals(
            "Arrêts possibles (toutes les 30 min, à partir de 45 min et jusqu'à 15 min avant la fin)",
            label(StepId.INTAKE_STOPS)
        )
        assertEquals("Glucides au plus par arrêt", label(StepId.MAX_CARBS_PER_INTAKE))
        assertEquals("Plafond dû aux arrêts (par arrêt × arrêts ÷ durée)", label(StepId.CARBS_INTAKE_CAP_PER_HOUR))
        assertEquals("Eau au plus par arrêt", label(StepId.MAX_WATER_PER_INTAKE))
        assertEquals(
            "Plafond d'eau dû aux arrêts (par arrêt × arrêts ÷ durée)",
            label(StepId.WATER_INTAKE_CAP_PER_HOUR)
        )
        val carbs = calculation.carbs.steps.map { it.id }
        assertEquals(
            listOf(StepId.INTAKE_STOPS, StepId.MAX_CARBS_PER_INTAKE, StepId.CARBS_INTAKE_CAP_PER_HOUR),
            carbs.filter { it in INTAKE_CAP_CARBS_STEPS }
        )
        // Le nombre d'arrêts s'affiche sans unité.
        val stops = calculation.carbs.steps.first { it.id == StepId.INTAKE_STOPS }
        assertEquals("1", SessionFormat.step(resources, stops))
    }

    @Test
    fun `stops block - per-stop cap sentence after the stops`() {
        val stops = ResultScreenModel.waterStops(calculate(swim(95.0, IntensityLevel.RACE, 22.0)))!!
        assertEquals(60.0, stops.maxCarbsPerIntakeGrams!!, 0.0)
        assertEquals(300.0, stops.maxWaterPerIntakeMl!!, 0.0)
        assertEquals(
            "Au plus 60 g de glucides et 300 mL à boire par arrêt.",
            resources.getString(R.string.result_stops_cap, "60", "300").replace(NBSP, ' ')
        )
    }

    /** CA9 : séance de natation enregistrée avec `parameters-v8.json`, relue et recalculée sans plafond par prise. */
    @Test
    fun `a swim saved with the v8 parameters is read back without the per-intake cap`() {
        val v8 = GoldenParameters.of(GoldenParameters.V8)
        val saved = calculate(swim(95.0, IntensityLevel.RACE, 22.0), v8)
            .toSessionEntity(0L, WeatherSource.NONE)
            .copy(paramsJson = GoldenParameters.rawJson(GoldenParameters.V8)!!, engineVersion = 8)
        val parameters = saved.storedParameters()
        assertNull(parameters.rulesFor(waterSport).maxCarbsPerIntakeGrams)
        assertNull(parameters.rulesFor(waterSport).maxWaterPerIntakeMl)
        val schedule = parameters.scheduleFor(waterSport)
        assertNull(schedule.largeIntakeCarbsGrams)
        assertNull(schedule.largeIntakeWaterMl)

        val again = calculate(saved.storedRequest(), parameters)
        assertEquals(75.2, again.carbs.values.totalGrams, 0.05)
        assertEquals(380.0, again.hydration.values.waterTotalMl, 0.5)
        val steps = (again.carbs.steps + again.hydration.steps).map { it.id }
        assertTrue(steps.none { it in INTAKE_CAP_CARBS_STEPS || it in INTAKE_CAP_WATER_STEPS })
        assertFalse(WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE in again.warnings)
        assertFalse(WarningCode.WATER_LIMITED_BY_INTAKE_SIZE in again.warnings)
        // Cibles relues : celles du v8.
        assertEquals(again.carbs.values.targetGramsPerHour, SessionTargets.of(saved).targets.carbsGramsPerHour, 1e-9)
        // Bloc « À l'arrêt » sans phrase de plafond, et une prise de 80 g sans `LARGE_INTAKE`.
        val stops = ResultScreenModel.waterStops(again)!!
        assertNull(stops.maxCarbsPerIntakeGrams)
        val bar = FuelItem("bar", carbsGrams = 40.0)
        val result = IntakeScheduler(schedule).schedule(listOf(PlanLine(bar, 2.0)), 95.0, mapOf("bar" to "Barre"), 30.0)
        val one = (result as EngineResult.Success).value
        assertEquals(80.0, one.intakes.single().carbsGrams, 1e-9)
        assertFalse(WarningCode.LARGE_INTAKE in one.warnings)
    }

    private companion object {
        const val NBSP = ' '
        val INTAKE_CAP_CARBS_STEPS = setOf(
            StepId.INTAKE_STOPS,
            StepId.MAX_CARBS_PER_INTAKE,
            StepId.CARBS_INTAKE_CAP_PER_HOUR
        )
        val INTAKE_CAP_WATER_STEPS = setOf(StepId.MAX_WATER_PER_INTAKE, StepId.WATER_INTAKE_CAP_PER_HOUR)
    }
}

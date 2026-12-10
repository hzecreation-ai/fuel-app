package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.CalcDetailsSnapshot
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.AssumptionCode
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionCalculatorTest {
    private val calculator = SessionCalculator()

    private fun success(request: SessionRequest): SessionCalculation =
        (calculator.calculate(request) as SessionOutcome.Success).calculation

    private val reference = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 85.0,
        ftpWatts = 210.0,
        intensityFactor = 0.70
    )

    @Test
    fun `reference case CAL-1 CA2 - 85 min at IF 0,70 gives about 35 g per hour and 50 g`() {
        val result = success(reference)

        assertEquals(35.0, result.carbs.values.targetGramsPerHour, 2.0)
        assertEquals(50.0, result.carbs.values.totalGrams, 3.0)
        assertEquals(85.0, result.durationMinutes, 0.0)
        assertTrue(result.carbs.steps.any { it.id == StepId.NORMALIZED_POWER })
        assertTrue(AssumptionCode.DEFAULT_TEMPERATURE in result.assumptions)
        assertTrue(result.hydration.values.waterMlPerHour > 0)
    }

    @Test
    fun `average power mode feeds the computed IF to hydration`() {
        val result = success(
            reference.copy(
                intensityMode = IntensityMode.POWER_VI,
                intensityFactor = null,
                averagePowerWatts = 140.0,
                variabilityIndex = 1.05
            )
        )
        assertEquals(0.70, result.carbs.step(StepId.INTENSITY_FACTOR)!!, 0.001)
        assertTrue(result.hydration.steps.any { it.id == StepId.INTENSITY_SWEAT_FACTOR })
    }

    @Test
    fun `cycling with RPE or level uses the method without power sensor`() {
        val rpe = success(SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5))
        assertTrue(AssumptionCode.PERCEIVED_EFFORT_ESTIMATE in rpe.assumptions)
        val level =
            success(
                SessionRequest(Sport.RUNNING, IntensityMode.LEVEL, durationMinutes = 90.0, level = IntensityLevel.TEMPO)
            )
        assertTrue(level.carbs.values.targetGramsPerHour > 0)
    }

    @Test
    fun `trail without duration estimates it from the course`() {
        val result = success(
            SessionRequest(
                Sport.TRAIL,
                IntensityMode.LEVEL,
                level = IntensityLevel.EASY,
                distanceKm = 20.0,
                elevationGainM = 1000.0
            )
        )
        // 20 km + 1 000 m / 100 = 30 km-effort, à 8 km-effort/h par défaut : 3 h 45.
        assertEquals(225.0, result.durationMinutes, 0.5)
        assertTrue(AssumptionCode.DURATION_ESTIMATED_FROM_COURSE in result.assumptions)
    }

    @Test
    fun `heat raises a heat stress warning`() {
        val result = success(reference.copy(temperatureCelsius = 32.0, relativeHumidityPercent = 40.0))
        assertTrue(WarningCode.HEAT_STRESS in result.warnings)
    }

    @Test
    fun `engine errors are returned without duplicates`() {
        val outcome = calculator.calculate(reference.copy(intensityFactor = 2.0)) as SessionOutcome.Invalid
        assertEquals(listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE), outcome.errors)

        val missing = calculator.calculate(
            SessionRequest(Sport.TRAIL, IntensityMode.RPE, rpe = 5)
        ) as SessionOutcome.Invalid
        assertTrue(InputError.DURATION_MISSING in missing.errors)

        val hot = calculator.calculate(reference.copy(temperatureCelsius = 60.0)) as SessionOutcome.Invalid
        assertEquals(listOf(InputError.TEMPERATURE_OUT_OF_RANGE), hot.errors)
    }

    @Test
    fun `session entity carries the complete versioned snapshot`() {
        val result = success(reference.copy(temperatureCelsius = 25.0))
        val entity = result.toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.MANUAL)

        assertEquals(SessionStatus.PLANNED, entity.status)
        assertEquals(ENGINE_VERSION, entity.engineVersion)
        assertEquals(85, entity.durationMin)
        assertEquals(0.70, entity.intensityValue1!!, 0.0)
        assertNull(entity.intensityLevel)
        assertEquals(25.0, entity.tempC!!, 0.0)
        assertNull(entity.humidityPct)
        assertEquals(result.carbs.values.targetGramsPerHour, entity.targetCarbsGph, 0.0)
        assertTrue(entity.inputsJson, entity.inputsJson.contains("\"formatVersion\":1"))
        assertTrue(entity.calcDetailsJson.contains("\"formatVersion\":1"))
        // Recalculable à l'identique : entrée et paramètres relus donnent le même résultat.
        val request = PersistenceJson.decodeFromString(SessionRequest.serializer(), entity.inputsJson)
        val parameters = PersistenceJson.decodeFromString(EngineParameters.serializer(), entity.paramsJson)
        val again = (SessionCalculator(parameters).calculate(request) as SessionOutcome.Success).calculation
        assertEquals(entity.targetCarbsGph, again.carbs.values.targetGramsPerHour, 0.0)
        assertEquals(entity.targetWaterMlph, again.hydration.values.waterMlPerHour, 0.0)
        val details = PersistenceJson.decodeFromString(CalcDetailsSnapshot.serializer(), entity.calcDetailsJson)
        assertEquals(result.carbs.steps.size, details.carbSteps.size)
    }

    @Test
    fun `level session stores the level by name and no numeric intensity`() {
        val result =
            success(
                SessionRequest(Sport.RUNNING, IntensityMode.LEVEL, durationMinutes = 60.0, level = IntensityLevel.RACE)
            )
        val entity = result.toSessionEntity(0L, WeatherSource.NONE)
        assertEquals(IntensityLevel.RACE, entity.intensityLevel)
        assertNull(entity.intensityValue1)
    }
}

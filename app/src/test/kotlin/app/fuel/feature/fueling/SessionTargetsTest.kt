package app.fuel.feature.fueling

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.feature.session.SessionCalculation
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Ticket 087 : cibles d'une séance enregistrée, service pur (revue 013 M1, ENF-13). */
class SessionTargetsTest {
    private val ride = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 150.0,
        ftpWatts = 210.0,
        intensityFactor = 0.72,
        temperatureCelsius = 24.5,
        relativeHumidityPercent = 60.0,
        bodyMassKg = 70.0
    )
    private val calculation: SessionCalculation =
        (SessionCalculator().calculate(ride) as SessionOutcome.Success).calculation
    private val session = calculation.toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.MANUAL)

    @Test
    fun `same calculation gives the recalculated targets with their hydration estimate`() {
        val result = SessionTargets.of(session)

        assertEquals(TargetsSource.RECALCULATED, result.source)
        assertEquals(2.5, result.targets.durationHours, 1e-9)
        assertEquals(calculation.carbs.values.targetGramsPerHour, result.targets.carbsGramsPerHour, 0.0)
        assertEquals(calculation.hydration, result.targets.hydration)
    }

    @Test
    fun `differences within the display tolerance still count as the same calculation`() {
        val close = session.copy(
            targetCarbsGph = session.targetCarbsGph + 0.5,
            targetWaterMlph = session.targetWaterMlph - 1.0,
            targetSodiumMgph = session.targetSodiumMgph + 1.0
        )

        assertEquals(TargetsSource.RECALCULATED, SessionTargets.of(close).source)
    }

    @Test
    fun `stored targets win when the recalculation differs`() {
        val changed = session.copy(targetCarbsGph = 70.0, targetWaterMlph = 400.0, targetSodiumMgph = 300.0)

        val result = SessionTargets.of(changed)

        assertEquals(TargetsSource.SAVED, result.source)
        assertEquals(70.0, result.targets.carbsGramsPerHour, 0.0)
        val values = result.targets.hydration!!.values
        assertEquals(400.0, values.waterMlPerHour, 0.0)
        assertEquals(1_000.0, values.waterTotalMl, 1e-9)
        assertEquals(300.0, values.sodiumMgPerHour, 0.0)
        assertEquals(750.0, values.sodiumTotalMg, 1e-9)
    }

    @Test
    fun `stored targets win when the parameters are missing or unreadable`() {
        listOf("", "{not json").forEach { json ->
            val result = SessionTargets.of(session.copy(paramsJson = json))

            assertEquals(json, TargetsSource.SAVED, result.source)
            assertEquals(session.targetCarbsGph, result.targets.carbsGramsPerHour, 0.0)
            assertNotNull(result.targets.hydration)
        }
    }

    @Test
    fun `unreadable request keeps the stored carbs target only`() {
        listOf("", "{not json").forEach { json ->
            val result = SessionTargets.of(session.copy(inputsJson = json))

            assertSame(TargetsSource.SAVED_CARBS_ONLY, result.source)
            assertEquals(session.durationMin / 60.0, result.targets.durationHours, 1e-9)
            assertEquals(session.targetCarbsGph, result.targets.carbsGramsPerHour, 0.0)
            assertNull(result.targets.hydration)
        }
    }

    @Test
    fun `a request the engine refuses keeps the stored carbs target only`() {
        val refused = session.copy(
            inputsJson = PersistenceJson.encodeToString(
                SessionRequest.serializer(),
                ride.copy(durationMinutes = -10.0)
            )
        )

        assertEquals(TargetsSource.SAVED_CARBS_ONLY, SessionTargets.of(refused).source)
    }
}

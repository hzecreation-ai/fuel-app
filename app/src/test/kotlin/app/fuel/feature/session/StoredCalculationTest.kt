package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.storedParameters
import app.fuel.domain.storedParametersOrNull
import app.fuel.domain.storedRequest
import app.fuel.domain.storedRequestOrNull
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ticket 087 : lecture unique et tolérante des calculs enregistrés avec une séance (ENF-13). */
class StoredCalculationTest {
    private val ride = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        durationMinutes = 150.0,
        ftpWatts = 210.0,
        intensityFactor = 0.72,
        variabilityIndex = 1.05,
        temperatureCelsius = 24.5,
        relativeHumidityPercent = 60.0,
        bodyMassKg = 70.0
    )

    /** Paramètres différents des défauts, pour distinguer une lecture réussie d'un repli. */
    private val custom = EngineParameters(schedule = ScheduleParameters(defaultIntervalMinutes = 25.0))

    private val session = (SessionCalculator(custom).calculate(ride) as SessionOutcome.Success).calculation
        .toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.MANUAL)

    @Test
    fun `stored parameters and request are read back`() {
        assertEquals(custom, session.storedParametersOrNull())
        assertEquals(custom, session.storedParameters())
        assertEquals(ride, session.storedRequestOrNull())
        assertEquals(ride, session.storedRequest())
    }

    @Test
    fun `missing parameters fall back to the defaults`() {
        val missing = session.copy(paramsJson = "")

        assertNull(missing.storedParametersOrNull())
        assertEquals(EngineParameters.DEFAULT, missing.storedParameters())
    }

    @Test
    fun `unreadable parameters fall back to the defaults`() {
        val unreadable = session.copy(paramsJson = "{not json")

        assertNull(unreadable.storedParametersOrNull())
        assertEquals(EngineParameters.DEFAULT, unreadable.storedParameters())
    }

    @Test
    fun `parameters and request written by a newer version stay readable`() {
        // Une version plus récente ajoute des champs : ils sont ignorés, les valeurs connues sont gardées.
        val newer = session.copy(
            paramsJson = session.paramsJson.replaceFirst("{", "{\"futureBlock\":{\"x\":1},"),
            inputsJson = session.inputsJson.replaceFirst("{", "{\"futureField\":42,")
        )

        assertEquals(custom, newer.storedParameters())
        assertEquals(ride, newer.storedRequest())
    }

    @Test
    fun `missing or unreadable request is rebuilt from the columns`() {
        listOf("", "{not json", PersistenceJson.encodeToString(EngineParameters.serializer(), custom)).forEach { json ->
            val broken = session.copy(inputsJson = json)

            assertNull(json, broken.storedRequestOrNull())
            val rebuilt = broken.storedRequest()
            assertEquals(Sport.CYCLING, rebuilt.sport)
            assertEquals(IntensityMode.IF, rebuilt.intensityMode)
            assertEquals(150.0, rebuilt.durationMinutes!!, 0.0)
            assertEquals(0.72, rebuilt.intensityFactor!!, 0.0)
            assertEquals(1.05, rebuilt.variabilityIndex!!, 0.0)
            assertNull(rebuilt.averagePowerWatts)
            assertNull(rebuilt.rpe)
            assertEquals(24.5, rebuilt.temperatureCelsius!!, 0.0)
            assertEquals(60.0, rebuilt.relativeHumidityPercent!!, 0.0)
        }
    }
}

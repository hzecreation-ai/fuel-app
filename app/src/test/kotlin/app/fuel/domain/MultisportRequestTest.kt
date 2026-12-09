package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.WeatherSource
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.engine.WaterVenue
import app.fuel.engine.multisport.MultisportEngine
import app.fuel.engine.session.AirConditions
import app.fuel.engine.session.Athlete
import app.fuel.engine.session.WaterConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `MultisportRequest` et son adaptateur sans règle (ticket 085-c, ADR 014 § 1 à 3) ; décodeur unique d'`inputsJson`
 * testé sur les deux formats.
 */
class MultisportRequestTest {
    private val conditions = MultisportConditions(
        temperatureCelsius = 28.0,
        relativeHumidityPercent = 60.0,
        peakTemperatureCelsius = 31.0,
        peakRelativeHumidityPercent = 55.0,
        sweatProfile = SweatProfile.HEAVY,
        bodyMassKg = 72.0,
        trainedGut = true
    )

    /** Segments saisis avec des conditions différentes : l'adaptateur doit les remplacer par les communes. */
    private val request = MultisportRequest(
        swim = SessionRequest(
            Sport.SWIMMING,
            IntensityMode.LEVEL,
            durationMinutes = 40.0,
            level = IntensityLevel.RACE,
            distanceKm = 1.9,
            temperatureCelsius = 5.0,
            waterVenue = WaterVenue.POOL,
            waterTemperatureCelsius = 16.0,
            wetsuit = true,
            feedSupport = true
        ),
        t1Minutes = 5.0,
        bike = SessionRequest(
            Sport.CYCLING,
            IntensityMode.IF,
            durationMinutes = 175.0,
            ftpWatts = 230.0,
            intensityFactor = 0.78,
            distanceKm = 90.0,
            bodyMassKg = 50.0
        ),
        t2Minutes = 3.0,
        run = SessionRequest(
            Sport.RUNNING,
            IntensityMode.RPE,
            durationMinutes = 125.0,
            rpe = 8,
            distanceKm = 21.1,
            trainedGut = false
        ),
        preset = TriathlonPreset.HALF,
        conditions = conditions
    )

    @Test
    fun `the adapter imposes an open water swim without feed support and the common conditions`() {
        val input = request.toInput()
        assertEquals(WaterConditions(WaterVenue.OPEN_WATER, null, false), input.swim.water)
        assertEquals(false, input.swim.feedSupport)
        val air = AirConditions(28.0, 60.0, 31.0, 55.0)
        val athlete = Athlete(sweatProfile = SweatProfile.HEAVY, bodyMassKg = 72.0, trainedGut = true)
        for (segment in listOf(input.swim, input.bike, input.run)) {
            assertEquals(air, segment.air)
            assertEquals(athlete, segment.athlete)
        }
        assertEquals(5.0, input.t1Minutes, 0.0)
        assertEquals(3.0, input.t2Minutes, 0.0)
        // Segments : durée et intensité de chacun, par l'adaptateur des séances simples.
        assertEquals(
            request.bike.copy(
                bodyMassKg = 72.0,
                trainedGut = true,
                temperatureCelsius = 28.0,
                relativeHumidityPercent = 60.0,
                peakTemperatureCelsius = 31.0,
                peakRelativeHumidityPercent = 55.0,
                sweatProfile = SweatProfile.HEAVY
            ).toInput(),
            input.bike
        )
        assertEquals(175.0, input.bike.durationMinutes!!, 0.0)
        assertEquals(125.0, input.run.durationMinutes!!, 0.0)
        assertTrue(MultisportEngine().calculate(input) is EngineResult.Success)
    }

    @Test
    fun `the request survives a persistence round trip with its own format version`() {
        val text = PersistenceJson.encodeToString(MultisportRequest.serializer(), request)
        assertTrue("\"formatVersion\":1" in text)
        assertTrue("\"preset\":\"HALF\"" in text)
        assertEquals(request, PersistenceJson.decodeFromString(MultisportRequest.serializer(), text))
        val free = request.copy(preset = null)
        assertEquals(
            free,
            PersistenceJson.decodeFromString(
                MultisportRequest.serializer(),
                PersistenceJson.encodeToString(MultisportRequest.serializer(), free)
            )
        )
    }

    @Test
    fun `the single decoder reads each format and refuses the other`() {
        val multisportJson = PersistenceJson.encodeToString(MultisportRequest.serializer(), request)
        val singleJson = PersistenceJson.encodeToString(SessionRequest.serializer(), request.bike)

        assertEquals(StoredInputs.Multisport(request), decodeStoredInputs(multisportJson, SessionFormat.MULTISPORT))
        assertEquals(StoredInputs.Single(request.bike), decodeStoredInputs(singleJson, SessionFormat.SINGLE))
        assertNull(decodeStoredInputs(multisportJson, SessionFormat.SINGLE))
        assertNull(decodeStoredInputs(singleJson, SessionFormat.MULTISPORT))
        assertNull(decodeStoredInputs("{not json", SessionFormat.MULTISPORT))
        assertNull(decodeStoredInputs("", SessionFormat.SINGLE))
    }

    /** Lecture depuis la séance : le format vient de `session.format` (base 10, ticket 085-b). */
    @Test
    fun `a stored session is decoded according to its format`() {
        val single = (SessionCalculator().calculate(request.bike) as SessionOutcome.Success).calculation
            .toSessionEntity(plannedStartAt = 1_000L, weatherSource = WeatherSource.MANUAL)
        assertEquals(SessionFormat.SINGLE, single.format)
        assertEquals(StoredInputs.Single(request.bike), single.storedInputsOrNull())
        assertEquals(request.bike, single.storedRequestOrNull())

        val multisportJson = PersistenceJson.encodeToString(MultisportRequest.serializer(), request)
        val triathlon = single.copy(format = SessionFormat.MULTISPORT, inputsJson = multisportJson)
        assertEquals(StoredInputs.Multisport(request), triathlon.storedInputsOrNull())
        assertNull("un triathlon n'est pas une séance simple", triathlon.storedRequestOrNull())

        assertNull("JSON simple, format triathlon", single.copy(format = SessionFormat.MULTISPORT).storedInputsOrNull())
        assertNull("JSON de triathlon, format simple", single.copy(inputsJson = multisportJson).storedInputsOrNull())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `segments must be swimming, cycling and running`() {
        request.copy(swim = request.run)
    }

    @Test
    fun `presets are the four PO formats`() {
        assertEquals(
            listOf("SPRINT", "STANDARD", "HALF", "FULL"),
            TriathlonPreset.entries.map { it.name }
        )
    }
}

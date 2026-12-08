package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.session.AdviceWarning
import app.fuel.engine.session.SessionAdvice
import app.fuel.engine.session.WaterConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Saisie enregistrée de la natation (ticket 084-c, CA7 bis, D7 partie appli) : quatre champs ajoutés à
 * [SessionRequest], absents d'une entrée enregistrée avant (= séance à terre) et jamais écrits à leur valeur par
 * défaut ; `toInput()` les recopie dans `SessionInput`, sans règle.
 */
class SessionRequestWaterTest {
    private fun decode(json: String) = PersistenceJson.decodeFromString(SessionRequest.serializer(), json)

    private fun encode(request: SessionRequest) = PersistenceJson.encodeToString(SessionRequest.serializer(), request)

    /** `inputsJson` d'une séance de vélo écrite par le 084-b (ligne `grid-cycling-power-0001` du corpus v7). */
    private val beforeTicket = """{"sport":"CYCLING","intensityMode":"IF","durationMinutes":60.0,"ftpWatts":150.0,""" +
        """"intensityFactor":0.4,"averagePowerWatts":null,"variabilityIndex":null,"rpe":null,"level":null,""" +
        """"distanceKm":null,"elevationGainM":null,"temperatureCelsius":null,"relativeHumidityPercent":null,""" +
        """"sweatProfile":null,"bodyMassKg":null,"plannedWorkJoules":null,"formatVersion":1,""" +
        """"peakTemperatureCelsius":null,"peakRelativeHumidityPercent":null,"blocksAveragePowerWatts":null,""" +
        """"trainedGut":false}"""

    @Test
    fun `an input saved before the ticket reads back, is rewritten byte for byte and recalculates identically`() {
        val request = decode(beforeTicket)
        assertNull(request.waterVenue)
        assertNull(request.waterTemperatureCelsius)
        assertFalse(request.wetsuit)
        assertFalse(request.feedSupport)
        assertEquals(1, request.formatVersion)
        assertEquals(beforeTicket, encode(request))

        val input = request.toInput()
        assertNull(input.water)
        assertFalse(input.feedSupport)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val again = (SessionCalculator().calculate(decode(encode(request))) as SessionOutcome.Success).calculation
        assertEquals(calculation, again)
        assertEquals(SessionAdvice.NONE, calculation.advice)
    }

    @Test
    fun `the water fields are copied into the engine input and survive a round trip`() {
        val request = SessionRequest(
            Sport.SWIMMING,
            IntensityMode.LEVEL,
            180.0,
            level = IntensityLevel.TEMPO,
            waterVenue = WaterVenue.OPEN_WATER,
            waterTemperatureCelsius = 21.5,
            wetsuit = true,
            feedSupport = false
        )
        val text = encode(request)
        assertTrue(text, "\"waterVenue\":\"OPEN_WATER\",\"waterTemperatureCelsius\":21.5,\"wetsuit\":true}" in text)
        assertFalse(text, "feedSupport" in text)
        assertEquals(request, decode(text))

        val input = request.toInput()
        assertEquals(WaterConditions(WaterVenue.OPEN_WATER, 21.5, wetsuit = true), input.water)
        assertFalse(input.feedSupport)
        assertTrue(request.copy(feedSupport = true).toInput().feedSupport)

        // Le résultat de l'appli recopie les conseils du moteur (ici : accompagnateur au-delà de 2 h).
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        assertEquals(listOf(AdviceWarning.ESCORT_WITHOUT_FEED_SUPPORT), calculation.advice.warnings)
        assertEquals(calculation.advice, calculation.toResult().advice)
    }

    @Test
    fun `without a venue, the water entry is not passed to the engine`() {
        val request = SessionRequest(
            Sport.SWIMMING,
            IntensityMode.RPE,
            60.0,
            rpe = 5,
            waterTemperatureCelsius = 20.0,
            wetsuit = true
        )
        assertNull(request.toInput().water)
    }
}

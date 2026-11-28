package app.fuel.engine

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Les paramètres sont stockés avec la séance (ADR 006, PRO-3 CA2) : l'aller-retour doit être exact. */
class EngineParametersSerializationTest {
    @Test
    fun `default parameters survive a JSON round trip`() {
        val json = Json.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val decoded = Json.decodeFromString(EngineParameters.serializer(), json)
        assertEquals(EngineParameters.DEFAULT, decoded)
    }

    @Test
    fun `explicit values survive a JSON round trip`() {
        val json = Json { encodeDefaults = true }
        val custom = EngineParameters(CyclingParameters(softCapGramsPerHour = 90.0, maxVariabilityIndex = 1.5))
        val text = json.encodeToString(EngineParameters.serializer(), custom)
        assertTrue("\"softCapGramsPerHour\":90.0" in text)
        assertEquals(custom, json.decodeFromString(EngineParameters.serializer(), text))
    }

    @Test
    fun `perceived effort and recovery blocks survive a JSON round trip`() {
        val json = Json { encodeDefaults = true }
        val custom = EngineParameters(
            perceivedEffort = PerceivedEffortParameters(
                rpeByLevel = PerceivedEffortParameters.DEFAULT_RPE_BY_LEVEL + (IntensityLevel.RACE to 9.0),
                defaultEffortSpeedKmPerHour = 7.0
            ),
            recovery = RecoveryParameters(minCarbGrams = 30.0, maxCarbGrams = 40.0)
        )
        val text = json.encodeToString(EngineParameters.serializer(), custom)
        assertTrue("\"carbsByDurationAndIntensity\"" in text)
        assertEquals(custom, json.decodeFromString(EngineParameters.serializer(), text))
    }

    /** Revue I2 : la persistance impose `encodeDefaults = true` ; tous les blocs doivent alors être écrits. */
    @Test
    fun `persistence JSON of default parameters contains every block`() {
        val text = Json {
            encodeDefaults = true
        }.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val keys = listOf(
            "\"carbsByDurationAndIntensity\"",
            "\"rpeByLevel\"",
            "\"recovery\"",
            "\"hydration\"",
            "\"baseSweatRateMlPerHourByProfile\"",
            "\"composition\"",
            "\"homemadeGel\"",
            "\"schedule\""
        )
        for (key in keys) {
            assertTrue(key in text, "missing $key")
        }
    }

    /** Revue 005 M8 : aller-retour d'un bloc `hydration` modifié, et validation au décodage. */
    @Test
    fun `modified hydration block survives a JSON round trip`() {
        val json = Json { encodeDefaults = true }
        val custom = EngineParameters(
            hydration = HydrationParameters(
                baseSweatRateMlPerHourByProfile = mapOf(
                    SweatProfile.LIGHT to 450.0,
                    SweatProfile.MEDIUM to 750.0,
                    SweatProfile.HEAVY to 1_300.0
                ),
                maxReplacementFractionOfSweat = 0.7,
                defaultTemperatureCelsius = 15.0,
                defaultSweatProfile = SweatProfile.HEAVY
            )
        )
        val text = json.encodeToString(EngineParameters.serializer(), custom)
        assertEquals(custom, json.decodeFromString(EngineParameters.serializer(), text))
    }

    @Test
    fun `decoding re-applies hydration validation`() {
        val invalid = """{"hydration":{"maxReplacementFractionOfSweat":1.1}}"""
        val failure = runCatching { Json.decodeFromString(EngineParameters.serializer(), invalid) }
        assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `JSON written before ticket 004 decodes with default new blocks`() {
        val decoded = Json.decodeFromString(EngineParameters.serializer(), """{"cycling":{}}""")
        assertEquals(EngineParameters.DEFAULT, decoded)
    }

    @Test
    fun `decoding re-applies perceived effort validation`() {
        val invalid = """{"perceivedEffort":{"softCapGramsPerHour":-1.0}}"""
        val failure = runCatching { Json.decodeFromString(EngineParameters.serializer(), invalid) }
        assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `decoding re-applies parameter validation`() {
        val invalid = """{"cycling":{"softCapGramsPerHour":0.0}}"""
        val failure = runCatching { Json.decodeFromString(EngineParameters.serializer(), invalid) }
        assertTrue(failure.exceptionOrNull() is IllegalArgumentException)
    }
}

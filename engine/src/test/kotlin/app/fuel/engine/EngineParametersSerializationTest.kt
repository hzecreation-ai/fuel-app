package app.fuel.engine

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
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

    /**
     * Ticket 097 : le bloc `cycling` écrit avant le ticket 004 n'a pas les tables de plafond selon la durée ; il se
     * relit avec son plafond fixe d'origine (tables `null`), les autres blocs avec leurs valeurs par défaut.
     */
    @Test
    fun `JSON written before ticket 004 decodes with default new blocks`() {
        val decoded = Json.decodeFromString(EngineParameters.serializer(), """{"cycling":{}}""")
        // Ticket 111 : sans bloc `sportRules`, il est vide (règles communes, voir `SportRulesTest`).
        assertEquals(EngineParameters.DEFAULT.copy(cycling = CyclingParameters(), sportRules = emptyMap()), decoded)
        assertNull(decoded.cycling.softCapByDurationHours)
    }

    @Test
    fun `JSON without a cycling block decodes with the default cycling parameters`() {
        // Ticket 111 : sans bloc `sportRules`, il est vide (règles communes, voir `SportRulesTest`).
        assertEquals(
            EngineParameters.DEFAULT.copy(sportRules = emptyMap()),
            Json.decodeFromString(EngineParameters.serializer(), "{}")
        )
    }

    /**
     * Ticket 097 (PRO-3 CA2) : un bloc `cycling` enregistré en version 6 (sans les tables de plafond) garde son
     * plafond fixe de 120 g/h, quelle que soit la durée ; les paramètres actuels portent les tables.
     */
    @Test
    fun `cycling block saved by engine version 6 keeps its fixed soft cap`() {
        val persistence = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
        val current = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        assertTrue("\"softCapByDurationHours\"" in current)
        assertTrue("\"trainedGutSoftCapByDurationHours\"" in current)
        assertEquals(EngineParameters.DEFAULT, persistence.decodeFromString(EngineParameters.serializer(), current))

        val version6 = persistence.encodeToString(
            EngineParameters.serializer(),
            EngineParameters.DEFAULT.copy(cycling = CyclingParameters())
        ).replace(",\"softCapByDurationHours\":null", "").replace(",\"trainedGutSoftCapByDurationHours\":null", "")
        assertFalse("softCapByDurationHours" in version6)
        val decoded = persistence.decodeFromString(EngineParameters.serializer(), version6).cycling
        assertEquals(120.0, decoded.softCapAt(1.0, trainedGut = false), 0.0)
        assertEquals(120.0, decoded.softCapAt(5.0, trainedGut = true), 0.0)
        assertEquals(90.0, EngineParameters.DEFAULT.cycling.softCapAt(5.0, trainedGut = false), 0.0)
    }

    /**
     * Ticket 029 : les paramètres enregistrés par la version 1 du moteur contiennent le bloc `homemadeGel` (gels
     * maison, retiré). Relus avec `ignoreUnknownKeys` (configuration de `PersistenceJson`), ils redonnent les mêmes
     * paramètres, et le bloc n'est plus écrit.
     */
    @Test
    fun `parameters saved by engine version 1 with the homemade gel block are still readable`() {
        val persistence = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }
        val current = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        assertFalse("homemadeGel" in current)
        val homemadeGel = """"homemadeGel":{"defaultFructoseRatio":0.8,"maxFructoseRatio":1.0,""" +
            """"maltodextrinCarbFraction":0.95,"fructoseCarbFraction":1.0,"waterMlPerGramCarb":0.6,""" +
            """"maxGelCount":100,"maxCarbsPerGelGrams":100.0,"maxSodiumPerGelMg":1000.0}"""
        val version1 = current.replace(""""schedule":""", """$homemadeGel,"schedule":""")
        assertTrue(homemadeGel in version1)
        assertEquals(EngineParameters.DEFAULT, persistence.decodeFromString(EngineParameters.serializer(), version1))
        val custom = version1.replace(""""inRangeTolerance":0.1""", """"inRangeTolerance":0.2""")
        val decoded = persistence.decodeFromString(EngineParameters.serializer(), custom)
        assertEquals(0.2, decoded.composition.inRangeTolerance)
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

    // --- Règles par sport (ticket 111) -------------------------------------------------------------------------

    private val persistence = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    /** CA9 : le bloc `sportRules` est écrit pour chaque sport, avec chaque champ, et relu à l'identique. */
    @Test
    fun `default parameters write the sport rules block and read it back`() {
        val text = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val common = """{"duringEffort":"ALWAYS","minDurationForIntakesMinutes":0.0,"carbSoftCapGramsPerHour":null,""" +
            """"trainedGutCarbSoftCapGramsPerHour":null,"intakeIntervalMinutes":null,"noCarbFirstMinutes":null,""" +
            """"noCarbLastMinutes":null,"continuousHydration":true,"sweatSource":"AIR","maxWaterMlPerHour":null}"""
        assertTrue(""""sportRules":{"CYCLING":$common,"RUNNING":$common,"TRAIL":$common}""" in text, text)
        assertEquals(EngineParameters.DEFAULT, persistence.decodeFromString(EngineParameters.serializer(), text))
    }

    /** CA6 : un bloc avec des règles non communes se relit à l'identique. */
    @Test
    fun `non common sport rules survive a JSON round trip`() {
        val custom = EngineParameters(
            sportRules = mapOf(
                Sport.RUNNING to SportRules(
                    duringEffort = DuringEffortPolicy.WITH_FEED_SUPPORT,
                    minDurationForIntakesMinutes = 90.0,
                    carbSoftCapGramsPerHour = 60.0,
                    trainedGutCarbSoftCapGramsPerHour = 90.0,
                    intakeIntervalMinutes = 30.0,
                    noCarbFirstMinutes = 45.0,
                    noCarbLastMinutes = 10.0,
                    continuousHydration = false,
                    maxWaterMlPerHour = 400.0
                ),
                Sport.TRAIL to SportRules(duringEffort = DuringEffortPolicy.NEVER)
            )
        )
        val text = persistence.encodeToString(EngineParameters.serializer(), custom)
        assertEquals(custom, persistence.decodeFromString(EngineParameters.serializer(), text))
    }

    /** Un champ inconnu dans une entrée `sportRules` (règle ajoutée par une version ultérieure) est ignoré. */
    @Test
    fun `an unknown field in a sport rules entry is ignored by the persistence configuration`() {
        val text = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val future = text.replace(""""RUNNING":{""", """"RUNNING":{"remindersDuringEffort":false,""")
        assertTrue("remindersDuringEffort" in future)
        assertEquals(EngineParameters.DEFAULT, persistence.decodeFromString(EngineParameters.serializer(), future))
    }

    /**
     * Limite constatée (ticket 111) : un sport **inconnu** comme clé du bloc (séance d'une version ultérieure, par
     * exemple `SWIMMING` du 084, relue par cette version) n'est pas ignoré par `ignoreUnknownKeys` : les paramètres
     * sont illisibles. `SessionTargets.of` retombe alors sur les cibles enregistrées (`SAVED`), sans plantage.
     */
    @Test
    fun `an unknown sport key in the sport rules block makes the parameters unreadable`() {
        val text = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val future = text.replace(""""sportRules":{""", """"sportRules":{"SWIMMING":{},""")
        val failure = runCatching { persistence.decodeFromString(EngineParameters.serializer(), future) }
        assertTrue(failure.exceptionOrNull() is kotlinx.serialization.SerializationException, "$failure")
    }

    @Test
    fun `decoding re-applies sport rules validation`() {
        val invalid = listOf(
            """{"sportRules":{"RUNNING":{"carbSoftCapGramsPerHour":-1.0}}}""",
            """{"sportRules":{"RUNNING":{"sweatSource":"WATER"}}}""",
            """{"sportRules":{"RUNNING":{"intakeIntervalMinutes":500.0}}}"""
        )
        invalid.forEach { json ->
            val failure = runCatching { Json.decodeFromString(EngineParameters.serializer(), json) }
            assertTrue(failure.exceptionOrNull() is IllegalArgumentException, json)
        }
    }
}

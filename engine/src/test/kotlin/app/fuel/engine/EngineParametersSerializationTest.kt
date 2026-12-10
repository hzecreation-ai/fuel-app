package app.fuel.engine

import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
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
            "\"schedule\"",
            "\"multisport\""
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
            """"noCarbLastMinutes":null,"continuousHydration":true,"sweatSource":"AIR","maxWaterMlPerHour":null,""" +
            """"trainedGutCarbSoftCapAfterMinutes":null,"minIntakeIntervalMinutes":null,""" +
            """"maxIntakeIntervalMinutes":null,""" +
            """"beforeMealAndWaterFromMinutes":null,"beforeCarbSnack":null,"afterThirstAndMealFromMinutes":null,""" +
            """"escortWithoutFeedSupportAfterMinutes":null}"""
        // Ticket 084-c : règles de la natation, enregistrées avec chaque séance (v8, plafond par prise en v9).
        val swimming = """{"duringEffort":"WITH_FEED_SUPPORT","minDurationForIntakesMinutes":90.0,""" +
            """"carbSoftCapGramsPerHour":60.0,"trainedGutCarbSoftCapGramsPerHour":90.0,""" +
            """"intakeIntervalMinutes":30.0,""" +
            """"noCarbFirstMinutes":45.0,"noCarbLastMinutes":null,"continuousHydration":false,""" +
            """"sweatSource":"WATER",""" +
            """"maxWaterMlPerHour":400.0,"trainedGutCarbSoftCapAfterMinutes":150.0,"minIntakeIntervalMinutes":20.0,""" +
            """"maxIntakeIntervalMinutes":45.0,"beforeMealAndWaterFromMinutes":0.0,""" +
            """"beforeCarbSnack":{"fromMinutes":75.0,""" +
            """"minCarbGrams":30.0,"maxCarbGrams":60.0,"withinMinutesBefore":60.0},""" +
            """"afterThirstAndMealFromMinutes":0.0,""" +
            """"escortWithoutFeedSupportAfterMinutes":120.0,""" +
            // Ticket 119 (moteur v9) : plafond par prise de la natation.
            """"maxCarbsPerIntakeGrams":60.0,"maxWaterPerIntakeMl":300.0}"""
        assertTrue(
            """"sportRules":{"CYCLING":$common,"RUNNING":$common,"TRAIL":$common,"SWIMMING":$swimming}""" in text,
            text
        )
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

    // --- Relecture tolérante du bloc `sportRules` (ticket 084-b, CA1) ; remplace le test de la limite du 111 -------

    /** Bloc `sportRules` sérialisé par le sérialiseur généré d'une `Map<Sport, SportRules>` (référence du 111). */
    private fun generatedSportRulesJson(rules: Map<Sport, SportRules>): String =
        persistence.encodeToString(GeneratedSportRules.serializer(), GeneratedSportRules(rules))
            .removePrefix("{").removeSuffix("}")

    /** CA1 : le JSON écrit est identique octet pour octet à celui du sérialiseur généré (ticket 111), ordre compris. */
    @Test
    fun `the sport rules block is written byte for byte like the generated map serializer`() {
        val nonCommon = linkedMapOf(
            Sport.TRAIL to SportRules(duringEffort = DuringEffortPolicy.NEVER, maxWaterMlPerHour = 400.0),
            Sport.CYCLING to SportRules(
                duringEffort = DuringEffortPolicy.WITH_FEED_SUPPORT,
                minDurationForIntakesMinutes = 90.0,
                sweatSource = SweatSource.WATER
            )
        )
        for (rules in listOf(EngineParameters.DEFAULT.sportRules, nonCommon, emptyMap())) {
            val parameters = EngineParameters.DEFAULT.copy(sportRules = rules)
            val text = persistence.encodeToString(EngineParameters.serializer(), parameters)
            val block = generatedSportRulesJson(rules)
            // Moteur v10 (ticket 085-c) : le bloc `multisport` suit le bloc `sportRules`.
            assertTrue(",$block,\"multisport\":{" in text, "$block\n$text")
            assertEquals(parameters, persistence.decodeFromString(EngineParameters.serializer(), text))
        }
        // Ordre du texte conservé à la lecture (TRAIL avant CYCLING).
        val text = persistence.encodeToString(
            EngineParameters.serializer(),
            EngineParameters.DEFAULT.copy(sportRules = nonCommon)
        )
        assertEquals(
            listOf(Sport.TRAIL, Sport.CYCLING),
            persistence.decodeFromString(EngineParameters.serializer(), text).sportRules.keys.toList()
        )
    }

    /**
     * CA1 : une **clé** qui n'est pas un sport connu (sport d'une version ultérieure, ici `SKIING` fictif, avec des
     * valeurs que cette version ne saurait pas lire) est ignorée, où qu'elle soit ; les autres entrées sont relues dans
     * l'ordre et le calcul est identique.
     */
    @Test
    fun `an unknown sport key is ignored on reading and the recalculation is identical`() {
        val text = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val skiing = """"SKIING":{"duringEffort":"FUTURE_POLICY","carbSoftCapGramsPerHour":-5.0,""" +
            """"nested":{"list":[1,{"a":null}],"text":"}"},"sweatSource":"SNOW"}"""
        val variants = listOf(
            text.replace(""""sportRules":{""", """"sportRules":{$skiing,"""),
            text.replace(""","RUNNING":{"duringEffort"""", """,$skiing,"RUNNING":{"duringEffort""""),
            text.replace(Regex("""}}$"""), """,$skiing}}""")
        )
        val input = SessionInput(
            Sport.CYCLING,
            SessionIntensity.Power.ByIntensityFactor(0.75, ftpWatts = 250.0),
            durationMinutes = 180.0
        )
        val expected = SessionEngine(EngineParameters.DEFAULT).calculate(input)
        for (future in variants) {
            assertTrue("SKIING" in future)
            val decoded = persistence.decodeFromString(EngineParameters.serializer(), future)
            assertEquals(EngineParameters.DEFAULT, decoded, future)
            assertEquals(Sport.entries, decoded.sportRules.keys.toList())
            assertEquals(expected, SessionEngine(decoded).calculate(input))
            // Même résultat par l'arbre JSON (`decodeFromJsonElement`).
            val tree = persistence.parseToJsonElement(future)
            assertEquals(
                EngineParameters.DEFAULT,
                persistence.decodeFromJsonElement(EngineParameters.serializer(), tree)
            )
        }
        // Une entrée inconnue vide se relit même sans `ignoreUnknownKeys` (aucun champ à sauter).
        val empty = text.replace(""""sportRules":{""", """"sportRules":{"SKIING":{},""")
        assertEquals(EngineParameters.DEFAULT, Json.decodeFromString(EngineParameters.serializer(), empty))
    }

    /**
     * CA1 : une **valeur** inconnue dans l'entrée d'un sport connu reste une erreur de lecture (l'ignorer ferait
     * calculer ce sport avec de mauvaises règles) ; `SessionTargets.of` retombe alors sur les cibles enregistrées
     * (test de l'appli, `SportRulesCompatibilityTest`).
     */
    @Test
    fun `an unknown value in a known sport entry is still a reading error`() {
        val text = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val futures = listOf(
            text.replace(""""RUNNING":{"duringEffort":"ALWAYS"""", """"RUNNING":{"duringEffort":"FUTURE_POLICY""""),
            text.replace(""""TRAIL":{"duringEffort":"ALWAYS"""", """"TRAIL":{"duringEffort":42"""),
            // Première occurrence = entrée CYCLING (seul le bloc `sportRules` a `sweatSource`).
            text.replaceFirst(""""sweatSource":"AIR"""", """"sweatSource":"SNOW"""")
        )
        futures.forEach { future ->
            assertTrue(future != text)
            val failure = runCatching { persistence.decodeFromString(EngineParameters.serializer(), future) }
            assertTrue(failure.exceptionOrNull() is SerializationException, "$failure")
            // Même refus par l'arbre JSON, où sauter l'entrée fautive serait possible.
            val tree = runCatching {
                persistence.decodeFromJsonElement(EngineParameters.serializer(), persistence.parseToJsonElement(future))
            }
            assertTrue(tree.exceptionOrNull() is SerializationException, "$tree")
        }
    }

    @Test
    fun `decoding re-applies sport rules validation`() {
        val invalid = listOf(
            """{"sportRules":{"RUNNING":{"carbSoftCapGramsPerHour":-1.0}}}""",
            """{"sportRules":{"RUNNING":{"intakeIntervalMinutes":500.0}}}"""
        )
        invalid.forEach { json ->
            val failure = runCatching { Json.decodeFromString(EngineParameters.serializer(), json) }
            assertTrue(failure.exceptionOrNull() is IllegalArgumentException, json)
        }
    }
}

/** Référence du ticket 111 : le bloc `sportRules` tel que l'écrit le sérialiseur généré d'une map. */
@Serializable
private data class GeneratedSportRules(val sportRules: Map<Sport, SportRules>)

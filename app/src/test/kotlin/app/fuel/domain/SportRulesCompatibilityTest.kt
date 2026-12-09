package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.WeatherSource
import app.fuel.domain.golden.GoldenParameters
import app.fuel.domain.golden.GoldenResources
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.Sport
import app.fuel.engine.SportRules
import app.fuel.engine.WaterSweatParameters
import app.fuel.engine.session.compositionTargets
import app.fuel.feature.fueling.SessionTargets
import app.fuel.feature.fueling.TargetsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 111 (CA6, CA9) : les paramètres enregistrés **avant** les règles par sport (jeux figés `parameters-v1.json`
 * à `parameters-v7.json` du ticket 109, lus tels quels, jamais modifiés) se relisent avec les règles communes et se
 * recalculent à l'identique ; ceux enregistrés **après** (bloc `sportRules`) se relisent à l'identique.
 */
class SportRulesCompatibilityTest {
    private fun decode(json: String) = PersistenceJson.decodeFromString(EngineParameters.serializer(), json)

    private fun encode(parameters: EngineParameters) =
        PersistenceJson.encodeToString(EngineParameters.serializer(), parameters)

    @Test
    fun `parameters saved by engine versions 1 to 7 read back with the common rules and the common schedule`() {
        for (version in GoldenParameters.VERSIONS) {
            val raw = GoldenResources.text("parameters-v$version.json")
            assertFalse("v$version", "sportRules" in raw)
            val parameters = decode(raw)

            assertEquals("v$version", emptyMap<Sport, SportRules>(), parameters.sportRules)
            for (sport in Sport.entries) {
                assertEquals("v$version $sport", SportRules(), parameters.rulesFor(sport))
                assertEquals("v$version $sport", parameters.schedule, parameters.scheduleFor(sport))
            }
            // Réécrits (avec un bloc `sportRules` vide) puis relus : égaux.
            val rewritten = encode(parameters)
            assertTrue("v$version", "\"sportRules\":{}" in rewritten)
            assertEquals("v$version", parameters, decode(rewritten))
        }
    }

    @Test
    fun `parameters saved with the sport rules block read back identically`() {
        val text = encode(EngineParameters.DEFAULT)
        assertTrue("\"sportRules\":{\"CYCLING\":" in text)
        assertEquals(EngineParameters.DEFAULT, decode(text))
        // Vélo, course, trail : règles communes ; natation (ticket 084-c) : ses règles livrées.
        Sport.entries.forEach { assertEquals(SportRules.defaultFor(it), decode(text).rulesFor(it)) }
        Sport.entries.filter {
            it.waterVenues.isEmpty()
        }.forEach { assertEquals(SportRules(), decode(text).rulesFor(it)) }
    }

    /** CA9 : une séance enregistrée avant le ticket (paramètres sans `sportRules`) se recalcule à l'identique. */
    @Test
    fun `a session saved before the sport rules is recalculated identically`() {
        val request = SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 150.0, rpe = 7)
        val current = encode(EngineParameters.DEFAULT)
        val beforeTicket = current.replace(Regex(""","sportRules":\{.*\}\}$"""), "}")
        assertFalse("sportRules" in beforeTicket)
        assertEquals(EngineParameters.DEFAULT.copy(sportRules = emptyMap()), decode(beforeTicket))

        for (paramsJson in listOf(beforeTicket, GoldenResources.text("parameters-v7.json"))) {
            val parameters = decode(paramsJson)
            val calculation = (SessionCalculator(parameters).calculate(request) as SessionOutcome.Success).calculation
            val entity = calculation.toSessionEntity(0L, WeatherSource.NONE)
                .copy(paramsJson = paramsJson, engineVersion = ENGINE_VERSION)

            val targets = SessionTargets.of(entity)

            assertEquals(TargetsSource.RECALCULATED, targets.source)
            assertEquals(calculation.toResult().compositionTargets(), targets.targets)
            // Mêmes chiffres qu'avec les paramètres actuels (règles communes explicites).
            val now = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
            assertEquals(now.carbs, calculation.carbs)
            assertEquals(now.hydration, calculation.hydration)
        }
    }

    /** Ticket 084-b (CA6) : le bloc `hydration` des versions 1 à 7 se relit avec la table de l'eau par défaut. */
    @Test
    fun `hydration blocks saved by engine versions 1 to 7 read back with the default water table`() {
        for (version in GoldenParameters.VERSIONS) {
            val raw = GoldenResources.text("parameters-v$version.json")
            assertFalse("v$version", "waterSweat" in raw)
            assertEquals("v$version", WaterSweatParameters(), decode(raw).hydration.waterSweat)
        }
    }

    /** Séance de course enregistrée avec ces paramètres, relue par `SessionTargets.of`. */
    private fun targetsWith(paramsJson: String): Pair<SessionTargets, SessionCalculation> {
        val request = SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 150.0, rpe = 7)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val entity = calculation.toSessionEntity(0L, WeatherSource.NONE)
            .copy(paramsJson = paramsJson, engineVersion = ENGINE_VERSION)
        return SessionTargets.of(entity) to calculation
    }

    /**
     * Ticket 084-b (CA1) : des paramètres écrits par une version qui connaît un sport de plus (clé `SKIING` fictive)
     * se relisent ; la séance se recalcule à l'identique.
     */
    @Test
    fun `a session whose parameters carry an unknown sport is recalculated identically`() {
        val current = encode(EngineParameters.DEFAULT)
        val future = current.replace(
            "\"sportRules\":{\"CYCLING\":",
            "\"sportRules\":{\"SKIING\":{\"duringEffort\":\"FUTURE_POLICY\"},\"CYCLING\":"
        )
        assertTrue("SKIING" in future)
        assertEquals(EngineParameters.DEFAULT, decode(future))

        val (targets, calculation) = targetsWith(future)

        assertEquals(TargetsSource.RECALCULATED, targets.source)
        assertEquals(calculation.toResult().compositionTargets(), targets.targets)
    }

    /**
     * Ticket 084-b (CA1) : une valeur inconnue dans l'entrée d'un sport connu reste illisible ; `SessionTargets.of`
     * retombe sur les cibles enregistrées, sans plantage.
     */
    @Test
    fun `an unknown value in a known sport entry falls back on the saved targets`() {
        val current = encode(EngineParameters.DEFAULT)
        val future = current.replace(
            "\"RUNNING\":{\"duringEffort\":\"ALWAYS\"",
            "\"RUNNING\":{\"duringEffort\":\"FUTURE_POLICY\""
        )
        assertTrue("FUTURE_POLICY" in future)

        val (targets, calculation) = targetsWith(future)

        assertEquals(TargetsSource.SAVED, targets.source)
        assertEquals(calculation.carbs.values.targetGramsPerHour, targets.targets.carbsGramsPerHour, 0.5)
        assertEquals(null, targets.targets.sessionCarbsSoftCapGramsPerHour)
    }
}

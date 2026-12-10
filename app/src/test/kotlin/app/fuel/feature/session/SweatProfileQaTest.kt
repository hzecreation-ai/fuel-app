package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.blocksAveragePowerWatts
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA ticket 086 (CA3) : la colonne `SessionEntity.inputsJson` écrite avant le ticket est relue puis réécrite
 * **octet pour octet**, et la séance relue donne exactement le même calcul qu'une saisie neuve.
 */
class SweatProfileQaTest {
    /** `inputsJson` complet, tel que `PersistenceJson` (encodeDefaults) l'écrivait avant le 086. */
    private fun legacyColumn(profile: String) =
        """{"sport":"CYCLING","intensityMode":"LEVEL","durationMinutes":180.0,"ftpWatts":null,""" +
            """"intensityFactor":null,"averagePowerWatts":null,"variabilityIndex":null,"rpe":null,""" +
            """"level":"TEMPO","distanceKm":null,"elevationGainM":null,"temperatureCelsius":31.0,""" +
            """"relativeHumidityPercent":60.0,"sweatProfile":"$profile","bodyMassKg":72.0,""" +
            """"plannedWorkJoules":null,"formatVersion":1,"peakTemperatureCelsius":null,""" +
            """"peakRelativeHumidityPercent":null}"""

    /**
     * Réécriture à l'identique des champs existants ; les champs ajoutés après le 086 (vides, en fin d'objet,
     * par exemple `blocksAveragePowerWatts` du 096) peuvent suivre.
     */
    private fun assertRewritten(column: String, rewritten: String) =
        assertTrue(rewritten, rewritten.startsWith(column.removeSuffix("}")))

    private fun fresh(profile: SweatProfile?) = SessionRequest(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = 180.0,
        level = IntensityLevel.TEMPO,
        temperatureCelsius = 31.0,
        relativeHumidityPercent = 60.0,
        sweatProfile = profile,
        bodyMassKg = 72.0
    )

    @Test
    fun `legacy inputsJson is rewritten byte for byte`() {
        for (profile in SweatProfile.entries) {
            val column = legacyColumn(profile.name)
            val request = PersistenceJson.decodeFromString(SessionRequest.serializer(), column)
            assertEquals(fresh(profile), request)
            assertRewritten(column, PersistenceJson.encodeToString(SessionRequest.serializer(), request))
        }
    }

    @Test
    fun `legacy session recomputes exactly like a fresh entry`() {
        val calculator = SessionCalculator(EngineParameters())
        for (profile in SweatProfile.entries) {
            val legacy = PersistenceJson.decodeFromString(SessionRequest.serializer(), legacyColumn(profile.name))
            val a = (calculator.calculate(legacy) as SessionOutcome.Success).calculation
            val b = (calculator.calculate(fresh(profile)) as SessionOutcome.Success).calculation
            assertEquals(b.hydration, a.hydration)
        }
    }

    @Test
    fun `legacy inputsJson without sweat profile keeps the engine default`() {
        val column = legacyColumn("X").replace("\"sweatProfile\":\"X\"", "\"sweatProfile\":null")
        val request = PersistenceJson.decodeFromString(SessionRequest.serializer(), column)
        assertEquals(null, request.sweatProfile)
        assertRewritten(column, PersistenceJson.encodeToString(SessionRequest.serializer(), request))
    }
}

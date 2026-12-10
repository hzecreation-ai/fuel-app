package app.fuel.feature.session

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 086 : une seule énumération [SweatProfile], celle du moteur, sans conversion par le nom entre `:data`
 * et `:engine`. Les entrées de séance enregistrées avant le ticket (`SessionEntity.inputsJson`, Room) se relisent
 * à l'identique et donnent le même calcul.
 */
class SweatProfileCompatibilityTest {
    /** Entrée telle qu'écrite par une version d'avant le 086 (profil sérialisé par son nom). */
    private fun legacyInputs(profile: String) =
        """{"sport":"CYCLING","intensityMode":"LEVEL","durationMinutes":180.0,"level":"TEMPO",""" +
            """"temperatureCelsius":25.0,"relativeHumidityPercent":50.0,"sweatProfile":"$profile",""" +
            """"bodyMassKg":70.0,"formatVersion":1}"""

    @Test
    fun `inputs stored before 086 are read back with the same sweat profile`() {
        for (profile in SweatProfile.entries) {
            val request = PersistenceJson.decodeFromString(SessionRequest.serializer(), legacyInputs(profile.name))
            assertEquals(profile, request.sweatProfile)
            // Réécriture identique : la valeur reste le nom de l'entrée.
            val written = PersistenceJson.encodeToString(SessionRequest.serializer(), request)
            assertTrue(written, written.contains("\"sweatProfile\":\"${profile.name}\""))
        }
    }

    @Test
    fun `stored entries names are unchanged (LIGHT, MEDIUM, HEAVY)`() {
        assertEquals(listOf("LIGHT", "MEDIUM", "HEAVY"), SweatProfile.entries.map { it.name })
    }

    @Test
    fun `the request profile reaches the engine as is`() {
        val calculator = SessionCalculator(EngineParameters())
        fun water(profile: SweatProfile?): Double {
            val request = SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 180.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = 25.0,
                relativeHumidityPercent = 50.0,
                sweatProfile = profile,
                bodyMassKg = 70.0
            )
            val outcome = calculator.calculate(request) as SessionOutcome.Success
            return outcome.calculation.hydration.values.waterMlPerHour
        }
        val light = water(SweatProfile.LIGHT)
        val medium = water(SweatProfile.MEDIUM)
        val heavy = water(SweatProfile.HEAVY)
        assertTrue("$light < $medium < $heavy", light < medium && medium < heavy)
        // Sans profil, le moteur prend son défaut (MEDIUM).
        assertEquals(medium, water(null), 0.0)
    }
}

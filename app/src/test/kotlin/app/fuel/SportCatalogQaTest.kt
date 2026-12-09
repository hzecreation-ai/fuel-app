package app.fuel

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toInput
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.session.CarbMethod
import app.fuel.engine.session.SessionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA ticket 083 (catalogue des sports) : séances enregistrées relues à l'identique, même choix de méthode qu'avant,
 * et garde-fou renforcé (égalité par `equals`, listes ou tables de sports, import des constantes, `when` à sujet
 * imbriqué).
 */
class SportCatalogQaTest {
    /** Entrée telle qu'écrite avant le 083 (`SessionEntity.inputsJson`, sport de `:data` sérialisé par son nom). */
    private fun legacyInputs(sport: String) =
        """{"sport":"$sport","intensityMode":"LEVEL","durationMinutes":120.0,"level":"TEMPO",""" +
            """"temperatureCelsius":20.0,"relativeHumidityPercent":50.0,"bodyMassKg":70.0,"formatVersion":1}"""

    @Test
    fun `inputs stored before 083 are read back with the same sport and rewritten identically`() {
        for (name in listOf("CYCLING", "RUNNING", "TRAIL")) {
            val text = legacyInputs(name)
            val request = PersistenceJson.decodeFromString(SessionRequest.serializer(), text)
            assertEquals(name, request.sport.name)
            val written = PersistenceJson.encodeToString(SessionRequest.serializer(), request)
            assertTrue(written, written.contains("\"sport\":\"$name\""))
            assertEquals(request, PersistenceJson.decodeFromString(SessionRequest.serializer(), written))
        }
    }

    private fun request(sport: Sport, mode: IntensityMode = IntensityMode.LEVEL) = SessionRequest(
        sport = sport,
        intensityMode = mode,
        durationMinutes = null,
        level = IntensityLevel.TEMPO,
        distanceKm = 20.0,
        elevationGainM = 800.0,
        temperatureCelsius = 20.0,
        relativeHumidityPercent = 50.0,
        bodyMassKg = 70.0
    )

    @Test
    fun `a course without duration is estimated in trail only, as before`() {
        val calculator = SessionCalculator()
        val trail = calculator.calculate(request(Sport.TRAIL))
        assertTrue("$trail", trail is SessionOutcome.Success)
        assertTrue((trail as SessionOutcome.Success).calculation.durationMinutes > 0.0)

        for (sport in listOf(Sport.RUNNING, Sport.CYCLING)) {
            val outcome = calculator.calculate(request(sport))
            assertTrue("$sport : $outcome", outcome is SessionOutcome.Invalid)
            assertTrue(InputError.DURATION_MISSING in (outcome as SessionOutcome.Invalid).errors)
            // Le parcours n'est pas transmis au moteur hors trail : pas d'erreur « parcours réservé au trail ».
            assertFalse(InputError.COURSE_ESTIMATE_TRAIL_ONLY in outcome.errors)
        }
    }

    @Test
    fun `power method only for cycling in IF or average power modes`() {
        for (mode in IntensityMode.entries) {
            for (sport in Sport.entries) {
                val expected = sport == Sport.CYCLING && mode in SessionRequest.POWER_MODES
                val method = SessionEngine().carbMethod(request(sport, mode).toInput())
                assertEquals("$sport $mode", expected, method == CarbMethod.POWER)
            }
        }
    }

    @Test
    fun `guard also catches equals, sport lists or tables, constant imports and nested when subjects`() {
        val sample = """
            import app.fuel.engine.Sport.CYCLING
            fun bad(sport: Sport, other: Sport?) {
                val a = sport.equals(Sport.CYCLING)
                val b = Sport.TRAIL.equals(other)
                val c = setOf(Sport.CYCLING)
                val d = mapOf(Sport.CYCLING to 1)[sport] ?: 0
                val e = mapOf("Ride" to Sport.CYCLING)
                val f = when (val s = pick(other)) {
                    Sport.RUNNING -> 1
                    else -> 2
                }
            }
        """.trimIndent()

        assertEquals(
            listOf(
                "Sample.kt:1 : import des constantes de sport",
                "Sample.kt:3 : comparaison à une constante de sport",
                "Sample.kt:4 : comparaison à une constante de sport",
                "Sample.kt:5 : liste ou table de sports hors du catalogue",
                "Sample.kt:6 : liste ou table de sports hors du catalogue",
                "Sample.kt:7 : liste ou table de sports hors du catalogue",
                "Sample.kt:8 : when sur des sports avec une branche else"
            ),
            SportCatalogRules.violations("Sample.kt", sample)
        )
    }

    @Test
    fun `guard accepts an exhaustive when with a nested subject and the catalogue entries`() {
        val sample = """
            import app.fuel.engine.Sport
            fun ok(other: Sport?): Int {
                val all = Sport.entries.filter { it.supportsPower }
                return when (val s = pick(other)) {
                    Sport.CYCLING -> 1
                    Sport.RUNNING, Sport.TRAIL -> 2
                }
            }
        """.trimIndent()

        assertEquals(emptyList<String>(), SportCatalogRules.violations("Ok.kt", sample))
    }
}

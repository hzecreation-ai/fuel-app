package app.fuel.engine.multisport

import app.fuel.engine.EngineParameters
import app.fuel.engine.MultisportParameters
import app.fuel.engine.ScheduleParameters
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/** Bloc `EngineParameters.multisport` (ticket 085-c) : valeurs du PO, validation, sérialisation. */
class MultisportParametersTest {
    private val persistence = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun `default values are the PO values of 09-12-2026`() {
        val p = EngineParameters.DEFAULT.multisport
        assertEquals(MultisportParameters(), p)
        assertEquals(15.0, p.bikeNoCarbFirstMinutes)
        assertEquals(0.0, p.bikeNoCarbLastMinutes)
        assertEquals(150.0, p.shortFormatMaxTotalMinutes)
        assertEquals(30.0, p.shortFormatMinCarbsGramsPerHour)
        assertEquals(60.0, p.shortFormatMaxCarbsGramsPerHour)
        assertEquals(75.0, p.shortFormatNoCarbsMaxTotalMinutes)
        assertEquals(30.0, p.shortFormatNoCarbsMaxSegmentMinutes)
        assertEquals(10.0, p.catchUpSurplusWarningGrams)
        assertEquals(15.0, p.snackLatestMinutesBefore)
        // Ticket 124 (recette PO, décision du porteur du 10/12/2026) : eau de la course du triathlon.
        assertEquals(800.0, p.runMaxWaterMlPerHour)
    }

    @Test
    fun `invalid values are refused`() {
        assertThrows(IllegalArgumentException::class.java) { MultisportParameters(bikeNoCarbFirstMinutes = -1.0) }
        assertThrows(IllegalArgumentException::class.java) {
            MultisportParameters(snackLatestMinutesBefore = Double.NaN)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MultisportParameters(catchUpSurplusWarningGrams = Double.POSITIVE_INFINITY)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MultisportParameters(shortFormatMaxCarbsGramsPerHour = 0.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MultisportParameters(shortFormatMinCarbsGramsPerHour = 70.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MultisportParameters(shortFormatNoCarbsMaxTotalMinutes = 200.0)
        }
        assertThrows(IllegalArgumentException::class.java) { MultisportParameters(runMaxWaterMlPerHour = 0.0) }
        assertThrows(IllegalArgumentException::class.java) { MultisportParameters(runMaxWaterMlPerHour = Double.NaN) }
        // Fenêtres du vélo plus longues que la durée maximale de l'échéancier.
        assertThrows(IllegalArgumentException::class.java) {
            EngineParameters(
                schedule = ScheduleParameters(maxDurationMinutes = 20.0),
                multisport = MultisportParameters(bikeNoCarbFirstMinutes = 15.0, bikeNoCarbLastMinutes = 5.0)
            )
        }
    }

    @Test
    fun `the block survives a JSON round trip and is absent from older parameters`() {
        val custom = EngineParameters.DEFAULT.copy(multisport = MultisportParameters(catchUpSurplusWarningGrams = 5.0))
        val text = persistence.encodeToString(EngineParameters.serializer(), custom)
        assertEquals(custom, persistence.decodeFromString(EngineParameters.serializer(), text))

        // Paramètres enregistrés avant la v10 : pas de bloc `multisport` ⇒ valeurs du PO.
        val v9 = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
            .replace(Regex(""","multisport":\{[^}]*\}"""), "")
        assertEquals(EngineParameters.DEFAULT, persistence.decodeFromString(EngineParameters.serializer(), v9))
    }
}

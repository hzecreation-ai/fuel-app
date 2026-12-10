package app.fuel.engine

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * Table de sudation dans l'eau (ticket 084-b, CA5 et CA6) : valeurs de la fiche 084 et bornes tranchées par le PO
 * (Q12), validation, et relecture d'un bloc `hydration` enregistré avant le ticket (table par défaut).
 */
class WaterSweatParametersTest {
    private val persistence = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun `default table is the one decided by the product owner`() {
        val table = WaterSweatParameters()
        assertEquals(
            listOf(
                WaterSweatBand(200.0, 18.0, upToInclusive = false),
                WaterSweatBand(300.0, 24.0, upToInclusive = true),
                WaterSweatBand(500.0, 28.0, upToInclusive = true),
                WaterSweatBand(800.0, null)
            ),
            table.bands
        )
        assertEquals(300.0, table.withoutTemperatureMlPerHour)
        assertEquals(22.0, table.wetsuitFromCelsius)
        assertEquals(500.0, table.wetsuitMinSweatRateMlPerHour)
        assertEquals(0.0, table.minTemperatureCelsius)
        assertEquals(40.0, table.maxTemperatureCelsius)
        assertEquals(table, HydrationParameters().waterSweat)
        assertEquals(table, EngineParameters.DEFAULT.hydration.waterSweat)
        // Bornes : 18 exclu de la première ligne, 24 et 28 inclus dans la leur.
        val bounds = listOf(17.9 to 200.0, 18.0 to 300.0, 24.0 to 300.0, 24.1 to 500.0, 28.0 to 500.0, 28.1 to 800.0)
        bounds.forEach { (t, rate) -> assertEquals(rate, table.bandRateAt(t), "$t °C") }
    }

    @Test
    fun `a band covers temperatures up to its bound`() {
        assertTrue(WaterSweatBand(1.0, 10.0, upToInclusive = true).covers(10.0))
        assertFalse(WaterSweatBand(1.0, 10.0, upToInclusive = false).covers(10.0))
        assertTrue(WaterSweatBand(1.0, 10.0, upToInclusive = false).covers(9.99))
        assertFalse(WaterSweatBand(1.0, 10.0).covers(10.01))
        assertTrue(WaterSweatBand(1.0).covers(1_000.0))
    }

    @Test
    fun `invalid tables are refused`() {
        val invalid = listOf<() -> WaterSweatParameters>(
            { WaterSweatParameters(bands = emptyList()) },
            { WaterSweatParameters(bands = listOf(WaterSweatBand(0.0))) },
            { WaterSweatParameters(bands = listOf(WaterSweatBand(Double.NaN))) },
            { WaterSweatParameters(bands = listOf(WaterSweatBand(100.0, 20.0))) },
            { WaterSweatParameters(bands = listOf(WaterSweatBand(100.0), WaterSweatBand(200.0))) },
            {
                WaterSweatParameters(
                    bands = listOf(WaterSweatBand(100.0, Double.POSITIVE_INFINITY), WaterSweatBand(200.0))
                )
            },
            {
                WaterSweatParameters(
                    bands = listOf(WaterSweatBand(100.0, 20.0), WaterSweatBand(150.0, 20.0), WaterSweatBand(200.0))
                )
            },
            { WaterSweatParameters(bands = listOf(WaterSweatBand(300.0, 20.0), WaterSweatBand(200.0))) },
            { WaterSweatParameters(withoutTemperatureMlPerHour = 0.0) },
            { WaterSweatParameters(wetsuitMinSweatRateMlPerHour = -1.0) },
            { WaterSweatParameters(wetsuitFromCelsius = Double.NaN) },
            { WaterSweatParameters(minTemperatureCelsius = Double.NEGATIVE_INFINITY) },
            { WaterSweatParameters(maxTemperatureCelsius = Double.NaN) },
            { WaterSweatParameters(minTemperatureCelsius = 40.0, maxTemperatureCelsius = 40.0) }
        )
        invalid.forEachIndexed { index, build -> assertThrows<IllegalArgumentException>("cas $index") { build() } }
        // Une seule ligne, sans borne : acceptée ; valeurs égales entre lignes : acceptées.
        WaterSweatParameters(bands = listOf(WaterSweatBand(300.0)))
        WaterSweatParameters(bands = listOf(WaterSweatBand(300.0, 20.0), WaterSweatBand(300.0)))
    }

    /** CA6 : un bloc `hydration` enregistré avant le 084-b (sans `waterSweat`) se relit avec la table par défaut. */
    @Test
    fun `a hydration block saved before the ticket reads back with the default water table`() {
        val current = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        assertTrue(""""waterSweat":{"bands":[{"sweatRateMlPerHour":200.0,"upToCelsius":18.0,""" in current, current)
        val before = current.replace(Regex(""","waterSweat":\{.*?"wetsuitWarmWaterAboveCelsius":24\.0\}"""), "")
        assertFalse("waterSweat" in before)
        assertEquals(EngineParameters.DEFAULT, persistence.decodeFromString(EngineParameters.serializer(), before))
    }

    @Test
    fun `a custom water table survives a JSON round trip and is validated on reading`() {
        val custom = EngineParameters.DEFAULT.copy(
            hydration = HydrationParameters(
                waterSweat = WaterSweatParameters(
                    bands = listOf(WaterSweatBand(250.0, 20.0, upToInclusive = false), WaterSweatBand(600.0)),
                    wetsuitFromCelsius = 23.0
                )
            )
        )
        val text = persistence.encodeToString(EngineParameters.serializer(), custom)
        assertEquals(custom, persistence.decodeFromString(EngineParameters.serializer(), text))

        val invalid = """{"hydration":{"waterSweat":{"bands":[]}}}"""
        val failure = runCatching { persistence.decodeFromString(EngineParameters.serializer(), invalid) }
        assertTrue(failure.exceptionOrNull() is IllegalArgumentException, "$failure")
    }

    /** Ticket 084-c (CA4, Q11) : eau « chaude » strictement au-delà de 28 °C, ou de 24 °C avec la combinaison. */
    @Test
    fun `warm water is strictly above 28 degrees, or 24 degrees with a wetsuit`() {
        val table = WaterSweatParameters()
        assertFalse(table.isWarm(28.0, wetsuit = false))
        assertTrue(table.isWarm(28.1, wetsuit = false))
        assertFalse(table.isWarm(24.0, wetsuit = true))
        assertTrue(table.isWarm(24.1, wetsuit = true))
        assertFalse(table.isWarm(26.0, wetsuit = false))
        assertFalse(table.isWarm(null, wetsuit = true))
        assertThrows<IllegalArgumentException> { WaterSweatParameters(warmWaterAboveCelsius = Double.NaN) }
        assertThrows<IllegalArgumentException> {
            WaterSweatParameters(wetsuitWarmWaterAboveCelsius = Double.POSITIVE_INFINITY)
        }
    }

    /** Ticket 084-c : un bloc `waterSweat` écrit au 084-b (sans les seuils « eau chaude ») se relit avec leurs défauts. */
    @Test
    fun `a water block saved before the warm water thresholds reads back with their defaults`() {
        val current = persistence.encodeToString(EngineParameters.serializer(), EngineParameters.DEFAULT)
        val before = current.replace(""","warmWaterAboveCelsius":28.0,"wetsuitWarmWaterAboveCelsius":24.0""", "")
        assertFalse("warmWater" in before)
        assertEquals(EngineParameters.DEFAULT, persistence.decodeFromString(EngineParameters.serializer(), before))
    }
}

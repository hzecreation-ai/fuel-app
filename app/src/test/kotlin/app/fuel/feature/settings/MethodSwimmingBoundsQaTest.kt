package app.fuel.feature.settings

import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.Sport
import app.fuel.engine.WaterSweatBand
import app.fuel.engine.WaterSweatParameters
import app.fuel.engine.WaterVenue
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionInput
import app.fuel.engine.session.SessionIntensity
import app.fuel.engine.session.WaterConditions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 084-i (revue + QA du 09/12/2026) : les bornes affichées par la section « Natation » (« De 18 à 24 °C »,
 * « Plus de 24 et jusqu'à 28 °C », « à partir de 22 °C », « Au-delà de 28 °C ») sont celles que le moteur applique
 * réellement (`WaterSweatParameters.bandRateAt`, `isWarm`, plancher de la combinaison par `SessionEngine`), borne
 * incluse ou exclue comprise, pour la table par défaut et pour une table de test aux bornes mêlées.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MethodSwimmingBoundsQaTest {
    private val resources get() = RuntimeEnvironment.getApplication().resources
    private val defaults = EngineParameters.DEFAULT
    private val epsilon = 0.01

    /** Espaces insécables (nombre et unité, ticket 101) remplacées par des espaces simples pour la comparaison. */
    private fun plain(text: String) = text.replace(' ', ' ').replace(' ', ' ')

    /** Chaque palier affiché couvre, dans le moteur, exactement ses bornes : incluse ⇒ son débit, exclue ⇒ un autre. */
    private fun assertBandsMatchEngine(table: WaterSweatParameters) {
        val shown = MethodFacts.sweatBands(table.bands)
        assertEquals(table.bands.size, shown.size)
        shown.forEach { band ->
            val label = bandLabel(resources, band)
            band.lowerCelsius?.let { low ->
                assertEquals(label, band.mlPerHour, table.bandRateAt(low + epsilon), 0.0)
                if (band.lowerInclusive) {
                    assertEquals(
                        "$label : $low °C devrait être dans le palier",
                        band.mlPerHour,
                        table.bandRateAt(low),
                        0.0
                    )
                } else {
                    assertNotEquals(
                        "$label : $low °C ne devrait pas être dans le palier",
                        band.mlPerHour,
                        table.bandRateAt(low),
                        0.0
                    )
                }
            }
            band.upperCelsius?.let { high ->
                assertEquals(label, band.mlPerHour, table.bandRateAt(high - epsilon), 0.0)
                if (band.upperInclusive) {
                    assertEquals(
                        "$label : $high °C devrait être dans le palier",
                        band.mlPerHour,
                        table.bandRateAt(high),
                        0.0
                    )
                } else {
                    assertNotEquals(
                        "$label : $high °C ne devrait pas être dans le palier",
                        band.mlPerHour,
                        table.bandRateAt(high),
                        0.0
                    )
                }
            }
        }
    }

    @Test
    fun `default band labels match the engine bounds`() {
        val table = defaults.hydration.waterSweat
        assertBandsMatchEngine(table)
        assertEquals(
            listOf("Moins de 18 °C", "De 18 à 24 °C", "Plus de 24 et jusqu'à 28 °C", "Plus de 28 °C"),
            MethodFacts.sweatBands(table.bands).map { plain(bandLabel(resources, it)) }
        )
    }

    @Test
    fun `labels of a table with mixed bounds match the engine bounds`() {
        val table = WaterSweatParameters(
            bands = listOf(
                WaterSweatBand(150.0, upToCelsius = 16.0),
                WaterSweatBand(250.0, upToCelsius = 20.5, upToInclusive = false),
                WaterSweatBand(350.0, upToCelsius = 25.0, upToInclusive = false),
                WaterSweatBand(450.0, upToCelsius = 29.0),
                WaterSweatBand(900.0)
            )
        )
        assertBandsMatchEngine(table)
        assertEquals(
            listOf(
                "Jusqu'à 16 °C",
                "Plus de 16 et moins de 20,5 °C",
                "De 20,5 à moins de 25 °C",
                "De 25 à 29 °C",
                "Plus de 29 °C"
            ),
            MethodFacts.sweatBands(table.bands).map { plain(bandLabel(resources, it)) }
        )
    }

    @Test
    fun `warm water threshold is strict, as the text says (au-delà)`() {
        val facts = MethodFacts.from().swimming
        val table = defaults.hydration.waterSweat
        assertFalse(table.isWarm(facts.warmWaterAboveCelsius, wetsuit = false))
        assertTrue(table.isWarm(facts.warmWaterAboveCelsius + epsilon, wetsuit = false))
        assertFalse(table.isWarm(facts.wetsuitWarmWaterAboveCelsius, wetsuit = true))
        assertTrue(table.isWarm(facts.wetsuitWarmWaterAboveCelsius + epsilon, wetsuit = true))
    }

    @Test
    fun `wetsuit floor starts at its threshold included, as the text says (à partir de)`() {
        val facts = MethodFacts.from().swimming

        fun sweat(temperature: Double): Double {
            val input = SessionInput(
                Sport.SWIMMING,
                SessionIntensity.Perceived.Rpe(5),
                60.0,
                water = WaterConditions(WaterVenue.OPEN_WATER, temperature, wetsuit = true)
            )
            val result = SessionEngine(defaults).calculate(input)
            check(result is EngineResult.Success) { "attendu un succès, obtenu $result" }
            return result.value.hydration.values.sweatRateMlPerHour
        }
        assertEquals(facts.wetsuitMinSweatMlPerHour, sweat(facts.wetsuitFromCelsius), 0.0)
        assertTrue(sweat(facts.wetsuitFromCelsius - epsilon) < facts.wetsuitMinSweatMlPerHour)
    }
}

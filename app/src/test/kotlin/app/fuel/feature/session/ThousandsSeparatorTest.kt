package app.fuel.feature.session

import app.fuel.feature.home.IntervalsStepFormat
import app.fuel.network.intervals.StepTarget
import app.fuel.network.intervals.TargetKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * BUG-101 (décision du designer du 03/12/2026, §1.3) : milliers séparés par une espace insécable U+00A0 dès 1 000,
 * posée par le formateur commun ; jamais U+202F (trop étroite dans Google Sans Flex) ni U+2009.
 */
class ThousandsSeparatorTest {
    private val nbsp = ' '

    @Test
    fun `CA1 thousands are grouped with a no-break space from 1 000, integer part only`() {
        assertEquals("1${nbsp}500", SessionFormat.number(1500.0))
        assertEquals("12${nbsp}345", SessionFormat.number(12345.0))
        assertEquals("1${nbsp}234,5", SessionFormat.number(1234.5, 1))
        assertEquals("999", SessionFormat.number(999.0))
        assertEquals("-1${nbsp}500", SessionFormat.number(-1500.0))
        assertEquals("1${nbsp}000", SessionFormat.number(1000.0))
        assertEquals("1${nbsp}000${nbsp}000", SessionFormat.number(1_000_000.0))
        // Partie décimale jamais groupée.
        assertEquals("1${nbsp}234,5678", SessionFormat.number(1234.5678, 4))
        // L'arrondi au demi supérieur (revue 014) est conservé, y compris quand il franchit 1 000.
        assertEquals("1${nbsp}000", SessionFormat.number(999.5))
        assertEquals("351", SessionFormat.number(350.5))
    }

    @Test
    fun `CA1 the separator is U+00A0`() {
        assertEquals(0x00A0, SessionFormat.THOUSANDS_SEPARATOR.code)
    }

    @Test
    fun `CA2 no narrow or thin space from 0 to 1 000 000, in either formatter`() {
        val forbidden = listOf(' ', ' ', ' ')
        val target = { value: Double -> StepTarget(TargetKind.POWER, value, value, "w") }
        var value = 0.0
        while (value <= 1_000_000.0) {
            val texts = listOf(
                SessionFormat.number(value),
                SessionFormat.number(value + 0.25, 2),
                IntervalsStepFormat.target(target(value)),
                IntervalsStepFormat.distance(value)
            )
            texts.forEach { text ->
                forbidden.forEach { c -> assertFalse("U+%04X dans « $text »".format(c.code), text.contains(c)) }
            }
            value = if (value < 2_000.0) value + 1.0 else value * 1.01 + 7.0
        }
    }

    @Test
    fun `CA3 an Intervals target of 1 200 W reads 1 200 W with no-break spaces`() {
        val target = StepTarget(TargetKind.POWER, 1200.0, 1200.0, "w")
        assertEquals("1${nbsp}200${nbsp}W", IntervalsStepFormat.target(target))
        assertEquals("999${nbsp}m", IntervalsStepFormat.distance(999.0))
    }
}

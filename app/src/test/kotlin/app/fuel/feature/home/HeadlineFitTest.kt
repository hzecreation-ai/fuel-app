package app.fuel.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ticket 063 (CA6) : le titre se réduit de 34 sp jusqu'à 24 sp, puis passe sur plusieurs lignes. */
class HeadlineFitTest {
    @Test
    fun `sizes go from displaySmall down to the 24 sp floor`() {
        val factors = HeadlineFit.factors(maxSp = 34f, minSp = 24f)

        assertEquals(HeadlineFit.STEPS + 1, factors.size)
        assertEquals(1f, factors.first(), 0.0001f)
        assertEquals(24f, 34f * factors.last(), 0.0001f)
        assertTrue(factors.zipWithNext().all { (a, b) -> a > b })
    }

    @Test
    fun `a size fits on two lines without a word wider than the line`() {
        assertTrue(HeadlineFit.fits(lineCount = 2, widestWordPx = 300, widthPx = 320))
        assertFalse(HeadlineFit.fits(lineCount = 3, widestWordPx = 300, widthPx = 320))
        assertFalse(HeadlineFit.fits(lineCount = 2, widestWordPx = 321, widthPx = 320))
    }
}

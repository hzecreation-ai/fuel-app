package app.fuel.feature.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Partage de la largeur de la rangée du bas (BUG-113). */
class RowSplitTest {
    private val even = listOf(1f, 1f, 1f)

    @Test
    fun `everything fits - equal thirds, rounding given to the last cell`() {
        assertEquals(listOf(104, 104, 105), RowSplit.widths(313, listOf(80, 70, 90), even))
    }

    @Test
    fun `a wider word takes what it needs, the others share the rest`() {
        // « Reprendre » 112 px sur 312 : les deux autres se partagent 200.
        assertEquals(listOf(112, 100, 100), RowSplit.widths(312, listOf(112, 70, 90), even))
    }

    @Test
    fun `a second button pushed below its minimum is fixed too`() {
        assertEquals(listOf(150, 60, 90), RowSplit.widths(300, listOf(150, 50, 90), even))
    }

    @Test
    fun `weights are kept for the free cells`() {
        assertEquals(listOf(200, 100), RowSplit.widths(300, listOf(60, 60), listOf(2f, 1f)))
    }

    @Test
    fun `minimums that do not fit together mean stacking`() {
        assertNull(RowSplit.widths(300, listOf(150, 100, 60), even))
    }

    @Test
    fun `widths always add up to the free space and respect every minimum`() {
        val mins = listOf(137, 48, 101)
        val widths = RowSplit.widths(312, mins, even)!!
        assertEquals(312, widths.sum())
        mins.indices.forEach { assert(widths[it] >= mins[it]) }
    }
}

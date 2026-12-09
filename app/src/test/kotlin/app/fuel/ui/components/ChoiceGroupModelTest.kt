package app.fuel.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** Ticket 060 : répartition des options d'un groupe de choix en rangées (jamais plus étroites que leur libellé). */
class ChoiceGroupModelTest {
    @Test
    fun `everything fits on one row`() {
        assertEquals(listOf(3), ChoiceGroupModel.rows(listOf(100, 120, 90), available = 328, gap = 4))
    }

    @Test
    fun `exact fit stays on one row`() {
        assertEquals(listOf(2), ChoiceGroupModel.rows(listOf(162, 162), available = 328, gap = 4))
    }

    @Test
    fun `an option that does not fit goes to the next row`() {
        assertEquals(listOf(2, 1), ChoiceGroupModel.rows(listOf(150, 150, 150), available = 328, gap = 4))
    }

    @Test
    fun `wide options each take their own row`() {
        assertEquals(listOf(1, 1, 1), ChoiceGroupModel.rows(listOf(200, 400, 200), available = 328, gap = 4))
    }

    @Test
    fun `no option, no row`() {
        assertEquals(emptyList<Int>(), ChoiceGroupModel.rows(emptyList(), available = 328, gap = 4))
    }

    @Test
    fun `the remaining space is shared equally and the row is filled`() {
        val widths = ChoiceGroupModel.rowWidths(listOf(100, 120, 90), available = 328, gap = 4)
        // Place libre : 328 − 310 − 8 = 10 → 4, 3, 3.
        assertEquals(listOf(104, 123, 93), widths)
        assertEquals(328, widths.sum() + 2 * 4)
    }

    @Test
    fun `a single option wider than the row is brought back to the row`() {
        assertEquals(listOf(328), ChoiceGroupModel.rowWidths(listOf(400), available = 328, gap = 4))
    }

    @Test
    fun `tiles - four on a row when the longest word fits, else two rows of two (ticket 084-j)`() {
        // 360 dp − 2 × 16 = 328 ; 4 tuiles : (328 − 12) / 4 = 79.
        assertEquals(4, ChoiceGroupModel.tileColumns(listOf(50, 70, 52, 76), available = 328, gap = 4))
        // À 200 % : « Natation » ne tient plus dans 79 → 2 colonnes de 162.
        assertEquals(2, ChoiceGroupModel.tileColumns(listOf(100, 140, 104, 152), available = 328, gap = 4))
        // Jamais 3 + 1 : seulement des rangées pleines.
        assertEquals(1, ChoiceGroupModel.tileColumns(listOf(100, 100, 100, 200), available = 328, gap = 4))
        assertEquals(1, ChoiceGroupModel.tileColumns(emptyList(), available = 328, gap = 4))
    }

    @Test
    fun `tiles have equal widths that fill the row`() {
        assertEquals(listOf(79, 79, 79, 79), ChoiceGroupModel.tileWidths(4, available = 328, gap = 4))
        assertEquals(listOf(162, 162), ChoiceGroupModel.tileWidths(2, available = 328, gap = 4))
        assertEquals(listOf(110, 109, 109), ChoiceGroupModel.tileWidths(3, available = 336, gap = 4))
    }
}

package app.fuel.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** BUG-076 et BUG-077 (ticket 047) : disposition des boutons d'une carte de séance prévue selon la place. */
class CardButtonLayoutTest {
    // Carte d'un écran de 360 dp : 360 − 2 × 16 (marges écran) − 2 × 16 (marges carte).
    private val card360 = 296f

    @Test
    fun `step buttons stay side by side with the icon in front while the word fits`() {
        // Bouton : (296 − 8) / 2 = 144 ; texte devant l'icône : 144 − 24 − 28 = 92.
        assertEquals(StepButtonsLayout.ROW, CardButtonLayout.stepLayout(card360, 60f))
        assertEquals(StepButtonsLayout.ROW, CardButtonLayout.stepLayout(card360, 91f))
    }

    @Test
    fun `then the icon goes above the label, then the buttons are stacked`() {
        assertEquals(StepButtonsLayout.ROW_ICON_ABOVE, CardButtonLayout.stepLayout(card360, 92f))
        assertEquals(StepButtonsLayout.ROW_ICON_ABOVE, CardButtonLayout.stepLayout(card360, 119f))
        assertEquals(StepButtonsLayout.STACKED, CardButtonLayout.stepLayout(card360, 120f))
    }

    @Test
    fun `edit and delete stay side by side only while the widest word fits`() {
        // (296 − 8) / 2 − 24 = 120.
        assertTrue(CardButtonLayout.actionsSideBySide(card360, 119f))
        assertFalse(CardButtonLayout.actionsSideBySide(card360, 120f))
    }

    @Test
    fun `words split on spaces, non-breaking ones included`() {
        assertEquals(
            listOf("Modifier", "la", "séance", "Supprimer"),
            CardButtonLayout.words(listOf("Modifier la séance", "Supprimer"))
        )
    }
}

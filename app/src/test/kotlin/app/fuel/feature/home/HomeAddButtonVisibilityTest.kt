package app.fuel.feature.home

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 038 : accès rapides retirés, « + » masqué tant que « Nouvelle séance » est visible. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeAddButtonVisibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun show(planned: List<PlannedSession>, onNewSession: () -> Unit = {}) {
        composeRule.setContent {
            FuelTheme { HomeScreen(onNewSession = onNewSession, planned = planned) }
        }
    }

    private fun addButton() = composeRule.onNodeWithContentDescription(text(R.string.home_add))

    @Test
    fun `add button is shown only once new session is known to be off screen`() {
        assertFalse(isAddButtonShown(null))
        assertFalse(isAddButtonShown(true))
        assertTrue(isAddButtonShown(false))
    }

    @Test
    fun `an element counts as visible as soon as one pixel of it is shown`() {
        assertTrue(Rect(0f, 880f, 400f, 881f).isPartlyShown())
        assertTrue(Rect(0f, 0f, 400f, 168f).isPartlyShown())
        // Bornes rognées à vide : hors de la zone affichée.
        assertFalse(Rect(0f, 891f, 400f, 891f).isPartlyShown())
        assertFalse(Rect.Zero.isPartlyShown())
    }

    @Test
    fun `quick access section is gone, new session stays a full width 56 dp button`() {
        var opened = 0
        show(emptyList(), onNewSession = { opened++ })

        composeRule.onNodeWithText("Accès rapides").assertDoesNotExist()
        composeRule.onNodeWithText("Mes produits").assertDoesNotExist()
        composeRule.onNodeWithText("Mon historique").assertDoesNotExist()
        composeRule.onNodeWithText("Calculez vos glucides", substring = true).assertDoesNotExist()
        val button = composeRule.onNodeWithText(text(R.string.home_new_session))
        button.assertHasClickAction().assertHeightIsAtLeast(56.dp)
        val width = button.getUnclippedBoundsInRoot().let { it.right - it.left }
        val rootWidth = composeRule.onRoot().getUnclippedBoundsInRoot().let { it.right - it.left }
        // Pleine largeur, aux marges de 16 dp près (le texte fusionne avec le bouton).
        assertEquals((rootWidth - 32.dp).value, width.value, 1f)
        button.performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `on a short home new session is visible at once and the add button never shows`() {
        show(emptyList())

        composeRule.onNodeWithText(text(R.string.home_new_session)).assertIsDisplayed()
        addButton().assertDoesNotExist()
    }

    @Test
    fun `on a long home the add button hides when new session scrolls in and comes back when it leaves`() {
        show(LONG_HOME_PLANNED)
        addButton().assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.home_new_session)).performScrollTo()
        addButton().assertDoesNotExist()

        composeRule.onNodeWithText(text(R.string.home_title)).performScrollTo()
        addButton().assertIsDisplayed()
    }

    @Test
    fun `scrolled to the end, new session leaves only the 16 dp margin below it`() {
        show(LONG_HOME_PLANNED)

        // Jusqu'au bout du défilement (`performScrollTo` s'arrête au bord du bouton, sans la marge).
        repeat(5) { composeRule.onRoot().performTouchInput { swipeUp() } }

        val bottom = composeRule.onNodeWithText(text(R.string.home_new_session)).getUnclippedBoundsInRoot().bottom
        val rootBottom = composeRule.onRoot().getUnclippedBoundsInRoot().bottom
        assertEquals(16f, (rootBottom - bottom).value, 1f)
    }
}

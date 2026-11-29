package app.fuel.feature.home

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 033 : bouton flottant « + » de l'accueil et son menu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeAddButtonTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun show(onNewSession: () -> Unit = {}) {
        composeRule.setContent {
            FuelTheme { HomeScreen(onNewSession = onNewSession) }
        }
    }

    @Test
    fun `menu is built from a list holding a single session item`() {
        var opened = 0
        val items = homeAddItems { opened++ }

        assertEquals(listOf(R.string.home_add_session), items.map { it.labelRes })
        items.single().onClick()
        assertEquals(1, opened)
    }

    @Test
    fun `add button is labelled and at least 56 dp`() {
        show()

        composeRule.onNodeWithContentDescription(text(R.string.home_add))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(56.dp)
            .assertWidthIsAtLeast(56.dp)
        // Fermé au départ.
        composeRule.onNodeWithText(text(R.string.home_add_session)).assertDoesNotExist()
    }

    @Test
    fun `tapping add opens the menu with a 48 dp session item`() {
        show()

        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()

        composeRule.onNodeWithText(text(R.string.home_add_session))
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `session item opens the new session screen and closes the menu`() {
        var newSession = 0
        show(onNewSession = { newSession++ })

        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.onNodeWithText(text(R.string.home_add_session)).performClick()

        assertEquals(1, newSession)
        composeRule.onNodeWithText(text(R.string.home_add_session)).assertDoesNotExist()
    }

    @Test
    fun `system back closes the menu without navigating`() {
        var newSession = 0
        show(onNewSession = { newSession++ })

        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.onNodeWithText(text(R.string.home_add_session)).assertIsDisplayed()
        composeRule.runOnUiThread { popup().pressBack() }

        composeRule.onNodeWithText(text(R.string.home_add_session)).assertDoesNotExist()
        assertEquals(0, newSession)
    }

    @Test
    fun `tapping outside closes the menu without navigating`() {
        var newSession = 0
        show(onNewSession = { newSession++ })

        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.onNodeWithText(text(R.string.home_add_session)).assertIsDisplayed()
        composeRule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            val outside = MotionEvent.obtain(now, now, MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0)
            popup().dispatchTouchEvent(outside)
            outside.recycle()
        }

        composeRule.onNodeWithText(text(R.string.home_add_session)).assertDoesNotExist()
        assertEquals(0, newSession)
    }

    /** Fenêtre du menu ouvert (popup Compose). */
    private fun popup() = windowRootViews().single { it.javaClass.name.contains("Popup") }

    @Test
    fun `quick access new session button is still there`() {
        show()

        composeRule.onNodeWithText(text(R.string.home_new_session)).assertHasClickAction()
    }
}

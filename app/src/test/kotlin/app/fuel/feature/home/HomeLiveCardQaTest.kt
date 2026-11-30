package app.fuel.feature.home

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** QA du ticket 015 (Q-LS16) : carte « Séance en cours » et bouton « + » du ticket 033 sur le même accueil, 360 dp. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp")
class HomeLiveCardQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun DpRect.overlaps(other: DpRect) = Rect(left.value, top.value, right.value, bottom.value)
        .overlaps(Rect(other.left.value, other.top.value, other.right.value, other.bottom.value))

    @Test
    fun `live card and add button coexist, both usable, without overlapping`() {
        var opened: Long? = null
        var newSession = 0
        val session = LiveFixtures.session(id = 7, status = SessionStatus.PAUSED)
            .copy(originName = "Sortie très longue du dimanche avec les copains")
        composeRule.setContent {
            FuelTheme {
                // Ticket 038 : accueil plus haut que l'écran, sinon « Nouvelle séance » visible masque le « + ».
                HomeScreen(
                    onNewSession = { newSession++ },
                    planned = LONG_HOME_PLANNED,
                    active = session,
                    onOpenLive = { opened = it }
                )
            }
        }
        val card = composeRule.onNodeWithContentDescription(text(R.string.home_live_open_for, session.originName!!))
        val add = composeRule.onNodeWithContentDescription(text(R.string.home_add))
        card.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        add.assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        assertFalse(card.getBoundsInRoot().overlaps(add.getBoundsInRoot()))
        card.performClick()
        assertEquals(7L, opened)
        add.performClick()
        composeRule.onNodeWithText(text(R.string.home_add_session)).performClick()
        assertEquals(1, newSession)
    }
}

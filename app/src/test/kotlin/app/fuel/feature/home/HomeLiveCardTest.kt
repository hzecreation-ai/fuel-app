package app.fuel.feature.home

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 015 : la séance en cours en tête de l'accueil (emplacement prévu par le ticket 031, CA2). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeLiveCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Test
    fun `running session card opens the live screen`() {
        var opened: Long? = null
        val session = LiveFixtures.session(id = 42).copy(originName = "Sortie longue")
        composeRule.setContent {
            FuelTheme { HomeScreen(onNewSession = {}, active = session, onOpenLive = { opened = it }) }
        }
        composeRule.onNodeWithText(text(R.string.home_live_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_live_running, "Sortie longue")).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.home_live_open_for, "Sortie longue"))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(42L, opened)
    }

    @Test
    fun `paused session is labelled as paused`() {
        val session = LiveFixtures.session(status = SessionStatus.PAUSED).copy(originName = "Fractionné")
        composeRule.setContent { FuelTheme { HomeScreen(onNewSession = {}, active = session) } }
        composeRule.onNodeWithText(text(R.string.home_live_paused, "Fractionné")).assertExists()
    }

    @Test
    fun `no card without a session in progress`() {
        composeRule.setContent { FuelTheme { HomeScreen(onNewSession = {}) } }
        composeRule.onNodeWithText(text(R.string.home_live_title)).assertDoesNotExist()
    }
}

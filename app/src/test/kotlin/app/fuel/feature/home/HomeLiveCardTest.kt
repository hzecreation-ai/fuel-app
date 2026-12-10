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
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 015 : la séance en cours en tête de l'accueil. Ticket 063 (CA5) : bandeau ambre du bloc héros
 * « Séance en cours · 1:12 » + « Reprendre » (libellés renommés, description « Ouvrir la séance en cours : … » gardée).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeLiveCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    /** 1 h 12 après le départ (0 ms) d'une séance de [LiveFixtures]. */
    private val clock = Clock.fixed(Instant.ofEpochMilli(72 * 60_000L), ZoneId.of("Europe/Paris"))

    @Test
    fun `running session banner shows the elapsed time and resumes the live screen`() {
        var opened: Long? = null
        val session = LiveFixtures.session(id = 42).copy(originName = "Sortie longue")
        composeRule.setContent {
            FuelTheme { HomeScreen(active = session, onOpenLive = { opened = it }, clock = clock) }
        }
        composeRule.onNodeWithText(text(R.string.home_hero_live, "1:12")).assertExists()
        composeRule.onNodeWithText("Sortie longue").assertExists()
        composeRule.onNodeWithText(text(R.string.home_headline_now), substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.home_hero_resume)).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.home_live_open_for, "Sortie longue"))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(42L, opened)
    }

    @Test
    fun `paused session is labelled as paused, time without pauses`() {
        val session = LiveFixtures.session(status = SessionStatus.PAUSED, pausedAt = 60 * 60_000L)
            .copy(originName = "Fractionné")
        composeRule.setContent { FuelTheme { HomeScreen(active = session, clock = clock) } }
        composeRule.onNodeWithText(text(R.string.home_hero_live_paused, "1:00")).assertExists()
        composeRule.onNodeWithText(text(R.string.home_headline_paused), substring = true).assertExists()
    }

    @Test
    fun `no banner without a session in progress`() {
        composeRule.setContent { FuelTheme { HomeScreen(clock = clock) } }
        composeRule.onNodeWithText(text(R.string.home_hero_resume)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_headline_empty)).assertExists()
    }
}

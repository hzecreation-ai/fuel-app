package app.fuel.feature.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.testing.TestClocks
import app.fuel.ui.components.FloatingNavBar
import app.fuel.ui.components.FloatingNavTab
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 015 (Q-LS16) : carte « Séance en cours » et bouton « + » sur le même écran, 360 dp. Depuis le ticket
 * 062, le « + » est celui de la barre flottante, posée par-dessus l'accueil comme dans `MainScaffold`.
 */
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
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalBottomBarClearance provides FuelDimens.listEndClearance) {
                        HomeScreen(
                            planned = LONG_HOME_PLANNED,
                            active = session,
                            onOpenLive = { opened = it },
                            clock = TestClocks.fixed()
                        )
                    }
                    FloatingNavBar(
                        tabs = listOf(FloatingNavTab(text(R.string.tab_home), R.drawable.ic_tab_home, true) {}),
                        addDescription = text(R.string.home_add),
                        onAdd = { newSession++ },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = FuelDimens.floatingBarBottomOffset)
                    )
                }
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
        assertEquals(1, newSession)
    }
}

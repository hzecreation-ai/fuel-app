package app.fuel.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA du ticket 038 : « + » contextuel dans des situations non couvertes par les tests du développeur (accueil vide,
 * séance en cours, retour de navigation, rotation, menu ouvert pendant le défilement, rafraîchissement).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeAddButtonVisibilityQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun addButton() = composeRule.onNodeWithContentDescription(text(R.string.home_add))

    private fun newSession() = composeRule.onNodeWithText(text(R.string.home_new_session))

    private fun scrollToEnd() = repeat(5) { composeRule.onRoot().performTouchInput { swipeUp() } }

    @Test
    fun `empty home without any session shows new session and no add button`() {
        composeRule.setContent { FuelTheme { HomeScreen(onNewSession = {}) } }

        newSession().assertIsDisplayed()
        addButton().assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_planned_title)).assertDoesNotExist()
    }

    @Test
    fun `short home with a live session keeps the card on top and no add button`() {
        val session = LiveFixtures.session(id = 3, status = SessionStatus.RUNNING).copy(originName = "Sortie longue")
        composeRule.setContent { FuelTheme { HomeScreen(onNewSession = {}, active = session) } }

        val card = composeRule.onNodeWithContentDescription(text(R.string.home_live_open_for, session.originName!!))
        card.assertIsDisplayed()
        newSession().assertIsDisplayed()
        addButton().assertDoesNotExist()
    }

    @Test
    fun `long home with a live session keeps the card on top and shows the add button`() {
        val session = LiveFixtures.session(id = 3, status = SessionStatus.RUNNING).copy(originName = "Sortie longue")
        composeRule.setContent {
            FuelTheme { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED, active = session) }
        }

        val card = composeRule.onNodeWithContentDescription(text(R.string.home_live_open_for, session.originName!!))
        card.assertIsDisplayed()
        val cardTop = card.fetchSemanticsNode().positionInRoot.y
        val plannedTop = composeRule.onNodeWithText(text(R.string.home_planned_title)).fetchSemanticsNode()
            .positionInRoot.y
        assertTrue("carte $cardTop avant séances prévues $plannedTop", cardTop < plannedTop)
        addButton().assertIsDisplayed()

        scrollToEnd()
        addButton().assertDoesNotExist()
    }

    @Test
    fun `back to the home after navigating away restores the scroll and keeps the add button hidden`() {
        lateinit var nav: NavHostController
        composeRule.setContent {
            FuelTheme {
                nav = rememberNavController()
                NavHost(nav, startDestination = "home") {
                    composable("home") { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED) }
                    composable("other") { OtherScreen() }
                }
            }
        }
        addButton().assertIsDisplayed()
        scrollToEnd()
        addButton().assertDoesNotExist()

        composeRule.runOnIdle { nav.navigate("other") }
        composeRule.onNodeWithText("Autre écran").assertIsDisplayed()
        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()

        // Défilement restauré : « Nouvelle séance » est à l'écran, le « + » reste masqué.
        newSession().assertIsDisplayed()
        addButton().assertDoesNotExist()
        // Et il revient en remontant.
        repeat(5) { composeRule.onRoot().performTouchInput { swipeDown() } }
        addButton().assertIsDisplayed()
    }

    @Test
    fun `back to the home from the top shows the add button again`() {
        lateinit var nav: NavHostController
        composeRule.setContent {
            FuelTheme {
                nav = rememberNavController()
                NavHost(nav, startDestination = "home") {
                    composable("home") { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED) }
                    composable("other") { OtherScreen() }
                }
            }
        }
        composeRule.runOnIdle { nav.navigate("other") }
        composeRule.runOnIdle { nav.popBackStack() }
        composeRule.waitForIdle()

        addButton().assertIsDisplayed()
    }

    @Test
    fun `rotation at the bottom of the home keeps the add button hidden`() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED) } }
        scrollToEnd()
        addButton().assertDoesNotExist()

        tester.emulateSavedInstanceStateRestore()

        newSession().assertIsDisplayed()
        addButton().assertDoesNotExist()
    }

    @Test
    fun `menu opened then scrolling down to new session hides the add button and its menu`() {
        composeRule.setContent { FuelTheme { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED) } }
        addButton().performClick()
        composeRule.onNodeWithText(text(R.string.home_add_session)).assertIsDisplayed()

        newSession().performScrollTo()
        composeRule.waitForIdle()

        addButton().assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_add_session)).assertDoesNotExist()

        // En remontant, le « + » revient, menu fermé.
        composeRule.onNodeWithText(text(R.string.home_title)).performScrollTo()
        addButton().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.home_add_session)).assertDoesNotExist()
    }

    @Test
    fun `while refreshing the add button still follows new session visibility`() {
        val refreshing = UpcomingUi(available = true, connected = true, loaded = true, loading = true)
        composeRule.setContent {
            FuelTheme { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED, upcoming = refreshing) }
        }
        addButton().assertIsDisplayed()

        scrollToEnd()
        addButton().assertDoesNotExist()
    }

    @Test
    fun `intervals empty state has no new session link, the add button shows at the top of a long home`() {
        // Décision du porteur (30/11) : pas de lien « Nouvelle séance » dans l'encart Intervals.icu ; seul le bouton
        // de fin d'accueil existe et masque le « + ».
        val empty = UpcomingUi(available = true, connected = true, loaded = true)
        composeRule.setContent {
            FuelTheme { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED, upcoming = empty) }
        }

        composeRule.onNodeWithText(text(R.string.upcoming_empty)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.home_new_session)).assertCountEquals(1)
        addButton().assertIsDisplayed()

        scrollToEnd()
        addButton().assertDoesNotExist()
    }

    @Composable
    private fun OtherScreen() {
        androidx.compose.material3.Text("Autre écran")
    }
}

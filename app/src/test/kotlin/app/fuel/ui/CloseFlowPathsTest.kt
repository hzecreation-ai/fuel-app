package app.fuel.ui

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BUG-138 (QA, §68) : chemins de `closeFlow` non couverts par `CloseFlowTest`. Les onglets sont ouverts comme le fait
 * `openTab` de l'appli (`saveState` faux depuis l'accueil, vrai entre deux autres onglets ; retour à l'accueil par
 * `popBackStack(home, saveState = true)`), pour vérifier que la déduction de l'onglet d'origine tient sur les piles
 * réellement produites : onglet Réglages, séance en cours (accueil ou fiche de l'historique), onglet quitté puis
 * restauré, et après restauration de l'état (rotation, mort du processus).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloseFlowPathsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var nav: NavHostController

    private val graph: @androidx.compose.runtime.Composable () -> Unit = {
        nav = rememberNavController()
        NavHost(nav, startDestination = TopLevelDestination.HOME.route) {
            TopLevelDestination.entries.forEach { composable(it.route) {} }
            composable("home/new-session") {}
            composable("home/fueling") {}
            composable("home/schedule") {}
            composable("home/week") {}
            composable("history/record") {}
            composable("live") {}
        }
    }

    private fun showGraph() {
        composeRule.setContent { graph() }
        composeRule.waitForIdle()
    }

    private fun onUi(block: () -> Unit) = composeRule.runOnIdle(block)

    private fun stack(): List<String?> {
        var routes: List<String?> = emptyList()
        onUi { routes = nav.currentBackStack.value.drop(1).map { it.destination.route } }
        return routes
    }

    private fun open(vararg routes: String): NavBackStackEntry {
        lateinit var top: NavBackStackEntry
        onUi {
            routes.forEach { nav.navigate(it) }
            top = nav.currentBackStackEntry!!
        }
        return top
    }

    /** Copie fidèle de `openTab` (FuelApp.kt). */
    private fun openTab(destination: TopLevelDestination) = onUi {
        val home = TopLevelDestination.HOME.route
        val onHome = nav.currentBackStackEntry?.destination?.route == home
        if (destination == TopLevelDestination.HOME) {
            val popped = nav.popBackStack(home, inclusive = false, saveState = !onHome)
            if (!popped && !onHome) nav.navigate(home) { launchSingleTop = true }
        } else {
            nav.navigate(destination.route) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = !onHome }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    private fun close(entry: NavBackStackEntry): Boolean {
        var closed = false
        onUi { closed = nav.closeFlow(entry) }
        return closed
    }

    @Test
    fun `opened from the settings tab - close returns to the settings root (CA4)`() {
        showGraph()
        openTab(TopLevelDestination.SETTINGS)
        val schedule = open("home/new-session", "home/fueling", "home/schedule")

        assertTrue(close(schedule))
        assertEquals(listOf("home", "settings"), stack())
    }

    @Test
    fun `tab left for another tab then back - origin is still the visible tab`() {
        showGraph()
        openTab(TopLevelDestination.HISTORY)
        openTab(TopLevelDestination.PRODUCTS)
        openTab(TopLevelDestination.HISTORY)
        val fueling = open("home/new-session", "home/fueling")

        assertTrue(close(fueling))
        assertEquals(listOf("home", "history"), stack())
    }

    @Test
    fun `history then home then a flow from home - close returns to home, not history`() {
        showGraph()
        openTab(TopLevelDestination.HISTORY)
        openTab(TopLevelDestination.HOME)
        val schedule = open("home/fueling", "home/schedule")

        assertTrue(close(schedule))
        assertEquals(listOf("home"), stack())
    }

    @Test
    fun `week list then plan - close returns to the home root`() {
        showGraph()
        val fueling = open("home/week", "home/fueling")

        assertTrue(close(fueling))
        assertEquals(listOf("home"), stack())
    }

    @Test
    fun `schedule opened from the live session - close returns to home (the session keeps running)`() {
        showGraph()
        val schedule = open("live", "home/schedule")

        assertTrue(close(schedule))
        assertEquals(listOf("home"), stack())
    }

    @Test
    fun `live session opened from a history record - close returns to the history root`() {
        showGraph()
        openTab(TopLevelDestination.HISTORY)
        val schedule = open("history/record", "live", "home/schedule")

        assertTrue(close(schedule))
        assertEquals(listOf("home", "history"), stack())
    }

    @Test
    fun `state restored (rotation, process death) - close still finds the origin tab`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { graph() }
        composeRule.waitForIdle()
        openTab(TopLevelDestination.HISTORY)
        val before = open("home/new-session", "home/fueling", "home/schedule")

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        lateinit var restored: NavBackStackEntry
        onUi { restored = nav.currentBackStackEntry!! }

        assertEquals(before.id, restored.id)
        assertEquals(listOf("home", "history", "home/new-session", "home/fueling", "home/schedule"), stack())
        assertTrue(close(restored))
        assertEquals(listOf("home", "history"), stack())
    }
}

package app.fuel.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.fuel.ui.navigation.Routes
import app.fuel.ui.navigation.TopLevelDestination
import app.fuel.ui.navigation.closeFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BUG-138 : `closeFlow` ramène à la racine de l'onglet d'origine en vidant la pile du parcours (CA2), y compris depuis
 * un autre onglet que l'accueil (CA4), et ne fait rien si l'écran n'est plus celui du dessus (garde de BUG-055).
 * Graphe réduit aux routes réelles des onglets et du parcours.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloseFlowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var nav: NavHostController

    private fun showGraph() {
        composeRule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Routes.Home) {
                composable<Routes.Home> {}
                composable<Routes.History> {}
                composable<Routes.Products> {}
                composable<Routes.Settings> {}
                composable("home/new-session") {}
                composable("home/fueling") {}
                composable("home/schedule") {}
                composable("history/session") {}
            }
        }
        composeRule.waitForIdle()
    }

    private fun onUi(block: () -> Unit) = composeRule.runOnIdle(block)

    /** Routes de la pile, de bas en haut (sans le graphe). */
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

    /** Onglet ouvert comme par la barre flottante (`navigateToTab`). */
    private fun openTab(destination: TopLevelDestination) = onUi {
        nav.navigate(destination.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    @Test
    fun `home - plan, ravito, schedule then close - back to home alone (CA2)`() {
        showGraph()
        val schedule = open("home/fueling", "home/schedule")

        var closed = false
        onUi { closed = nav.closeFlow(schedule) }

        assertTrue(closed)
        assertEquals(listOf("home"), stack())
    }

    @Test
    fun `opened from history - close returns to the history root (CA4)`() {
        showGraph()
        openTab(TopLevelDestination.HISTORY)
        val schedule = open("home/new-session", "home/fueling", "home/schedule")

        var closed = false
        onUi { closed = nav.closeFlow(schedule) }

        assertTrue(closed)
        assertEquals(listOf("home", "history"), stack())
    }

    @Test
    fun `screen no longer on top - nothing is popped`() {
        showGraph()
        val fueling = open("home/fueling")
        open("home/schedule")

        var closed = true
        onUi { closed = nav.closeFlow(fueling) }

        assertFalse(closed)
        assertEquals(listOf("home", "home/fueling", "home/schedule"), stack())
    }

    @Test
    fun `second tap after closing - nothing more is popped`() {
        showGraph()
        openTab(TopLevelDestination.HISTORY)
        val schedule = open("home/fueling", "home/schedule")
        onUi { nav.closeFlow(schedule) }

        var closed = true
        onUi { closed = nav.closeFlow(schedule) }

        assertFalse(closed)
        assertEquals(listOf("home", "history"), stack())
    }
}

package app.fuel.ui

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.fuel.ui.navigation.popIfCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BUG-055, piste C : l'éditeur de produit ne se ferme (`popIfCurrent`) que s'il est encore l'écran affiché. Un
 * enregistrement fini après un changement d'onglet ne dépile pas l'écran arrivé par-dessus.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PopIfCurrentTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var nav: NavHostController

    private fun showGraph() {
        composeRule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = "home") {
                composable("home") {}
                composable("editor") {}
                composable("other") {}
            }
        }
        composeRule.waitForIdle()
    }

    private fun onUi(block: () -> Unit) {
        composeRule.runOnIdle(block)
    }

    private fun currentRoute(): String? {
        var route: String? = null
        onUi { route = nav.currentBackStackEntry?.destination?.route }
        return route
    }

    private fun openEditor(): NavBackStackEntry {
        lateinit var editor: NavBackStackEntry
        onUi {
            nav.navigate("editor")
            editor = nav.currentBackStackEntry!!
        }
        return editor
    }

    @Test
    fun `editor still on top - it is closed`() {
        showGraph()
        val editor = openEditor()

        var popped = false
        onUi { popped = nav.popIfCurrent(editor) }

        assertTrue(popped)
        assertEquals("home", currentRoute())
    }

    @Test
    fun `another screen on top of the editor - nothing is popped`() {
        showGraph()
        val editor = openEditor()
        onUi { nav.navigate("other") }

        var popped = true
        onUi { popped = nav.popIfCurrent(editor) }

        assertFalse(popped)
        assertEquals("other", currentRoute())
    }

    @Test
    fun `editor left for the home root - home is not popped`() {
        showGraph()
        val editor = openEditor()
        onUi { nav.popBackStack("home", inclusive = false, saveState = true) }

        var popped = true
        onUi { popped = nav.popIfCurrent(editor) }

        assertFalse(popped)
        assertEquals("home", currentRoute())
    }
}

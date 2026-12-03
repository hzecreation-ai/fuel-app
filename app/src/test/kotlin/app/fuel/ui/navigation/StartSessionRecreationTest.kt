package app.fuel.ui.navigation

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.fuel.R
import app.fuel.reminders.StartResult
import app.fuel.testing.StrictFuelApplication
import app.fuel.testing.awaitCondition
import app.fuel.testing.awaitOnMainLooper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Ticket 092, CA3 : la navigation qui suit le démarrage d'une séance passe par un événement du ViewModel de démarrage
 * (portée de l'activité), lu par la coque affichée. Si l'activité est recréée (rotation, thème) pendant le démarrage,
 * c'est la **nouvelle** coque qui ouvre la séance en cours ; avant le ticket, la navigation visait le `NavController`
 * de l'activité détruite et l'écran restait sur place.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartSessionRecreationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as StrictFuelApplication

    /** `NavController` de chaque coque composée, dans l'ordre (un par instance de l'activité). */
    private val navs = mutableListOf<NavHostController>()

    /** Démarrage retenu jusqu'à ce que le test le libère. */
    private val result = CompletableDeferred<StartResult>()

    @Before
    fun setUp() {
        // Autorisation des notifications déjà accordée : le démarrage part directement.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Coque minimale : ViewModel de démarrage de l'activité, lecture de ses événements, accueil et séance en cours. */
    @Composable
    private fun Shell() {
        val starter = viewModel { StartSessionViewModel(app.container.appScope) { result.await() } }
        val nav = rememberNavController()
        if (navs.lastOrNull() !== nav) navs += nav
        StartSessionEvents(starter, nav)
        NavHost(nav, startDestination = Routes.Home) {
            composable<Routes.Home> {
                val start = rememberStartSession(starter)
                Button(onClick = { start(SESSION_ID) }) { Text("go") }
            }
            composable<Routes.Live> { entry -> Text("live ${entry.toRoute<Routes.Live>().sessionId}") }
        }
    }

    /** Recrée l'activité ; [meanwhile] s'exécute quand l'ancienne coque n'existe plus et que la nouvelle n'est pas composée. */
    private fun recreate(meanwhile: () -> Unit = {}) {
        composeRule.activityRule.scenario.recreate()
        meanwhile()
        // La nouvelle activité n'a pas de contenu : on lui redonne la même coque (état restauré par `rememberSaveable`).
        composeRule.runOnUiThread { composeRule.activity.setContent { Shell() } }
        composeRule.waitForIdle()
    }

    @Test
    fun `activity recreated while starting - the new shell opens the live session`() {
        composeRule.setContent { Shell() }
        composeRule.onNodeWithText("go").performClick()

        recreate()
        result.complete(StartResult.Started)

        composeRule.awaitOnMainLooper { navs.last().currentDestination?.hasRoute<Routes.Live>() == true }
        assertEquals(2, navs.size)
        assertNotSame(navs.first(), navs.last())
        composeRule.onNodeWithText("live $SESSION_ID").assertExists()
        // Retour : l'accueil, sous la séance en cours (popUpTo de l'accueil, comme avant le ticket).
        assertEquals(listOf(Routes.Home::class, Routes.Live::class), stackOf(navs.last()))
    }

    @Test
    fun `start finished while no shell is displayed - the event waits for the new shell`() {
        composeRule.setContent { Shell() }
        composeRule.onNodeWithText("go").performClick()

        recreate(meanwhile = {
            result.complete(StartResult.Started)
            // Démarrage terminé : son issue est dans le canal du ViewModel avant que la nouvelle coque ne soit composée.
            awaitCondition("démarrage terminé") { app.container.appScope.coroutineContext[Job]!!.children.none() }
        })

        composeRule.awaitOnMainLooper { navs.last().currentDestination?.hasRoute<Routes.Live>() == true }
        assertEquals(listOf(Routes.Home::class, Routes.Live::class), stackOf(navs.last()))
    }

    @Test
    fun `other session already running, activity recreated - message then that session opens`() {
        composeRule.setContent { Shell() }
        composeRule.onNodeWithText("go").performClick()

        recreate()
        result.complete(StartResult.OtherActive(OTHER_ID))

        composeRule.awaitOnMainLooper { navs.last().currentDestination?.hasRoute<Routes.Live>() == true }
        composeRule.onNodeWithText("live $OTHER_ID").assertExists()
        assertTrue(ShadowToast.showedToast(app.getString(R.string.live_start_other)))
    }

    @Test
    fun `the event is consumed once - a second recreation does not reopen the live session`() {
        composeRule.setContent { Shell() }
        composeRule.onNodeWithText("go").performClick()
        result.complete(StartResult.Started)
        composeRule.awaitOnMainLooper { navs.last().currentDestination?.hasRoute<Routes.Live>() == true }

        composeRule.runOnUiThread { navs.last().popBackStack() }
        recreate()

        assertEquals(listOf(Routes.Home::class), stackOf(navs.last()))
        composeRule.onNodeWithText("go").assertExists()
    }

    /** Classes des routes de la pile de [nav], de bas en haut (sans le graphe). */
    private fun stackOf(nav: NavHostController): List<Any> {
        var classes: List<Any> = emptyList()
        composeRule.runOnIdle {
            classes = nav.currentBackStack.value.drop(1).map { entry ->
                listOf(Routes.Home::class, Routes.Live::class).first { entry.destination.hasRoute(it) }
            }
        }
        return classes
    }

    private companion object {
        const val SESSION_ID = 7L
        const val OTHER_ID = 9L
    }
}

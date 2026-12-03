package app.fuel.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.fuel.reminders.StartResult
import app.fuel.testing.awaitOnMainLooper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA BUG-184 (§96) : la coque lit les issues des démarrages dans un `StateFlow<List<…>>` acquitté.
 * - Deux événements distincts arrivés pendant le traitement du premier : tous traités, rien ne reste en attente.
 * - BUG-192 : un événement **égal** au précédent, arrivé pendant son traitement, n'est pas traité (`StateFlow` ne
 *   réémet pas une liste égale à la dernière lue par le collecteur) et reste en attente jusqu'à l'événement suivant
 *   ou la prochaine recréation. Cas réel : deux échecs (« Failed ») de suite, le second arrivé pendant le premier.
 * Le démarrage est rendu synchrone (`Dispatchers.Unconfined`) et le second est libéré pendant la navigation du premier
 * (écouteur du `NavController`, appelé dans `navigate`, avant l'acquittement) : l'enchaînement est déterministe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartSessionBug184QaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val first = CompletableDeferred<StartResult>()
    private val second = CompletableDeferred<StartResult>()
    private lateinit var nav: NavHostController

    @After
    fun tearDown() {
        scope.cancel()
    }

    /** Coque minimale (ordre de la vraie coque : `NavHost` puis lecture des événements). */
    private fun shell(vm: StartSessionViewModel) {
        composeRule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = Routes.Home) {
                composable<Routes.Home> { Text("home") }
                composable<Routes.Live> { Text("live") }
            }
            StartSessionEvents(vm, nav)
        }
        composeRule.waitForIdle()
    }

    /** Lance deux démarrages en attente ; le second se termine avec [secondResult] pendant la 1re navigation. */
    private fun twoStarts(secondResult: StartResult): StartSessionViewModel {
        var calls = 0
        val vm = StartSessionViewModel(scope) { if (calls++ == 0) first.await() else second.await() }
        shell(vm)
        composeRule.runOnIdle {
            nav.addOnDestinationChangedListener { _, destination, _ ->
                if (destination.hasRoute<Routes.Live>()) second.complete(secondResult)
            }
            vm.start(1L, openOnStarted = true)
            vm.start(1L, openOnStarted = true)
            first.complete(StartResult.Started)
        }
        return vm
    }

    @Test
    fun `a different event arriving while the first is handled is handled too`() {
        val vm = twoStarts(StartResult.OtherActive(2L))

        composeRule.awaitOnMainLooper { vm.events.value.isEmpty() }
        composeRule.runOnIdle {
            assertEquals(2L, nav.currentBackStackEntry?.toRoute<Routes.Live>()?.sessionId)
        }
    }

    @Test
    @Ignore("BUG-192 : un événement égal au précédent, arrivé pendant son traitement, reste en attente")
    fun `an equal event arriving while the first is handled is handled too`() {
        val vm = twoStarts(StartResult.Started)

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals("événement resté en attente", emptyList<StartSessionEvent>(), vm.events.value)
        }
    }
}

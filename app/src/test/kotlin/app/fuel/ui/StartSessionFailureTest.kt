package app.fuel.ui

import android.Manifest
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.reminders.StartResult
import app.fuel.testing.LiveFixtures
import app.fuel.testing.StrictFuelApplication
import app.fuel.testing.awaitOnMainLooper
import app.fuel.ui.navigation.StartSessionEvents
import app.fuel.ui.navigation.StartSessionViewModel
import app.fuel.ui.navigation.rememberStartSession
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
 * Ticket 044, CA8 (ADR 007, `try/catch` ciblé) : si le démarrage d'une séance échoue, l'appli affiche
 * « live_start_failed », ne navigue pas, ne plante pas, et la séance reste « prévue ». Une `Error` remonte au
 * gestionnaire commun sous le nom `start-session`, toujours sans plantage ni navigation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartSessionFailureTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val app get() = RuntimeEnvironment.getApplication() as StrictFuelApplication
    private val sessions get() = app.container.data.sessionRepository
    private lateinit var nav: NavHostController

    private fun text(id: Int) = app.getString(id)

    @Before
    fun setUp() {
        // Autorisation des notifications déjà accordée : le démarrage part directement.
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun planned(): Long = runBlocking {
        sessions.create(LiveFixtures.plannedEntity(), intakes = LiveFixtures.plannedIntakes(2))
    }

    /**
     * Écran minimal : un bouton « go » qui lance le démarrage réel de l'appli avec [startSession] (ViewModel de
     * démarrage et lecture de ses événements par la coque, ticket 092).
     */
    private fun showStartButton(sessionId: Long, startSession: suspend (Long) -> StartResult) {
        composeRule.setContent {
            nav = rememberNavController()
            val starter = viewModel { StartSessionViewModel(app.container.appScope, startSession) }
            StartSessionEvents(starter, nav)
            NavHost(nav, startDestination = HOME) {
                composable(HOME) {
                    val start = rememberStartSession(starter)
                    Button(onClick = { start(sessionId) }) { Text("go") }
                }
            }
        }
    }

    @Test
    fun `start failure - message, no navigation, no crash, the session stays planned`() {
        val id = planned()
        showStartButton(id) { throw IllegalStateException("base verrouillée") }

        composeRule.onNodeWithText("go").performClick()

        composeRule.awaitOnMainLooper { ShadowToast.showedToast(text(R.string.live_start_failed)) }
        assertEquals(HOME, nav.currentDestination?.route)
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
        // Échec attendu et traité sur place : ce n'est pas une erreur de fond.
        assertEquals(0, app.backgroundErrors.size())
    }

    @Test
    fun `start Error - reported as start-session, no navigation, no crash`() {
        val id = planned()
        showStartButton(id) { throw AssertionError("panne grave") }

        composeRule.onNodeWithText("go").performClick()

        composeRule.awaitOnMainLooper { app.backgroundErrors.size() == 1 }
        val (name, error) = app.backgroundErrors.drain().single()
        assertEquals("start-session", name)
        assertTrue(error is AssertionError)
        assertEquals(HOME, nav.currentDestination?.route)
        assertEquals(SessionStatus.PLANNED, runBlocking { sessions.get(id)!!.status })
    }

    private companion object {
        const val HOME = "home"
    }
}

package app.fuel.navigation

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.ViewModelProvider
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.awaitOnMainLooper
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowToast

/**
 * QA BUG-184 (§96), sur la **vraie** coque (`MainScaffold`, démarrage réel) : rien de visible ne change.
 * - Démarrage « comme les horaires » : séance en cours ouverte, accueil dessous ; retour ⇒ accueil ; une recréation
 *   ensuite ne rouvre pas la séance (événement acquitté, pas de rejeu).
 * - Deux échecs l'un après l'autre : deux messages, aucun de plus après une recréation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class StartSessionShellBug184QaTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun planned(): Long = runBlocking {
        val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        val now = app.container.useClock().millis()
        app.container.data.sessionRepository.create(
            LiveFixtures.plannedEntity().copy(plannedStartAt = now + 60_000),
            items = listOf(PlannedItem(gel, 4.0)),
            intakes = LiveFixtures.plannedIntakes(4)
        )
    }

    private fun starter() = ViewModelProvider(
        composeRule.activity,
        startSessionViewModelFactory(app.container)
    )[StartSessionViewModel::class.java]

    private fun recreate() {
        composeRule.activityRule.scenario.recreate()
        composeRule.runOnUiThread { composeRule.activity.setContent { FuelTheme { MainScaffold() } } }
        composeRule.waitForIdle()
    }

    private fun count(id: Int) = composeRule.onAllNodesWithText(app.getString(id)).fetchSemanticsNodes().size

    @Test
    fun `start opens the live session over home, back returns home, no reopening after recreation`() {
        val id = planned()
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.waitForIdle()

        composeRule.runOnUiThread { starter().start(id, openOnStarted = true) }
        composeRule.waitFor {
            runBlocking { app.container.data.sessionRepository.get(id)!!.status } ==
                SessionStatus.RUNNING
        }
        composeRule.waitForText(app.getString(R.string.live_status_running))
        assertEquals(emptyList<StartSessionEvent>(), starter().events.value)
        assertEquals(0, ShadowToast.shownToastCount())

        // popUpTo(Home) : l'accueil est juste dessous.
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForText(app.getString(R.string.home_hero_resume))

        recreate()
        composeRule.waitForText(app.getString(R.string.home_hero_resume))
        assertEquals(0, count(R.string.live_status_running))
    }

    @Test
    fun `two failures one after the other - two messages, none replayed after recreation`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.waitForIdle()

        composeRule.runOnUiThread { starter().start(424_242L, openOnStarted = true) }
        composeRule.awaitOnMainLooper { ShadowToast.shownToastCount() == 1 }
        composeRule.runOnUiThread { starter().start(424_243L, openOnStarted = true) }
        composeRule.awaitOnMainLooper { ShadowToast.shownToastCount() == 2 }
        assertEquals(app.getString(R.string.live_start_failed), ShadowToast.getTextOfLatestToast())

        recreate()
        assertEquals(2, ShadowToast.shownToastCount())
        assertEquals(emptyList<StartSessionEvent>(), starter().events.value)
    }
}

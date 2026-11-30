package app.fuel.feature.home

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.testing.LiveFixtures
import app.fuel.ui.MainScaffold
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
 * QA du ticket 040, de bout en bout (appli réelle, `MainScaffold`, Robolectric) : ▶ sur la carte, autorisation des
 * notifications refusée (Android 13+), double appui rapide, retour à l'accueil (▶ disparu, carte « en cours » en tête).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeStartFlowQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val playButton = hasContentDescription(text(R.string.schedule_start) + " :", substring = true)

    /** Séance prévue dans une minute, plan de 4 gels, sans horaires enregistrés. */
    private fun plannedWithPlan(): Long = runBlocking {
        val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        sessions.create(
            LiveFixtures.plannedEntity().copy(plannedStartAt = System.currentTimeMillis() + 60_000),
            items = listOf(PlannedItem(gel, 4.0))
        )
    }

    private fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(timeoutMillis = 10_000, condition)

    private fun waitForText(value: String) =
        waitUntil { composeRule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }

    private fun status(id: Long) = runBlocking { sessions.get(id)!!.status }

    private fun showHome() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        composeRule.setContent { FuelTheme { MainScaffold() } }
        waitUntil { composeRule.onAllNodes(playButton).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `notifications refused - session started anyway, then home without play and with the live card`() {
        val id = plannedWithPlan()
        showHome()

        composeRule.onNode(playButton).performClick()
        composeRule.waitForIdle()
        // Android 13+ : autorisation demandée au moment du démarrage (ticket 015), puis refusée.
        val request = shadowOf(composeRule.activity).lastRequestedPermission
        assertNotNull("autorisation des notifications non demandée", request)
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in request.requestedPermissions)
        @Suppress("DEPRECATION")
        composeRule.activity.onRequestPermissionsResult(
            request.requestCode,
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            intArrayOf(PackageManager.PERMISSION_DENIED)
        )

        waitUntil { status(id) == SessionStatus.RUNNING }
        waitForText(text(R.string.live_status_running))
        assertTrue(runBlocking { sessions.getDetails(id)!!.intakes }.isNotEmpty())

        // Retour (l'écran Séance en cours est ouvert au-dessus de l'accueil).
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForText(text(R.string.home_live_title))
        composeRule.onAllNodes(playButton).fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }

    @Test
    fun `fast double tap on play - a single running session with its intakes, no error message`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val id = plannedWithPlan()
        showHome()

        // Deux appuis dans le même geste (60 ms d'écart), avant que l'écran ne change.
        composeRule.onNode(playButton).performTouchInput {
            click(center)
            advanceEventTime(60)
            click(center)
        }

        waitUntil { status(id) == SessionStatus.RUNNING }
        waitForText(text(R.string.live_status_running))
        composeRule.waitForIdle()
        assertEquals(4, runBlocking { sessions.getDetails(id)!!.intakes }.size)
        assertEquals(id, runBlocking { sessions.activeSession() }!!.id)
        // Pas de « Cette séance ne peut pas être démarrée. » ni de « autre séance en cours » (même séance).
        assertEquals(null, ShadowToast.getTextOfLatestToast())
    }
}

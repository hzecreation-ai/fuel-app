package app.fuel.feature.home

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * Ticket 040, de bout en bout (appli réelle, `MainScaffold`, Robolectric). Décision du porteur du 30/11 : ▶ ouvre
 * l'écran Séance en cours en mode « prête » sans rien démarrer ; « Démarrer » y lance le démarrage habituel
 * (autorisation des notifications, rappels) et l'écran passe en mode « en cours ». Cas : retour sans démarrer,
 * autorisation refusée, double appui sur « Démarrer », autre séance déjà en cours.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class HomeStartFlowQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val playButton = hasContentDescription(text(R.string.schedule_start) + " :", substring = true)
    private val startButton = hasText(text(R.string.live_start))

    /** Séance prévue dans une minute, plan de 4 gels et 4 prises enregistrées (▶ seulement si plan et horaires). */
    private fun plannedWithSchedule(): Long = runBlocking {
        val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        sessions.create(
            LiveFixtures.plannedEntity().copy(plannedStartAt = System.currentTimeMillis() + 60_000),
            items = listOf(PlannedItem(gel, 4.0)),
            intakes = LiveFixtures.plannedIntakes(4)
        )
    }

    private fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(timeoutMillis = 10_000, condition)

    /** Attend [condition] en laissant tourner le fil principal entre deux essais (travail posté d'un autre fil). */
    private fun awaitOnMainLooper(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            composeRule.waitForIdle()
            if (condition()) return
            check(System.currentTimeMillis() < deadline) { "condition non remplie après 10 s" }
            Thread.sleep(20)
        }
    }

    private fun waitForText(value: String) =
        waitUntil { composeRule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }

    private fun status(id: Long) = runBlocking { sessions.get(id)!!.status }

    private fun showHome() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        composeRule.setContent { FuelTheme { MainScaffold() } }
        waitUntil { composeRule.onAllNodes(playButton).fetchSemanticsNodes().isNotEmpty() }
    }

    /** ▶ de la carte ⇒ écran en mode « prête ». */
    private fun openReady() {
        // Ticket 082 : la séance du bloc héros est aussi dans la liste du jour ; le « Démarrer » du héros vient d'abord.
        composeRule.onAllNodes(playButton).onFirst().performClick()
        waitForText(text(R.string.live_status_ready))
    }

    private fun back() = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun `play opens the ready screen without starting, back returns home with nothing started`() {
        val id = plannedWithSchedule()
        showHome()

        openReady()

        composeRule.onNode(startButton).assertExists()
        assertEquals(SessionStatus.PLANNED, status(id))
        assertEquals(null, runBlocking { sessions.activeSession() })
        assertEquals(0, composeRule.onAllNodesWithText(text(R.string.live_taken)).fetchSemanticsNodes().size)

        back()
        waitUntil { composeRule.onAllNodes(playButton).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(SessionStatus.PLANNED, status(id))
        assertEquals(0, composeRule.onAllNodesWithText(text(R.string.home_hero_resume)).fetchSemanticsNodes().size)
    }

    @Test
    fun `start with notifications refused - started anyway, same screen in running mode, then home with live card`() {
        val id = plannedWithSchedule()
        showHome()
        openReady()

        composeRule.onNode(startButton).performScrollTo().performClick()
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
        assertEquals(0, composeRule.onAllNodes(startButton).fetchSemanticsNodes().size)
        assertEquals(4, runBlocking { sessions.getDetails(id)!!.intakes }.size)

        // Retour : accueil, avec le bandeau « Séance en cours » (« Reprendre », ticket 063) et sans ▶.
        back()
        waitForText(text(R.string.home_hero_resume))
        assertEquals(0, composeRule.onAllNodes(playButton).fetchSemanticsNodes().size)
    }

    @Test
    fun `fast double tap on start - a single running session with its intakes, no error message`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val id = plannedWithSchedule()
        showHome()
        openReady()
        val before = runBlocking { sessions.getDetails(id)!!.intakes }.map { it.id }

        // Deux appuis dans le même geste (60 ms d'écart), avant que l'écran ne change.
        composeRule.onNode(startButton).performScrollTo().performTouchInput {
            click(center)
            advanceEventTime(60)
            click(center)
        }

        waitUntil { status(id) == SessionStatus.RUNNING }
        waitForText(text(R.string.live_status_running))
        composeRule.waitForIdle()
        // BUG-052 : prises inchangées (les rappels programmés portent leurs identifiants).
        assertEquals(before, runBlocking { sessions.getDetails(id)!!.intakes }.map { it.id })
        assertEquals(id, runBlocking { sessions.activeSession() }!!.id)
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test
    fun `another session already running - message and the running session opened, nothing started (CA4)`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val running = plannedWithSchedule()
        val other = plannedWithSchedule()
        runBlocking { app.container.liveSession.start(running) }
        showHome()
        // Séance en cours en tête, la carte prévue garde ▶.
        openReady()

        composeRule.onNode(startButton).performScrollTo().performClick()

        // Message posté sur le fil principal depuis la portée de l'appli : le looper doit tourner pour l'afficher.
        awaitOnMainLooper { ShadowToast.showedToast(text(R.string.live_start_other)) }
        waitForText(text(R.string.live_status_running))
        assertEquals(SessionStatus.PLANNED, status(other))
        assertEquals(running, runBlocking { sessions.activeSession() }!!.id)
    }
}

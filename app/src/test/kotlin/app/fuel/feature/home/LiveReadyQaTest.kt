package app.fuel.feature.home

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlannedItem
import app.fuel.navigation.MainScaffold
import app.fuel.testing.LiveFixtures
import app.fuel.testing.RealAppRule
import app.fuel.testing.useClock
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Ticket 040, QA du mode « prête » (révision du 30/11) de bout en bout (`MainScaffold`, Robolectric) : rotation et
 * mort du processus sur l'écran prêt (rien ne démarre, l'écran reste prêt), aucun rappel ni notification ni service
 * tant que « Démarrer » n'est pas appuyé, horaires modifiés entre l'accueil et « Démarrer » (les nouveaux sont
 * affichés et utilisés).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class LiveReadyQaTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val sessions get() = app.container.data.sessionRepository

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val playButton = hasContentDescription(text(R.string.home_start_for, ""), substring = true)
    private val startButton = hasText(text(R.string.live_start))

    private val alarms
        get() = shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).scheduledAlarms
    private val notifications
        get() = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications

    private fun plannedWithSchedule(): Long = runBlocking {
        val gel = app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        // Ticket 090 : horloge de l'appli fixée à midi du jour, séance une minute après.
        val now = app.container.useClock().millis()
        sessions.create(
            LiveFixtures.plannedEntity().copy(plannedStartAt = now + 60_000),
            items = listOf(PlannedItem(gel, 4.0)),
            intakes = LiveFixtures.plannedIntakes(4)
        )
    }

    private fun status(id: Long) = runBlocking { sessions.get(id)!!.status }

    private fun openReady() {
        composeRule.waitFor { composeRule.onAllNodes(playButton).fetchSemanticsNodes().isNotEmpty() }
        // Ticket 082 : la séance du bloc héros est aussi dans la liste du jour ; le « Démarrer » du héros vient d'abord.
        composeRule.onAllNodes(playButton).onFirst().performClick()
        composeRule.waitForText(text(R.string.live_status_ready))
    }

    private fun pressStart(id: Long) {
        composeRule.onNode(startButton).performScrollTo().performClick()
        composeRule.waitFor { status(id) == SessionStatus.RUNNING }
        composeRule.waitForText(text(R.string.live_status_running))
        // BUG-064 : `RUNNING` est écrit avant `scheduleUpcoming` puis `publish` → `syncService`. On attend la fin
        // du démarrage (service demandé) : sinon ce dernier appel, encore en cours dans `appScope`, tombe dans le
        // test suivant et y fait croire à un service lancé avant « Démarrer ».
        composeRule.waitFor { shadowOf(app).peekNextStartedService() != null }
    }

    private fun assertNothingStarted(id: Long) {
        assertEquals(SessionStatus.PLANNED, status(id))
        assertNull(runBlocking { sessions.activeSession() })
        assertTrue("alarmes programmées avant « Démarrer » : $alarms", alarms.isEmpty())
        assertTrue("notifications avant « Démarrer » : $notifications", notifications.isEmpty())
        assertNull("service lancé avant « Démarrer »", shadowOf(app).peekNextStartedService())
    }

    @Test
    fun `ready screen - no alarm, notification or service until start, then reminders scheduled`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val id = plannedWithSchedule()
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openReady()
        // L'écran prêt reste affiché quelques tics de chrono.
        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.waitForIdle()

        assertNothingStarted(id)

        pressStart(id)
        // Statut `RUNNING` écrit avant la programmation des rappels (`LiveSessionController.start`) : on attend.
        composeRule.waitFor { alarms.isNotEmpty() }
    }

    @Test
    fun `rotation on the ready screen - still ready, nothing started, start still works`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val id = plannedWithSchedule()
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { MainScaffold() } }
        openReady()

        // Changement de configuration : composition recréée depuis l'état sauvegardé, ViewModels conservés.
        tester.emulateSavedInstanceStateRestore()

        composeRule.waitForText(text(R.string.live_status_ready))
        composeRule.onNode(startButton).assertExists()
        assertNothingStarted(id)
        pressStart(id)
    }

    @Test
    fun `process death on the ready screen - restored on the ready screen, nothing started, start still works`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val id = plannedWithSchedule()
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { MainScaffold() } }
        openReady()

        // Mort du processus : ViewModels perdus (magasin vidé), pile de navigation restaurée depuis l'état sauvegardé,
        // la base garde la séance `PLANNED`.
        composeRule.runOnUiThread { composeRule.activity.viewModelStore.clear() }
        tester.emulateSavedInstanceStateRestore()

        composeRule.waitForText(text(R.string.live_status_ready))
        composeRule.onNode(startButton).assertExists()
        assertNothingStarted(id)
        pressStart(id)
        assertEquals(id, runBlocking { sessions.activeSession() }!!.id)
    }

    @Test
    fun `intake times changed between home and start - ready screen updated, the new ones are used`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val id = plannedWithSchedule()
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openReady()
        composeRule.waitForText("20:00")

        // Horaires réenregistrés (écran Horaires ouvert par « Prises ») : 3 prises toutes les 30 min.
        val gel = runBlocking {
            app.container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        }
        val saved = runBlocking {
            sessions.replaceSchedule(
                id,
                listOf(PlannedItem(gel, 3.0)),
                LiveFixtures.plannedIntakes(3, everyMin = 30),
                30
            )
        }
        assertTrue(saved)
        composeRule.waitForText("30:00")
        assertNothingStarted(id)
        val newIntakes = runBlocking { sessions.getDetails(id)!!.orderedIntakes() }

        pressStart(id)

        val running = runBlocking { sessions.getDetails(id)!!.orderedIntakes() }
        assertEquals(newIntakes.map { it.id }, running.map { it.id })
        assertEquals(listOf(30, 60, 90).map { it * 60 }, running.map { it.plannedOffsetSec })
        assertEquals(30, runBlocking { sessions.get(id)!!.intakeIntervalMin })
        composeRule.waitFor { alarms.isNotEmpty() }
    }
}

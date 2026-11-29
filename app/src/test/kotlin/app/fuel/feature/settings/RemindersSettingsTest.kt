package app.fuel.feature.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 015 : écran « Rappels & batterie » (diagnostic, liens système, test) et aide montre / compteur. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp")
class RemindersSettingsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val allGood = ReminderDiagnostics(
        notifications = true,
        exactAlarms = true,
        batteryUnrestricted = true,
        samsung = true
    )

    @Test
    fun `degraded mode is reported when exact alarms or notifications are refused`() {
        assertFalse(allGood.degraded)
        assertTrue(allGood.copy(exactAlarms = false).degraded)
        assertTrue(allGood.copy(notifications = false).degraded)
        // La batterie optimisée reste signalée, sans « fiabilité réduite » (non mesurable avant l'essai S25).
        assertFalse(allGood.copy(batteryUnrestricted = false).degraded)
    }

    @Test
    fun `each refused permission has a fix link, the test button schedules a reminder`() {
        var exact = 0
        var battery = 0
        var tests = 0
        composeRule.setContent {
            FuelTheme {
                RemindersSettingsContent(
                    diagnostics = allGood.copy(exactAlarms = false, batteryUnrestricted = false),
                    testMessage = "Rappel de test prévu à 10:01.",
                    actions = RemindersSettingsActions(
                        onFixExactAlarms = { exact++ },
                        onFixBattery = { battery++ },
                        onTest = { tests++ }
                    )
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.reminders_status_degraded)).assertExists()
        composeRule.onNodeWithText(text(R.string.reminders_exact_ko)).assertExists()
        composeRule.onNodeWithText(text(R.string.reminders_notifications_ok)).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.reminders_fix_for, text(R.string.reminders_perm_exact)))
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithContentDescription(
            text(R.string.reminders_fix_for, text(R.string.reminders_perm_battery))
        ).performClick()
        // Notifications autorisées : pas de lien « Régler ».
        composeRule.onNodeWithContentDescription(
            text(R.string.reminders_fix_for, text(R.string.reminders_perm_notifications))
        ).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.reminders_samsung_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.reminders_test_button)).performScrollTo().performClick()
        composeRule.onNodeWithText("Rappel de test prévu à 10:01.").assertExists()
        assertEquals(listOf(1, 1, 1), listOf(exact, battery, tests))
    }

    @Test
    fun `watch help gives generic Garmin Connect steps and opens the notification settings`() {
        var opened = 0
        composeRule.setContent { FuelTheme { WatchHelpScreen(onBack = {}, onOpenNotificationSettings = { opened++ }) } }
        composeRule.onNodeWithText(text(R.string.watch_garmin_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.watch_garmin_step3)).assertExists()
        composeRule.onNodeWithText(text(R.string.watch_open_notifications)).performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun `settings list the reminders and watch help entries`() {
        var reminders = 0
        var watch = 0
        composeRule.setContent {
            FuelTheme {
                SettingsScreen(
                    onOpenProfile = {},
                    onOpenAbout = {},
                    onOpenReminders = { reminders++ },
                    onOpenWatchHelp = { watch++ }
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.settings_reminders)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_watch_help)).performClick()
        assertEquals(1, reminders)
        assertEquals(1, watch)
    }
}

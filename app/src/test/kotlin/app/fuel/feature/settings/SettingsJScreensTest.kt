package app.fuel.feature.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.feature.session.IntervalsError
import app.fuel.network.common.NetworkError
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 078 : menu des réglages en listes segmentées, Intervals.icu et rappels habillés (CA1 à CA5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp")
class SettingsJScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    /** Identifiant inventé ; aucune clé n'est jamais saisie dans ces tests. */
    private val athlete = "i987654"

    @Test
    fun `every menu line opens its screen and is at least 56 dp high`() {
        val opened = mutableListOf<String>()
        composeRule.setContent {
            FuelTheme {
                SettingsScreen(
                    onOpenProfile = { opened += "profile" },
                    onOpenAbout = { opened += "about" },
                    onOpenIntervals = { opened += "intervals" },
                    onOpenReminders = { opened += "reminders" },
                    onOpenWatchHelp = { opened += "watch" },
                    onOpenData = { opened += "data" },
                    onOpenMethod = { opened += "method" }
                )
            }
        }
        SettingsEntry.entries.filter { it.opensScreen }.forEach { entry ->
            composeRule.onNode(hasText(text(entry.title)) and hasClickAction())
                .performScrollTo()
                .assertHeightIsAtLeast(FuelDimens.listItemMin)
                .performClick()
        }
        assertEquals(listOf("profile", "intervals", "reminders", "watch", "data", "method", "about"), opened)
        // « Unités » : information seule, pas un bouton.
        composeRule.onNode(hasText(text(R.string.settings_units)) and hasClickAction()).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.settings_units_summary)).assertExists()
    }

    @Test
    fun `081 the plan products switch is off by default, its whole line toggles it`() {
        val changes = mutableListOf<Boolean>()
        val values = mutableStateOf(SettingsMenuValues())
        composeRule.setContent {
            FuelTheme {
                SettingsScreen(
                    onOpenProfile = {},
                    onOpenAbout = {},
                    values = values.value,
                    onShowPlanProductsChange = { changes += it }
                )
            }
        }
        val line = composeRule.onNode(hasText(text(R.string.settings_plan_products)) and hasClickAction())
        // Pas encore lu : montré désactivé ; un appui active.
        line.performScrollTo().assertHeightIsAtLeast(FuelDimens.listItemMin).assertIsOff().performClick()
        values.value = SettingsMenuValues(showPlanProducts = true)
        composeRule.waitForIdle()
        line.assertIsOn().performClick()
        assertEquals(listOf(true, false), changes)
        // Le thème « Affichage » est un titre de section.
        composeRule.onNode(
            hasText(text(R.string.settings_section_display)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertExists()
    }

    @Test
    fun `126 the departure reminder switch is in sessions and reminders, its whole line toggles it`() {
        val changes = mutableListOf<Boolean>()
        val values = mutableStateOf(SettingsMenuValues(departureReminder = true))
        composeRule.setContent {
            FuelTheme {
                SettingsScreen(
                    onOpenProfile = {},
                    onOpenAbout = {},
                    values = values.value,
                    onDepartureReminderChange = { changes += it }
                )
            }
        }
        val line = composeRule.onNode(hasText(text(R.string.settings_departure_reminder)) and hasClickAction())
        line.performScrollTo().assertHeightIsAtLeast(FuelDimens.listItemMin).assertIsOn().performClick()
        values.value = SettingsMenuValues(departureReminder = false)
        composeRule.waitForIdle()
        line.assertIsOff().performClick()
        assertEquals(listOf(false, true), changes)
        composeRule.onNodeWithText(text(R.string.settings_departure_reminder_summary)).assertExists()
    }

    @Test
    fun `menu shows the current values as pills`() {
        composeRule.setContent {
            FuelTheme {
                SettingsScreen(
                    onOpenProfile = {},
                    onOpenAbout = {},
                    values = SettingsMenuValues(intervalsConnected = true, reminders = ReminderHealth.Reduced)
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.settings_value_intervals_connected), useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithText(text(R.string.settings_value_reminders_reduced), useUnmergedTree = true)
            .assertExists()
        // Les thèmes sont des titres de section.
        composeRule.onNode(
            hasText(text(R.string.settings_section_connections)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ).assertExists()
    }

    @Test
    fun `the last line stays above the floating bar once scrolled to the end`() {
        val clearance = FuelDimens.listEndClearance
        composeRule.setContent {
            FuelTheme {
                CompositionLocalProvider(LocalBottomBarClearance provides clearance) {
                    SettingsScreen(onOpenProfile = {}, onOpenAbout = {})
                }
            }
        }
        composeRule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        val root: Rect = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val about = composeRule.onNode(hasText(text(R.string.settings_about)) and hasClickAction())
            .fetchSemanticsNode().boundsInRoot
        val barTop = root.bottom - with(composeRule.density) { clearance.toPx() }
        assertTrue("« À propos » finit à ${about.bottom}, barre à $barTop", about.bottom <= barTop)
    }

    @Test
    fun `intervals never shows the athlete id in clear, the key field is masked`() {
        composeRule.setContent {
            FuelTheme {
                IntervalsSettingsContent(
                    state = IntervalsSettingsState(connected = true, athleteId = athlete),
                    onSave = { _, _ -> },
                    onTest = {},
                    onDisconnect = {},
                    onBack = {}
                )
            }
        }
        // Ce qui est affiché : textes et valeur visible des champs (`InputText`, la saisie brute, n'est pas dessinée).
        val shown = SemanticsMatcher("affiche $athlete") { node ->
            val texts = node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } +
                listOfNotNull(node.config.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text)
            texts.any { it.contains(athlete) }
        }
        composeRule.onAllNodes(shown, useUnmergedTree = true).assertCountEquals(0)
        // BUG-150 : le champ est vide (rien à copier) ; l'identifiant actuel n'apparaît que masqué, en aide.
        composeRule.onNode(
            hasSetTextAction() and
                hasText(text(R.string.intervals_settings_athlete)) and
                SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
        ).assertExists()
        composeRule.onNodeWithText(
            text(R.string.intervals_settings_athlete_current, maskAthleteId(athlete)),
            substring = true,
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNodeWithText(
            text(R.string.intervals_settings_connected, maskAthleteId(athlete)),
            useUnmergedTree = true
        ).assertExists()
    }

    @Test
    fun `disconnect asks for confirmation before deleting the key`() {
        var disconnects = 0
        composeRule.setContent {
            FuelTheme {
                IntervalsSettingsContent(
                    state = IntervalsSettingsState(connected = true, athleteId = "0"),
                    onSave = { _, _ -> },
                    onTest = {},
                    onDisconnect = { disconnects++ },
                    onBack = {}
                )
            }
        }
        composeRule.onNode(hasText(text(R.string.intervals_settings_disconnect)) and hasClickAction())
            .performScrollTo()
            .performClick()
        assertEquals(0, disconnects)
        composeRule.onNodeWithText(text(R.string.intervals_settings_disconnect_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.profile_unsaved_cancel)).performClick()
        assertEquals(0, disconnects)
        composeRule.onNode(hasText(text(R.string.intervals_settings_disconnect)) and hasClickAction())
            .performScrollTo()
            .performClick()
        composeRule.onAllNodesWithText(text(R.string.intervals_settings_disconnect))[1].performClick()
        assertEquals(1, disconnects)
    }

    @Test
    fun `testing puts the pressed button in loading, failure shows its cause`() {
        var tests = 0
        composeRule.setContent {
            FuelTheme {
                IntervalsSettingsContent(
                    state = IntervalsSettingsState(
                        connected = true,
                        athleteId = "0",
                        status = IntervalsStatus.Failed(IntervalsError.of(NetworkError.Timeout))
                    ),
                    onSave = { _, _ -> },
                    onTest = { tests++ },
                    onDisconnect = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText(text(IntervalsError.of(NetworkError.Timeout).messageRes), useUnmergedTree = true)
            .performScrollTo()
            .assertExists()
        composeRule.onNodeWithText(text(R.string.intervals_settings_test)).performScrollTo().performClick()
        assertEquals(1, tests)
    }

    @Test
    fun `save button shows the loading state while its test runs`() {
        composeRule.setContent {
            FuelTheme {
                IntervalsSettingsContent(
                    state = IntervalsSettingsState(status = IntervalsStatus.Testing),
                    onSave = { _, _ -> },
                    onTest = {},
                    onDisconnect = {},
                    onBack = {}
                )
            }
        }
        // Ticket 054 (CA14) : sans connexion par clé, la saisie de la clé est repliée.
        composeRule.onNodeWithText(text(R.string.intervals_dev_key_show)).performScrollTo().performClick()
        composeRule.onNode(
            hasText(text(R.string.intervals_settings_save)) and
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text(R.string.kit_loading))
        ).assertExists()
    }

    @Test
    fun `reminders diagnostic gives each state a word, notifications blocked is blocking`() {
        composeRule.setContent {
            FuelTheme {
                RemindersSettingsContent(
                    diagnostics = ReminderDiagnostics(
                        notifications = false,
                        exactAlarms = false,
                        batteryUnrestricted = true,
                        samsung = false
                    ),
                    testMessage = null,
                    actions = RemindersSettingsActions()
                )
            }
        }
        listOf(
            R.string.settings_value_reminders_blocked,
            R.string.reminders_pill_blocked,
            R.string.reminders_pill_warning,
            R.string.reminders_pill_ok
        ).forEach { composeRule.onNodeWithText(text(it), useUnmergedTree = true).assertExists() }
        // BUG-151 : la phrase dit la panne, pas une simple baisse de fiabilité.
        composeRule.onNodeWithText(text(R.string.reminders_status_blocked), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.reminders_brand_title)).assertExists()
        composeRule.onNode(hasText(text(R.string.watch_help_title)) and hasClickAction())
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
    }
}

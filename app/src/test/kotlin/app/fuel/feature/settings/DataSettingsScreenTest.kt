package app.fuel.feature.settings

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.BackupSummary
import app.fuel.ui.theme.FuelTheme
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Écran « Mes données » (ticket 017) : cibles ≥ 48 dp, libellés, confirmations, messages clairs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataSettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val calls = mutableListOf<String>()
    private val actions = DataSettingsActions(
        onBack = { calls += "back" },
        onExport = { calls += "export" },
        onImport = { calls += "import" },
        onConfirmImport = { calls += "confirmImport" },
        onCancelImport = { calls += "cancelImport" },
        onRequestWipe = { calls += "requestWipe" },
        onContinueWipe = { calls += "continueWipe" },
        onConfirmWipe = { calls += "confirmWipe" },
        onCancelWipe = { calls += "cancelWipe" }
    )

    private fun show(ui: DataSettingsUi) = composeRule.setContent {
        FuelTheme { DataSettingsContent(ui, actions, zone = ZoneId.of("Europe/Paris")) }
    }

    private fun button(@StringRes id: Int) = composeRule.onNode(hasText(text(id)) and hasClickAction())

    @Test
    fun `the three actions are labelled buttons of at least 48 dp`() {
        show(DataSettingsUi())
        for ((id, call) in listOf(
            R.string.data_export_button to "export",
            R.string.data_import_button to "import",
            R.string.data_wipe_button to "requestWipe"
        )) {
            button(id).performScrollTo().assertIsEnabled().assertHeightIsAtLeast(48.dp).performClick()
            assertEquals(call, calls.last())
        }
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        assertEquals("back", calls.last())
        // Le texte d'export rappelle que la clé Intervals.icu n'y figure jamais.
        composeRule.onNodeWithText(text(R.string.data_export_text)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `buttons are disabled while an operation runs`() {
        show(DataSettingsUi(busy = DataBusy.IMPORTING))
        composeRule.onNodeWithText(text(R.string.data_busy_importing)).assertIsDisplayed()
        button(R.string.data_export_button).assertIsNotEnabled()
        button(R.string.data_import_button).assertIsNotEnabled()
        button(R.string.data_wipe_button).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `import confirmation shows what the file contains before replacing`() {
        // 12/11/2026 17:30 UTC = 18:30 à Paris.
        show(DataSettingsUi(pendingImport = BackupSummary(1_794_504_600_000L, 3, 2, 14)))
        composeRule.onNodeWithText(text(R.string.data_import_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.data_import_confirm_date, "12 nov. 2026 à 18:30")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.data_import_confirm_counts, 3, 2, 14)).assertIsDisplayed()
        button(R.string.data_import_confirm).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("confirmImport", calls.last())
        button(R.string.data_cancel).performClick()
        assertEquals("cancelImport", calls.last())
    }

    @Test
    fun `delete all asks twice (ENF-4)`() {
        show(DataSettingsUi(wipeStep = WipeStep.FIRST))
        composeRule.onNodeWithText(text(R.string.data_wipe_first_title)).assertIsDisplayed()
        button(R.string.data_wipe_continue).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("continueWipe", calls.last())
    }

    @Test
    fun `the final confirmation deletes, cancel keeps everything`() {
        show(DataSettingsUi(wipeStep = WipeStep.FINAL))
        composeRule.onNodeWithText(text(R.string.data_wipe_final_title)).assertIsDisplayed()
        button(R.string.data_cancel).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("cancelWipe", calls.last())
        button(R.string.data_wipe_confirm).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("confirmWipe", calls.last())
    }

    @Test
    fun `refusals are written in full`() {
        show(DataSettingsUi(message = DataMessage.ImportRefused(BackupError.FUTURE_VERSION)))
        composeRule.onNodeWithText(text(R.string.data_msg_future)).assertIsDisplayed()
    }

    @Test
    fun `a successful import tells what was restored`() {
        show(DataSettingsUi(message = DataMessage.Imported(BackupSummary(0, 5, 1, 30))))
        composeRule.onNodeWithText(text(R.string.data_msg_imported, 5, 1, 30)).assertIsDisplayed()
    }

    @Test
    fun `settings list opens my data`() {
        var opened = 0
        composeRule.setContent {
            FuelTheme { SettingsScreen(onOpenProfile = {}, onOpenAbout = {}, onOpenData = { opened++ }) }
        }
        composeRule.onNodeWithText(text(R.string.settings_data)).performScrollTo().performClick()
        assertEquals(1, opened)
    }
}

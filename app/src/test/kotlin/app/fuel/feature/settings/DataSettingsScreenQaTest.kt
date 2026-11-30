package app.fuel.feature.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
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

/**
 * QA du ticket 017 en mode **sombre** : toutes les cibles (écran et dialogues, y compris « Annuler ») ≥ 48 dp,
 * chaque refus écrit en toutes lettres, annulation possible à chaque étape.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataSettingsScreenQaTest {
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
        FuelTheme(darkTheme = true) { DataSettingsContent(ui, actions, zone = ZoneId.of("Europe/Paris")) }
    }

    private fun button(@StringRes id: Int) = composeRule.onNode(hasText(text(id)) and hasClickAction())

    @Test
    fun `dark mode - main actions are at least 48 dp`() {
        show(DataSettingsUi())
        for (id in listOf(R.string.data_export_button, R.string.data_import_button, R.string.data_wipe_button)) {
            button(id).performScrollTo().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
    }

    @Test
    fun `dark mode - import dialog cancel is at least 48 dp and cancels`() {
        show(DataSettingsUi(pendingImport = BackupSummary(0, 1, 1, 1)))
        button(R.string.data_cancel).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(listOf("cancelImport"), calls)
    }

    @Test
    fun `dark mode - first delete step can be cancelled with a 48 dp target`() {
        show(DataSettingsUi(wipeStep = WipeStep.FIRST))
        button(R.string.data_cancel).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(listOf("cancelWipe"), calls)
    }

    @Test
    fun `dark mode - final delete step buttons are at least 48 dp`() {
        show(DataSettingsUi(wipeStep = WipeStep.FINAL))
        button(R.string.data_wipe_confirm).assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        button(R.string.data_cancel).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("cancelWipe"), calls)
    }

    @Test
    fun `every refusal reason is written in full`() {
        val expected = mapOf(
            BackupError.INVALID to R.string.data_msg_invalid,
            BackupError.FUTURE_VERSION to R.string.data_msg_future,
            BackupError.TOO_LARGE to R.string.data_msg_too_large,
            BackupError.IO to R.string.data_msg_io,
            BackupError.SESSION_IN_PROGRESS to R.string.data_msg_session_in_progress
        )
        assertEquals(BackupError.entries.toSet(), expected.keys)
        val ui = mutableStateOf(DataSettingsUi())
        composeRule.setContent {
            FuelTheme(darkTheme = true) { DataSettingsContent(ui.value, actions, zone = ZoneId.of("Europe/Paris")) }
        }
        for ((error, id) in expected) {
            ui.value = DataSettingsUi(message = DataMessage.ImportRefused(error))
            composeRule.onNodeWithText(text(id)).performScrollTo().assertIsDisplayed()
        }
        for ((message, id) in listOf(
            DataMessage.ImportFailed to R.string.data_msg_import_failed,
            DataMessage.WipeFailed to R.string.data_msg_wipe_failed,
            DataMessage.ExportFailed to R.string.data_msg_export_failed
        )) {
            ui.value = DataSettingsUi(message = message)
            composeRule.onNodeWithText(text(id)).performScrollTo().assertIsDisplayed()
        }
    }
}

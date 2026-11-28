package app.fuel.feature.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.feature.profile.ProfileForm
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProfileScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun `leaving with unsaved changes asks for confirmation`() {
        val saved = ProfileForm(mainSport = Sport.RUNNING)
        var backs = 0
        composeRule.setContent {
            FuelTheme {
                ProfileContent(
                    state = ProfileUiState(form = saved.copy(ftpText = "220"), savedForm = saved),
                    onEdit = {},
                    onSave = {},
                    onBack = { backs++ }
                )
            }
        }

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.profile_unsaved_title)).assertIsDisplayed()
        assertEquals(0, backs)

        composeRule.onNodeWithText(text(R.string.profile_unsaved_discard)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun `the saved message is shown even though it is consumed at once (same fix as BUG-023)`() {
        val saved = ProfileForm(mainSport = Sport.RUNNING)
        var state by mutableStateOf(ProfileUiState(form = saved, savedForm = saved, saved = true))
        composeRule.setContent {
            FuelTheme {
                ProfileContent(
                    state = state,
                    onEdit = {},
                    onSave = {},
                    onBack = {},
                    onSavedMessageShown = { state = state.copy(saved = false) }
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(text(R.string.profile_saved)).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(false, state.saved)
    }

    @Test
    fun `leaving without changes needs no confirmation`() {
        val saved = ProfileForm(mainSport = Sport.RUNNING)
        var backs = 0
        composeRule.setContent {
            FuelTheme {
                ProfileContent(
                    state = ProfileUiState(form = saved, savedForm = saved),
                    onEdit = {},
                    onSave = {},
                    onBack = { backs++ }
                )
            }
        }
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.profile_unsaved_title)).assertDoesNotExist()
        assertEquals(1, backs)
    }
}

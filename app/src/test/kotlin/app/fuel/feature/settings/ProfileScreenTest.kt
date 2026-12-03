package app.fuel.feature.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.feature.profile.ProfileForm
import app.fuel.testing.waitFor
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
        composeRule.waitFor {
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

    /** Ticket 097 : « Intestin entraîné » décoché par défaut ; toute la ligne (≥ 48 dp) coche la case. */
    @Test
    fun `097 the trained gut box is off by default and its whole line toggles it`() {
        val saved = ProfileForm(mainSport = Sport.CYCLING)
        var state by mutableStateOf(ProfileUiState(form = saved, savedForm = saved))
        composeRule.setContent {
            FuelTheme {
                ProfileContent(
                    state = state,
                    onEdit = { transform -> state = state.copy(form = transform(state.form!!)) },
                    onSave = {},
                    onBack = {}
                )
            }
        }
        val row = composeRule.onNode(hasText(text(R.string.profile_trained_gut)) and isToggleable())
        row.performScrollTo().assertIsOff().assertHeightIsAtLeast(48.dp)
        // L'aide cite les plafonds lus dans le moteur (espace insécable avant l'unité) et la durée.
        row.assert(hasText("120 g/h", substring = true))
        row.assert(hasText("2 h 30", substring = true))
        row.performClick()
        row.assertIsOn()
        assertEquals(true, state.form!!.trainedGut)
        assertEquals(true, state.hasUnsavedChanges)
    }
}

package app.fuel.feature.onboarding

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.feature.profile.ProfileForm
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingScreenTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @After
    fun tearDown() = viewModels.stopAll()

    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Test
    fun `disclaimer cannot be accepted until the box is checked`() {
        val repository = inMemoryProfileRepository()
        val viewModel = viewModels.track(OnboardingViewModel(repository))
        composeRule.setContent { FuelTheme { OnboardingRoute(viewModel) } }

        composeRule.onNodeWithText(text(R.string.disclaimer_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.disclaimer_not_medical)).assertExists()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).assertIsNotEnabled()

        composeRule.onNodeWithText(text(R.string.disclaimer_checkbox)).performScrollTo().assertIsOff().performClick()
        composeRule.onNodeWithText(text(R.string.disclaimer_checkbox)).assertIsOn()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).assertIsEnabled().performClick()

        composeRule.onNodeWithText(text(R.string.onboarding_sport_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.onboarding_next)).assertIsNotEnabled()
        runTest { assertEquals(HealthDisclaimer.CURRENT_VERSION, repository.current().disclaimerAcceptedVersion) }
    }

    @Test
    fun `sport then details, out of range FTP shows an error and blocks finishing`() {
        val repository = inMemoryProfileRepository()
        runTest { repository.update { it.copy(disclaimerAcceptedVersion = HealthDisclaimer.CURRENT_VERSION) } }
        val viewModel = viewModels.track(OnboardingViewModel(repository))
        composeRule.setContent { FuelTheme { OnboardingRoute(viewModel) } }

        composeRule.onNodeWithText(text(R.string.sport_cycling)).performScrollTo().performClick().assertIsSelected()
        composeRule.onNodeWithText(text(R.string.onboarding_next)).assertIsEnabled().performClick()

        composeRule.onNodeWithText(text(R.string.onboarding_details_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.sweat_medium)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.profile_ftp_label)).performTextInput("700")
        composeRule.onNodeWithText(text(R.string.profile_ftp_error_range)).assertExists()
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).assertIsNotEnabled()
        runTest { assertNull(repository.current().mainSport) }
    }

    @Test
    fun `progress shows the step number`() {
        composeRule.setContent {
            FuelTheme {
                OnboardingContent(
                    OnboardingUiState(step = OnboardingStep.DETAILS, form = ProfileForm(mainSport = Sport.RUNNING)),
                    OnboardingActions()
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.onboarding_progress, 3, 3)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).assertIsEnabled()
    }
}

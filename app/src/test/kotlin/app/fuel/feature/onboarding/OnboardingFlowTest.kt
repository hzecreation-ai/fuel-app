package app.fuel.feature.onboarding

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.data.repository.ProfileRepository
import app.fuel.feature.home.HomeTestTags
import app.fuel.feature.profile.ProfileForm
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.ui.FuelRoot
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Corrections après revue / QA du ticket 009 : retour système, parcours complet, état LOADING, compteur. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingFlowTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @After
    fun tearDown() = viewModels.stopAll()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun pressSystemBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    @Test
    fun `system back on step 3 returns to step 2 and keeps the input (BUG-004)`() {
        val repository = inMemoryProfileRepository()
        runTest { repository.update { it.copy(disclaimerAcceptedVersion = HealthDisclaimer.CURRENT_VERSION) } }
        val viewModel = viewModels.track(OnboardingViewModel(repository))
        composeRule.setContent { FuelTheme { OnboardingRoute(viewModel) } }

        composeRule.onNodeWithText(text(R.string.sport_trail)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.onboarding_next)).performClick()
        composeRule.onNodeWithText(text(R.string.onboarding_progress, 3, 3)).assertIsDisplayed()

        pressSystemBack()

        composeRule.onNodeWithText(text(R.string.onboarding_progress, 2, 3)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.sport_trail)).assertIsSelected()
        assertEquals(false, composeRule.activity.isFinishing)
    }

    @Test
    fun `complete onboarding through the UI ends on the tabs`() {
        val repository = inMemoryProfileRepository()
        val appViewModel = viewModels.track(AppViewModel(repository))
        val onboarding = viewModels.track(OnboardingViewModel(repository))
        composeRule.setContent {
            FuelTheme {
                val gate by appViewModel.gate.collectAsStateWithLifecycle()
                FuelRoot(gate = gate, onboarding = { OnboardingRoute(onboarding) })
            }
        }

        composeRule.onNodeWithText(text(R.string.disclaimer_checkbox)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).performClick()
        composeRule.onNodeWithText(text(R.string.sport_cycling)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.onboarding_next)).performClick()
        composeRule.onNodeWithText(text(R.string.profile_ftp_label)).performTextInput("250")
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).performClick()

        composeRule.onNodeWithTag(HomeTestTags.HEADLINE).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.tab_home)).assertIsSelected()
        runTest {
            val saved = repository.current()
            assertEquals(Sport.CYCLING, saved.mainSport)
            assertEquals(250, saved.ftpW)
        }
    }

    @Test
    fun `loading shows neither the onboarding nor the tabs`() {
        // Profil jamais lu : le flux du DataStore ne produit rien.
        val neverEmits = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { awaitCancellation() }

            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                awaitCancellation()
        }
        val appViewModel = viewModels.track(AppViewModel(ProfileRepository(neverEmits)))
        assertEquals(AppGate.LOADING, appViewModel.gate.value)

        composeRule.setContent {
            FuelTheme {
                val gate by appViewModel.gate.collectAsStateWithLifecycle()
                FuelRoot(gate = gate, onboarding = { error("onboarding must not be shown while loading") })
            }
        }

        composeRule.onNodeWithText(text(R.string.tab_home)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.disclaimer_title)).assertDoesNotExist()
    }

    @Test
    fun `step counter is hidden when only a new disclaimer version is asked`() {
        composeRule.setContent {
            FuelTheme {
                OnboardingContent(
                    OnboardingUiState(
                        step = OnboardingStep.DISCLAIMER,
                        disclaimerOnly = true,
                        form = ProfileForm(mainSport = Sport.RUNNING)
                    ),
                    OnboardingActions()
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.disclaimer_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.onboarding_progress, 1, 3)).assertDoesNotExist()
    }
}

package app.fuel.feature.onboarding

import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OnboardingViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @After
    fun tearDown() = viewModels.stopAll()

    private val repository: ProfileRepository = inMemoryProfileRepository()

    @Test
    fun `gate needs the current disclaimer and a main sport`() {
        assertEquals(AppGate.ONBOARDING, AppGate.of(UserProfile()))
        assertEquals(AppGate.ONBOARDING, AppGate.of(UserProfile(mainSport = Sport.CYCLING)))
        assertEquals(AppGate.ONBOARDING, AppGate.of(UserProfile(disclaimerAcceptedVersion = 1)))
        assertEquals(
            AppGate.ONBOARDING,
            AppGate.of(UserProfile(mainSport = Sport.CYCLING, disclaimerAcceptedVersion = 0))
        )
        assertEquals(
            AppGate.READY,
            AppGate.of(
                UserProfile(mainSport = Sport.CYCLING, disclaimerAcceptedVersion = HealthDisclaimer.CURRENT_VERSION)
            )
        )
    }

    @Test
    fun `disclaimer must be checked before it is accepted, then its version is stored`() = runTest {
        val viewModel = viewModels.track(OnboardingViewModel(repository))
        assertEquals(OnboardingStep.DISCLAIMER, viewModel.state.value.step)

        viewModel.acceptDisclaimer()
        assertNull(repository.current().disclaimerAcceptedVersion)
        assertEquals(OnboardingStep.DISCLAIMER, viewModel.state.value.step)

        viewModel.setDisclaimerChecked(true)
        viewModel.acceptDisclaimer()
        assertEquals(HealthDisclaimer.CURRENT_VERSION, repository.current().disclaimerAcceptedVersion)
        assertEquals(OnboardingStep.SPORT, viewModel.state.value.step)
    }

    @Test
    fun `full onboarding saves the profile once, at the end`() = runTest {
        val appViewModel = viewModels.track(AppViewModel(repository))
        val viewModel = viewModels.track(OnboardingViewModel(repository))
        viewModel.setDisclaimerChecked(true)
        viewModel.acceptDisclaimer()

        viewModel.continueFromSport()
        assertEquals(OnboardingStep.SPORT, viewModel.state.value.step)

        viewModel.edit { it.withMainSport(Sport.TRAIL) }
        viewModel.edit { it.toggleSport(Sport.RUNNING) }
        viewModel.continueFromSport()
        assertEquals(OnboardingStep.DETAILS, viewModel.state.value.step)
        assertNull(repository.current().mainSport)
        assertEquals(AppGate.ONBOARDING, appViewModel.gate.value)

        viewModel.edit { it.copy(ftpText = "1000", weightText = "58") }
        viewModel.finish()
        assertNull(repository.current().mainSport)

        viewModel.edit { it.copy(ftpText = "", sweatProfile = SweatProfile.LIGHT) }
        viewModel.finish()

        val saved = repository.current()
        assertEquals(Sport.TRAIL, saved.mainSport)
        assertEquals(setOf(Sport.TRAIL, Sport.RUNNING), saved.sports)
        assertNull(saved.ftpW)
        assertEquals(58.0, saved.weightKg!!, 0.0)
        assertEquals(SweatProfile.LIGHT, saved.sweatProfile)
        assertEquals(AppGate.READY, appViewModel.gate.value)
    }

    @Test
    fun `back from details returns to the sport step`() = runTest {
        repository.update { it.copy(disclaimerAcceptedVersion = HealthDisclaimer.CURRENT_VERSION) }
        val viewModel = viewModels.track(OnboardingViewModel(repository))
        assertEquals(OnboardingStep.SPORT, viewModel.state.value.step)

        viewModel.edit { it.withMainSport(Sport.CYCLING) }
        viewModel.continueFromSport()
        viewModel.back()
        assertEquals(OnboardingStep.SPORT, viewModel.state.value.step)
    }

    @Test
    fun `new disclaimer version on a complete profile only asks for the disclaimer`() = runTest {
        repository.update {
            it.copy(
                mainSport = Sport.RUNNING,
                disclaimerAcceptedVersion =
                    HealthDisclaimer.CURRENT_VERSION - 1
            )
        }
        val appViewModel = viewModels.track(AppViewModel(repository))
        val viewModel = viewModels.track(OnboardingViewModel(repository))
        assertEquals(OnboardingStep.DISCLAIMER, viewModel.state.value.step)
        assertEquals(Sport.RUNNING, viewModel.state.value.form.mainSport)
        assertTrue(viewModel.state.value.disclaimerOnly)

        viewModel.setDisclaimerChecked(true)
        viewModel.acceptDisclaimer()

        assertEquals(AppGate.READY, appViewModel.gate.value)
    }
}

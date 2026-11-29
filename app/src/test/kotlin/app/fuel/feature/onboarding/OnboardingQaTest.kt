package app.fuel.feature.onboarding

import app.fuel.data.model.Sport
import app.fuel.feature.settings.ProfileViewModel
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Cas ajoutés par la QA du ticket 009 (docs/tests.md § 6, cas O-Unn). */
class OnboardingQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @After
    fun tearDown() = viewModels.stopAll()

    private val repository = inMemoryProfileRepository()

    /** O-U01 : « Terminer » sur un formulaire invalide renvoie `false` et n'écrit rien. */
    @Test
    fun `finish on an invalid form reports false and writes nothing`() = runTest {
        repository.update { it.copy(disclaimerAcceptedVersion = HealthDisclaimer.CURRENT_VERSION) }
        val viewModel = viewModels.track(OnboardingViewModel(repository))
        var result: Boolean? = null

        viewModel.finish { result = it }
        assertEquals(false, result)

        viewModel.edit { it.withMainSport(Sport.CYCLING).copy(ftpText = "210,5") }
        viewModel.finish { result = it }
        assertEquals(false, result)
        assertNull(repository.current().mainSport)

        viewModel.edit { it.copy(ftpText = "210") }
        viewModel.finish { result = it }
        assertEquals(true, result)
        assertEquals(210, repository.current().ftpW)
    }

    /**
     * O-U02 : relance de l'appli (nouveau ViewModel) après l'acceptation : l'avertissement n'est pas redemandé,
     * l'accueil reprend à l'étape « sport », la saisie non terminée est perdue (limite connue, cf. BUG-004).
     */
    @Test
    fun `relaunch after accepting resumes at the sport step`() = runTest {
        val first = viewModels.track(OnboardingViewModel(repository))
        first.setDisclaimerChecked(true)
        first.acceptDisclaimer()
        first.edit { it.withMainSport(Sport.RUNNING) }
        first.continueFromSport()

        val relaunched = viewModels.track(OnboardingViewModel(repository))
        assertEquals(OnboardingStep.SPORT, relaunched.state.value.step)
        assertNull(relaunched.state.value.form.mainSport)
        assertEquals(AppGate.ONBOARDING, AppGate.of(repository.current()))
    }

    /** O-U03 : PRO-1 CA4, ce qui est saisi à l'accueil est relu par l'écran Profil, modifié et relu à nouveau. */
    @Test
    fun `onboarding values reach the settings profile and edits persist`() = runTest {
        val onboarding = viewModels.track(OnboardingViewModel(repository))
        onboarding.setDisclaimerChecked(true)
        onboarding.acceptDisclaimer()
        onboarding.edit { it.withMainSport(Sport.CYCLING).toggleSport(Sport.RUNNING) }
        onboarding.continueFromSport()
        onboarding.edit { it.copy(ftpText = "210", weightText = "72,5") }
        onboarding.finish()
        assertEquals(AppGate.READY, AppGate.of(repository.current()))

        val profile = viewModels.track(ProfileViewModel(repository))
        val form = profile.state.value.form!!
        assertEquals("210", form.ftpText)
        assertEquals("72,5", form.weightText)
        assertEquals(setOf(Sport.RUNNING), form.otherSports)

        profile.edit { it.copy(ftpText = "250", weightText = "700") }
        profile.save()
        assertFalse(profile.state.value.saved)
        assertEquals(210, repository.current().ftpW)

        profile.edit { it.copy(weightText = "68") }
        profile.save()
        assertTrue(profile.state.value.saved)

        val reopened = viewModels.track(ProfileViewModel(repository)).state.value.form!!
        assertEquals("250", reopened.ftpText)
        assertEquals("68", reopened.weightText)
        assertEquals(HealthDisclaimer.CURRENT_VERSION, repository.current().disclaimerAcceptedVersion)
    }
}

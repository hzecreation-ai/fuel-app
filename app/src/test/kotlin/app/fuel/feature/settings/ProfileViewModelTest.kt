package app.fuel.feature.settings

import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProfileViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @After
    fun tearDown() = viewModels.stopAll()

    private val repository = inMemoryProfileRepository()

    @Test
    fun `loads, edits and saves the profile`() = runTest {
        repository.update { it.copy(mainSport = Sport.CYCLING, ftpW = 240, disclaimerAcceptedVersion = 1) }
        val viewModel = viewModels.track(ProfileViewModel(repository))
        assertEquals("240", viewModel.state.value.form!!.ftpText)

        viewModel.edit { it.copy(ftpText = "255", sweatProfile = SweatProfile.HEAVY) }
        assertFalse(viewModel.state.value.saved)
        viewModel.save()

        assertTrue(viewModel.state.value.saved)
        val saved = repository.current()
        assertEquals(255, saved.ftpW)
        assertEquals(SweatProfile.HEAVY, saved.sweatProfile)
        assertEquals(1, saved.disclaimerAcceptedVersion)

        // Une nouvelle modification efface l'indication « enregistré ».
        viewModel.edit { it.copy(weightText = "70") }
        assertFalse(viewModel.state.value.saved)
    }

    @Test
    fun `out of range values are not saved`() = runTest {
        repository.update { it.copy(mainSport = Sport.RUNNING, weightKg = 65.0) }
        val viewModel = viewModels.track(ProfileViewModel(repository))

        viewModel.edit { it.copy(weightText = "250") }
        viewModel.save()

        assertFalse(viewModel.state.value.saved)
        assertEquals(65.0, repository.current().weightKg!!, 0.0)
    }

    @Test
    fun `unsaved changes are tracked and the saved message is consumed once`() = runTest {
        repository.update { it.copy(mainSport = Sport.RUNNING) }
        val viewModel = viewModels.track(ProfileViewModel(repository))
        assertFalse(viewModel.state.value.hasUnsavedChanges)

        viewModel.edit { it.copy(ftpText = "200") }
        assertTrue(viewModel.state.value.hasUnsavedChanges)
        // Revenir à la valeur enregistrée : plus rien à enregistrer.
        viewModel.edit { it.copy(ftpText = "") }
        assertFalse(viewModel.state.value.hasUnsavedChanges)

        viewModel.edit { it.copy(ftpText = "200") }
        var result: Boolean? = null
        viewModel.save { result = it }
        assertEquals(true, result)
        assertFalse(viewModel.state.value.hasUnsavedChanges)
        assertTrue(viewModel.state.value.saved)

        viewModel.onSavedMessageShown()
        assertFalse(viewModel.state.value.saved)
    }
}

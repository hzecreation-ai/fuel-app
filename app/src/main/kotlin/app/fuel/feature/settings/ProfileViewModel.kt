package app.fuel.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.repository.ProfileRepository
import app.fuel.feature.profile.ProfileForm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * @property form `null` tant que le profil n'est pas lu.
 * @property savedForm dernier état enregistré (ou lu) du formulaire, pour détecter les modifications en cours.
 * @property saved événement « Profil enregistré » à afficher une fois : remis à `false` par
 * [ProfileViewModel.onSavedMessageShown] (pas de réaffichage après rotation) ou par la modification suivante.
 */
data class ProfileUiState(
    val form: ProfileForm? = null,
    val savedForm: ProfileForm? = null,
    val saved: Boolean = false
) {
    /** Des modifications n'ont pas été enregistrées. */
    val hasUnsavedChanges: Boolean get() = form != null && form != savedForm
}

/** Écran « Profil » des Réglages (PRO-1 CA4, PRO-2 CA1) : modification et enregistrement explicite. */
class ProfileViewModel(private val repository: ProfileRepository) : ViewModel() {
    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val form = ProfileForm.from(repository.current())
            _state.update { it.copy(form = form, savedForm = form) }
        }
    }

    fun edit(transform: (ProfileForm) -> ProfileForm) =
        _state.update { state -> state.form?.let { state.copy(form = transform(it), saved = false) } ?: state }

    /** Enregistre si le formulaire est valide ; une valeur hors bornes n'est jamais enregistrée (PRO-1 CA2). */
    fun save(onDone: (Boolean) -> Unit = {}) {
        val form = _state.value.form
        if (form == null || !form.isValid) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            repository.update(form::applyTo)
            // Message « enregistré » seulement si rien n'a été modifié pendant l'écriture.
            _state.update { it.copy(savedForm = form, saved = it.form == form) }
            onDone(true)
        }
    }

    /** Le message « Profil enregistré » a été affiché. */
    fun onSavedMessageShown() = _state.update { it.copy(saved = false) }
}

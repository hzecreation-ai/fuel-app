package app.fuel.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.repository.ProfileRepository
import app.fuel.feature.profile.ProfileForm
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Aiguillage au démarrage : accueil ou onglets, selon le profil enregistré. */
class AppViewModel(repository: ProfileRepository) : ViewModel() {
    val gate: StateFlow<AppGate> = repository.profile
        .map(AppGate::of)
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppGate.LOADING)
}

/** Étapes de l'accueil (architecture §7). */
enum class OnboardingStep { DISCLAIMER, SPORT, DETAILS }

/**
 * @property step `null` tant que le profil n'est pas lu.
 * @property disclaimerChecked case « J'ai lu… » cochée (obligatoire pour continuer, INF-1 CA1).
 * @property disclaimerOnly seule une nouvelle version de l'avertissement est à accepter (profil déjà complet) :
 * pas de compteur d'étapes.
 */
data class OnboardingUiState(
    val step: OnboardingStep? = null,
    val disclaimerChecked: Boolean = false,
    val disclaimerOnly: Boolean = false,
    val form: ProfileForm = ProfileForm()
)

/**
 * Accueil du premier lancement : avertissement santé → sport principal → FTP / poids / transpiration.
 *
 * L'acceptation est enregistrée dès l'étape 1 (avec sa version) ; le reste du profil est enregistré en une fois
 * à la fin, pour que l'appli ne bascule sur les onglets qu'une fois l'accueil terminé (cf. [AppGate]). Si seule
 * une nouvelle version de l'avertissement est à accepter (profil déjà rempli), l'accueil s'arrête à l'étape 1.
 */
class OnboardingViewModel(private val repository: ProfileRepository) : ViewModel() {
    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val profile = repository.current()
            val accepted = HealthDisclaimer.isAccepted(profile)
            val step = if (accepted) OnboardingStep.SPORT else OnboardingStep.DISCLAIMER
            val disclaimerOnly = !accepted && profile.mainSport != null
            _state.update { it.copy(step = step, disclaimerOnly = disclaimerOnly, form = ProfileForm.from(profile)) }
        }
    }

    fun setDisclaimerChecked(checked: Boolean) = _state.update { it.copy(disclaimerChecked = checked) }

    /** Enregistre l'acceptation ; sans effet si la case n'est pas cochée. */
    fun acceptDisclaimer() {
        if (!_state.value.disclaimerChecked) return
        viewModelScope.launch {
            val profile = repository.update { it.copy(disclaimerAcceptedVersion = HealthDisclaimer.CURRENT_VERSION) }
            // Profil déjà complet (nouvelle version du texte) : l'aiguillage passe directement aux onglets.
            if (profile.mainSport == null) _state.update { it.copy(step = OnboardingStep.SPORT) }
        }
    }

    fun edit(transform: (ProfileForm) -> ProfileForm) = _state.update { it.copy(form = transform(it.form)) }

    /** Étape suivante après le choix du sport ; impossible sans sport principal (PRO-1 CA1). */
    fun continueFromSport() {
        if (_state.value.form.mainSport != null) _state.update { it.copy(step = OnboardingStep.DETAILS) }
    }

    fun back() = _state.update { if (it.step == OnboardingStep.DETAILS) it.copy(step = OnboardingStep.SPORT) else it }

    /** Enregistre le profil s'il est valide (sinon rien n'est enregistré, PRO-1 CA2) ; `true` si enregistré. */
    fun finish(onDone: (Boolean) -> Unit = {}) {
        val form = _state.value.form
        if (!form.isValid) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            repository.update(form::applyTo)
            onDone(true)
        }
    }
}

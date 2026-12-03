package app.fuel.feature.session

import app.fuel.data.model.UserProfile
import app.fuel.feature.home.SavedIntervalsSession
import app.fuel.feature.home.UpcomingUi
import app.fuel.feature.home.ui
import app.fuel.repository.UpcomingWorkoutsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Liste « Choisir une séance Intervals.icu » du parcours « Nouvelle séance » (tickets 018 et 036), extraite de
 * `NewSessionViewModel` au ticket 091.
 *
 * - [upcoming] : séances de la liste, calculées comme sur l'accueil (même cache mémoire [repository], mêmes pastilles
 *   « Enregistrée » / « Terminée » / « À compléter », mêmes états d'erreur et de connexion).
 * - Agit sur le champ `intervals` de l'état du parcours [state] (disponibilité, liste ouverte). Le choix d'une séance
 *   (pré-remplissage du formulaire, météo) reste au ViewModel, qui l'orchestre.
 * - Les traitements sont lancés dans [scope] (celui du ViewModel).
 *
 * @param saved séances déjà enregistrées depuis Intervals.icu ([app.fuel.feature.home.savedIntervalsSessions]).
 */
class IntervalsListController(
    private val repository: UpcomingWorkoutsRepository,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<NewSessionUiState>,
    saved: Flow<Map<String, SavedIntervalsSession>>,
    profile: Flow<UserProfile>
) {
    val upcoming: StateFlow<UpcomingUi> = repository.ui(saved, profile)
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UpcomingUi())

    /** Suit la connexion à Intervals.icu : le bouton « Choisir une séance Intervals.icu » n'est proposé que connecté. */
    fun start() {
        scope.launch {
            repository.connected.collect { connected ->
                state.update { it.copy(intervals = it.intervals.copy(available = connected)) }
            }
        }
    }

    /**
     * « Choisir une séance Intervals.icu » : ouvre la liste des 7 prochains jours. Même règle que l'accueil (022, CA6) :
     * la liste déjà reçue s'affiche aussitôt, et une requête part seulement si la précédente date d'au moins 1 min.
     * Sans effet pendant le calcul (BUG-054).
     */
    fun open() {
        if (state.value.calculating) return
        state.update { it.copy(intervals = it.intervals.copy(listOpen = true)) }
        scope.launch { repository.refresh(force = false) }
    }

    /** « Réessayer » de la liste (ticket 036, CA3) : requête forcée, comme sur l'accueil. */
    fun refresh() {
        scope.launch { repository.refresh(force = true) }
    }

    fun close() = state.update { it.copy(intervals = it.intervals.copy(listOpen = false)) }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

package app.fuel.feature.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.CompanionStop
import app.fuel.domain.SessionCapabilities
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * État de la carte accompagnateur (ticket 084-g) : la séance, ses arrêts (prises enregistrées) ; [loaded] faux tant que
 * la base n'a pas répondu, [details] `null` ensuite si la séance n'existe plus.
 */
data class CompanionCardUi(
    val loaded: Boolean = false,
    val details: SessionDetails? = null,
    val stops: List<CompanionStop> = emptyList()
)

/** Carte accompagnateur d'une séance (ticket 084-g) : lecture seule des prises enregistrées, suivies en direct. */
class CompanionCardViewModel(sessionId: Long, sessionRepository: SessionRepository) : ViewModel() {
    val state: StateFlow<CompanionCardUi> = sessionRepository.details(sessionId)
        // Ticket 085-d1 : jamais de carte accompagnateur pour un triathlon (refusé comme introuvable).
        .map { found -> found?.takeIf { SessionCapabilities.canShowCompanionCard(it.session) } }
        .map { details -> CompanionCardUi(true, details, details?.let(CompanionPlanModel::stops).orEmpty()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), CompanionCardUi())

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

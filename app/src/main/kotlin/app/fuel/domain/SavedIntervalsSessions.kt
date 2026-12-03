package app.fuel.domain

import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.SessionRepository
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Séance de l'appli liée à un événement Intervals.icu (même id externe).
 *
 * @property sessionId id local de la séance.
 * @property done séance terminée (statut `DONE`) : vignette « Terminée », l'appui ouvre sa fiche (ticket 045).
 */
data class SavedIntervalsSession(val sessionId: Long, val done: Boolean = false)

/**
 * Séances Intervals.icu déjà enregistrées (tous statuts, depuis le début du jour courant) : id externe → séance locale
 * (022 CA4, 036 CA2, 045 CA1). Le jour est recalculé à chaque abonnement (revue M9). Plusieurs séances pour un même
 * événement : la plus récemment créée (id le plus grand) l'emporte.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun SessionRepository.savedIntervalsSessions(clock: Clock): Flow<Map<String, SavedIntervalsSession>> =
    flow { emit(LocalDate.now(clock).atStartOfDay(clock.zone).toInstant().toEpochMilli()) }
        .flatMapLatest { fromMs -> sessions(fromMs = fromMs) }
        .map { list ->
            list.filter { it.origin == SessionOrigin.INTERVALS && it.originExternalId != null }
                .sortedBy { it.id }
                .associate { it.originExternalId!! to SavedIntervalsSession(it.id, it.status == SessionStatus.DONE) }
        }
        .distinctUntilChanged()

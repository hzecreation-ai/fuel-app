package app.fuel.feature.home

import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.session.needsInput
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.UpcomingWorkoutsRepository
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Séances à venir prêtes à afficher, avec leurs pastilles « Enregistrée », « Terminée » (ticket 045) et « À
 * compléter » : même calcul pour l'accueil (022, 026) et pour la liste « Choisir une séance Intervals.icu » de Nouvelle
 * séance (036, CA1 à CA3).
 *
 * @param saved séances déjà enregistrées depuis Intervals.icu ([savedIntervalsSessions]).
 */
fun UpcomingWorkoutsRepository.ui(
    saved: Flow<Map<String, SavedIntervalsSession>>,
    profile: Flow<UserProfile>
): Flow<UpcomingUi> = combine(connected, state, saved, profile) { connected, snapshot, savedIds, userProfile ->
    if (!connected) {
        UpcomingUi(available = true)
    } else {
        UpcomingUi(
            available = true,
            connected = true,
            loading = snapshot.loading,
            loaded = snapshot.workouts != null,
            items = snapshot.workouts.orEmpty().map { workout ->
                val linked = savedIds[workout.id]
                UpcomingItem(
                    workout,
                    linked?.sessionId,
                    workout.needsInput(userProfile),
                    done = linked?.done == true
                )
            },
            error = snapshot.error,
            lastUpdateMillis = snapshot.fetchedAtMillis
        )
    }
}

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

/** Intercalaire de jour : aujourd'hui, demain, ou le jour en clair. */
sealed interface DayHeader {
    data object Today : DayHeader

    data object Tomorrow : DayHeader

    /** « Lundi 1 déc. » */
    data class Date(val text: String) : DayHeader

    /** Séance sans date (cas théorique). */
    data object Unknown : DayHeader

    companion object {
        private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.FRANCE)

        fun of(date: LocalDate?, today: LocalDate): DayHeader = when (date) {
            null -> Unknown
            today -> Today
            today.plusDays(1) -> Tomorrow
            else -> Date(FORMAT.format(date).replaceFirstChar { it.titlecase(Locale.FRANCE) })
        }
    }
}

/** Pastille de course (« Course A ») ; `null` pour un entraînement. */
fun PlannedWorkout.raceLetter(): String? = category?.takeIf { it.startsWith(RACE_PREFIX) }?.removePrefix(RACE_PREFIX)

private const val RACE_PREFIX = "RACE_"

/** Écran ouvert par l'appui sur une vignette Intervals.icu (accueil, « Tout voir », liste de Nouvelle séance). */
sealed interface UpcomingTarget {
    /** Séance terminée : sa fiche, la même page que depuis l'historique (ticket 045, CA3, décision du porteur). */
    data class Record(val sessionId: Long) : UpcomingTarget

    /** Séance enregistrée non terminée : ouverte telle quelle, sans doublon (022 CA4, 036 CA2). */
    data class Saved(val sessionId: Long) : UpcomingTarget

    /** Séance pas encore enregistrée : calcul direct ou formulaire pré-rempli (022 CA3, 036). */
    data class Calculate(val eventId: String) : UpcomingTarget
}

/** Destination de l'appui sur la vignette : fiche si terminée, séance si enregistrée, sinon calcul. */
fun UpcomingItem.target(): UpcomingTarget {
    val id = savedSessionId ?: return UpcomingTarget.Calculate(workout.id)
    return if (done) UpcomingTarget.Record(id) else UpcomingTarget.Saved(id)
}

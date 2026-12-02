package app.fuel.feature.home

import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.SessionRepository
import app.fuel.feature.session.PlannedWorkoutSource
import app.fuel.feature.session.needsInput
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

/** Erreur de la section « Séances à venir » (textes exacts : `docs/design/022-accueil-seances-a-venir.md`). */
enum class UpcomingError {
    /** Pas de réseau : « Hors ligne — … ». */
    OFFLINE,

    /** Clé refusée (401/403) : « Clé Intervals.icu refusée. » + « Vérifier la clé ». */
    UNAUTHORIZED,

    /** Délai, 429, 5xx, réponse illisible… : « Intervals.icu ne répond pas. ». */
    OTHER;

    companion object {
        fun of(error: NetworkError): UpcomingError = when (error) {
            NetworkError.NoNetwork -> OFFLINE
            NetworkError.Unauthorized -> UNAUTHORIZED
            else -> OTHER
        }
    }
}

/**
 * Dernier état connu des séances planifiées, **en mémoire seulement** (CA5, CA7) : rien n'est écrit en base ni
 * dans un `SavedStateHandle`, et la clé n'y figure jamais (elle est lue dans le coffre par la source à chaque appel).
 *
 * @property workouts dernière liste reçue (`null` : jamais chargée dans cette session de l'appli).
 * @property fetchedAtMillis heure (epoch ms) de cette liste, affichée hors ligne (« dernière mise à jour 9:12 »).
 * @property error échec de la dernière requête ; la liste précédente reste affichée (sauf clé refusée).
 */
data class UpcomingSnapshot(
    val workouts: List<PlannedWorkout>? = null,
    val fetchedAtMillis: Long? = null,
    val error: UpcomingError? = null,
    val loading: Boolean = false
)

/**
 * Séances Intervals.icu d'un mois (ticket 082, calendrier de l'accueil), **en mémoire seulement**, comme la semaine.
 *
 * @property workouts dernière liste reçue pour ce mois (`null` : jamais reçue).
 * @property error échec de la dernière requête ; la liste précédente reste affichée (hors ligne).
 */
data class MonthSnapshot(
    val workouts: List<PlannedWorkout>? = null,
    val fetchedAtMillis: Long? = null,
    val error: UpcomingError? = null,
    val loading: Boolean = false
)

/**
 * Séances à venir de l'accueil (ticket 022), partagées par l'accueil et le calcul direct (une seule instance dans
 * `AppContainer` : le cache survit à la navigation, pas à la fin du processus).
 *
 * CA6 : au plus une requête par [minIntervalMillis] pour les chargements automatiques (ouverture de l'accueil,
 * retour au premier plan) ; « Actualiser » / « Réessayer » / tirer pour rafraîchir forcent la requête. Jamais deux
 * requêtes en même temps. Sans clé : aucune requête, cache vidé.
 */
class UpcomingWorkoutsRepository(
    private val source: PlannedWorkoutSource,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val minIntervalMillis: Long = MIN_INTERVAL_MS
) {
    val connected: Flow<Boolean> = source.connected

    private val _state = MutableStateFlow(UpcomingSnapshot())
    val state: StateFlow<UpcomingSnapshot> = _state.asStateFlow()

    private val inFlight = Mutex()
    private var lastAttemptAt: Long? = null

    private val _months = MutableStateFlow<Map<YearMonth, MonthSnapshot>>(emptyMap())

    /** Mois chargés à la demande par le calendrier de l'accueil (ticket 082). */
    val months: StateFlow<Map<YearMonth, MonthSnapshot>> = _months.asStateFlow()

    private val monthsInFlight = mutableSetOf<YearMonth>()
    private val monthAttempts = mutableMapOf<YearMonth, Long>()

    /** Charge les 7 prochains jours ; sans effet si une requête est en cours ou si [force] est faux et trop récent. */
    suspend fun refresh(force: Boolean = false) {
        if (!inFlight.tryLock()) return
        try {
            if (!source.connected.first()) {
                clear()
                return
            }
            val now = nowMillis()
            val last = lastAttemptAt
            if (!force && last != null && now - last < minIntervalMillis) return
            lastAttemptAt = now
            _state.update { it.copy(loading = true) }
            var answered = false
            try {
                val result = source.week()
                answered = true
                apply(result)
            } finally {
                // BUG-028 : requête annulée (accueil quitté) ⇒ ni chargement fantôme, ni minute consommée.
                if (!answered) lastAttemptAt = last
                _state.update { it.copy(loading = false) }
            }
        } finally {
            inFlight.unlock()
        }
    }

    private fun apply(result: NetworkResult<List<PlannedWorkout>>) {
        _state.update { current ->
            when (result) {
                is NetworkResult.Success -> UpcomingSnapshot(workouts = result.value, fetchedAtMillis = nowMillis())

                is NetworkResult.Failure -> {
                    val error = UpcomingError.of(result.error)
                    if (error == UpcomingError.UNAUTHORIZED) {
                        // Clé refusée : on n'affiche plus les séances d'un compte qui n'est plus accessible.
                        UpcomingSnapshot(error = error)
                    } else {
                        current.copy(error = error, loading = false)
                    }
                }
            }
        }
    }

    /**
     * Charge les séances du mois [month] (ticket 082), passé compris, du premier au dernier jour. Sans effet si ce mois
     * est déjà en cours de chargement, ou s'il a été demandé il y a moins de [MONTH_REFRESH_MS] et que [force] est faux
     * (cache de la session). Hors ligne : la liste déjà reçue reste, avec l'erreur. Clé refusée : tout est vidé.
     */
    suspend fun loadMonth(month: YearMonth, force: Boolean = false) {
        if (!source.connected.first()) {
            clear()
            return
        }
        val now = nowMillis()
        synchronized(monthsInFlight) {
            if (month in monthsInFlight) return
            val last = monthAttempts[month]
            if (!force && last != null && now - last < MONTH_REFRESH_MS) return
            monthsInFlight += month
            monthAttempts[month] = now
        }
        _months.update { it + (month to (it[month] ?: MonthSnapshot()).copy(loading = true)) }
        var answered = false
        try {
            val result = source.range(month.atDay(1), month.atEndOfMonth())
            answered = true
            applyMonth(month, result)
        } finally {
            synchronized(monthsInFlight) {
                monthsInFlight -= month
                // Requête annulée (accueil quitté) : pas de mois « déjà demandé » sans réponse (comme BUG-028).
                if (!answered) monthAttempts.remove(month)
            }
            _months.update { current ->
                current[month]?.let { current + (month to it.copy(loading = false)) } ?: current
            }
        }
    }

    private fun applyMonth(month: YearMonth, result: NetworkResult<List<PlannedWorkout>>) {
        when (result) {
            is NetworkResult.Success -> _months.update {
                it + (month to MonthSnapshot(workouts = result.value, fetchedAtMillis = nowMillis()))
            }

            is NetworkResult.Failure -> {
                val error = UpcomingError.of(result.error)
                // BUG-160 : un échec ne compte pas comme mois « déjà demandé » : le prochain affichage réessaie.
                synchronized(monthsInFlight) { monthAttempts.remove(month) }
                if (error == UpcomingError.UNAUTHORIZED) {
                    // Clé refusée : plus aucune séance d'un compte qui n'est plus accessible (comme la semaine).
                    _months.value = emptyMap()
                    _state.update { UpcomingSnapshot(error = error) }
                } else {
                    _months.update { it + (month to (it[month] ?: MonthSnapshot()).copy(error = error)) }
                }
            }
        }
    }

    /**
     * Séance de la dernière liste reçue (calcul direct depuis l'accueil, CA3), sinon des mois chargés par le
     * calendrier (ticket 082 : détail et « Planifier » d'une séance hors de la semaine).
     */
    fun find(id: String): PlannedWorkout? = _state.value.workouts?.firstOrNull { it.id == id }
        ?: _months.value.values.firstNotNullOfOrNull { month -> month.workouts?.firstOrNull { it.id == id } }

    /** Déconnexion : plus aucune donnée du compte en mémoire ; la prochaine connexion recharge aussitôt. */
    fun clear() {
        lastAttemptAt = null
        _state.value = UpcomingSnapshot()
        synchronized(monthsInFlight) { monthAttempts.clear() }
        _months.value = emptyMap()
    }

    companion object {
        const val MIN_INTERVAL_MS: Long = 60_000L

        /** Ticket 082 : un mois déjà chargé n'est redemandé qu'après 15 min (ou par « Actualiser »). */
        const val MONTH_REFRESH_MS: Long = 15 * 60_000L
    }
}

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

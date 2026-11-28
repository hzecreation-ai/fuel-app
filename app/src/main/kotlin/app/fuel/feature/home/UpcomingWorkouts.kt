package app.fuel.feature.home

import app.fuel.feature.session.PlannedWorkoutSource
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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

    /** Séance de la dernière liste reçue (calcul direct depuis l'accueil, CA3). */
    fun find(id: String): PlannedWorkout? = _state.value.workouts?.firstOrNull { it.id == id }

    /** Déconnexion : plus aucune donnée du compte en mémoire ; la prochaine connexion recharge aussitôt. */
    fun clear() {
        lastAttemptAt = null
        _state.value = UpcomingSnapshot()
    }

    companion object {
        const val MIN_INTERVAL_MS: Long = 60_000L
    }
}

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

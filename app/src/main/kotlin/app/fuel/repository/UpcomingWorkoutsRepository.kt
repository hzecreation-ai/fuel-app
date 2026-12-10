package app.fuel.repository

import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import java.time.YearMonth
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Erreur de la section « Séances à venir » (textes exacts : `docs/design/022-accueil-seances-a-venir.md`). */
enum class UpcomingError {
    /** Pas de réseau : « Hors ligne — … ». */
    OFFLINE,

    /** Clé refusée (401/403) : « Clé Intervals.icu refusée. » + « Vérifier la clé ». */
    UNAUTHORIZED,

    /**
     * Jeton OAuth refusé (401/403, ticket 054) : « Connexion à Intervals.icu expirée. » + « Se reconnecter ». Plus aucun
     * appel automatique jusqu'à la reconnexion.
     */
    EXPIRED,

    /** Délai, 429, 5xx, réponse illisible… : « Intervals.icu ne répond pas. ». */
    OTHER;

    /** Accès refusé (clé ou jeton) : plus aucune séance du compte n'est affichée, le bouton ouvre les réglages. */
    val isAccessRefused: Boolean get() = this == UNAUTHORIZED || this == EXPIRED

    companion object {
        fun of(error: NetworkError, oauth: Boolean = false): UpcomingError = when (error) {
            NetworkError.NoNetwork -> OFFLINE
            NetworkError.Unauthorized -> if (oauth) EXPIRED else UNAUTHORIZED
            else -> OTHER
        }
    }
}

/** Le refus vient d'une connexion OAuth (à demander hors du verrou : lecture du coffre). */
private suspend fun PlannedWorkoutSource.refusedOAuth(result: NetworkResult<*>?): Boolean =
    result == NetworkResult.Failure(NetworkError.Unauthorized) && usesOAuth()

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
 * Séances à venir de l'accueil (ticket 022), partagées par l'accueil, le calendrier et le calcul direct (une seule
 * instance dans `AppContainer` : le cache survit à la navigation, pas à la fin du processus).
 *
 * CA6 : au plus une requête par [minIntervalMillis] pour les chargements automatiques (ouverture de l'accueil,
 * retour au premier plan) ; « Actualiser » / « Réessayer » / tirer pour rafraîchir forcent la requête. Jamais deux
 * requêtes de la semaine (ou d'un même mois) en même temps. Sans clé : aucune requête, cache vidé.
 *
 * Concurrence (ticket 093) : **un seul verrou** ([mutex]) protège tout l'état du cache (requêtes en cours, heures des
 * dernières demandes, génération) et toute écriture de [state] et [months]. Il n'est jamais tenu pendant une requête
 * réseau. [clear] change de génération : la réponse d'une requête lancée avant est ignorée (compte déconnecté ou
 * données effacées) et la connexion suivante recharge aussitôt, sans attendre l'ancienne requête.
 */
class UpcomingWorkoutsRepository(
    private val source: PlannedWorkoutSource,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val minIntervalMillis: Long = MIN_INTERVAL_MS
) {
    val connected: Flow<Boolean> = source.connected

    private val _state = MutableStateFlow(UpcomingSnapshot())
    val state: StateFlow<UpcomingSnapshot> = _state.asStateFlow()

    private val _months = MutableStateFlow<Map<YearMonth, MonthSnapshot>>(emptyMap())

    /** Mois chargés à la demande par le calendrier de l'accueil (ticket 082). */
    val months: StateFlow<Map<YearMonth, MonthSnapshot>> = _months.asStateFlow()

    /** Seul verrou du cache : les champs ci-dessous et les écritures de [_state] et [_months] ne se font que sous lui. */
    private val mutex = Mutex()

    private var weekInFlight = false
    private var lastAttemptAt: Long? = null
    private val monthsInFlight = mutableSetOf<YearMonth>()
    private val monthAttempts = mutableMapOf<YearMonth, Long>()

    /** Incrémentée par [clear] : une requête d'une génération précédente n'écrit plus rien dans le cache. */
    private var generation = 0L

    /** Charge les 7 prochains jours ; sans effet si une requête est en cours ou si [force] est faux et trop récent. */
    suspend fun refresh(force: Boolean = false) {
        if (!source.connected.first()) {
            clear()
            return
        }
        val request = mutex.withLock {
            if (weekInFlight) return
            val now = nowMillis()
            val last = lastAttemptAt
            if (!force && last != null && now - last < minIntervalMillis) return
            weekInFlight = true
            lastAttemptAt = now
            _state.update { it.copy(loading = true) }
            Request(generation, last)
        }
        var result: NetworkResult<List<PlannedWorkout>>? = null
        try {
            result = source.week()
        } finally {
            val received = result
            // Même si l'appelant est annulé : sinon la semaine resterait « en cours » pour toujours.
            withContext(NonCancellable) {
                val oauth = source.refusedOAuth(received)
                mutex.withLock {
                    if (request.generation != generation) return@withLock
                    weekInFlight = false
                    // BUG-028 : requête annulée (accueil quitté) ⇒ ni chargement fantôme, ni minute consommée.
                    if (received == null) lastAttemptAt = request.previousAttemptAt else applyWeek(received, oauth)
                    _state.update { it.copy(loading = false) }
                }
            }
        }
    }

    /** Sous [mutex]. */
    private fun applyWeek(result: NetworkResult<List<PlannedWorkout>>, oauth: Boolean) {
        _state.update { current ->
            when (result) {
                is NetworkResult.Success -> UpcomingSnapshot(workouts = result.value, fetchedAtMillis = nowMillis())

                is NetworkResult.Failure -> {
                    val error = UpcomingError.of(result.error, oauth)
                    if (error.isAccessRefused) {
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
        val requestGeneration = mutex.withLock {
            if (month in monthsInFlight) return
            val now = nowMillis()
            val last = monthAttempts[month]
            if (!force && last != null && now - last < MONTH_REFRESH_MS) return
            monthsInFlight += month
            monthAttempts[month] = now
            _months.update { it + (month to (it[month] ?: MonthSnapshot()).copy(loading = true)) }
            generation
        }
        var result: NetworkResult<List<PlannedWorkout>>? = null
        try {
            result = source.range(month.atDay(1), month.atEndOfMonth())
        } finally {
            val received = result
            withContext(NonCancellable) {
                val oauth = source.refusedOAuth(received)
                mutex.withLock {
                    if (requestGeneration != generation) return@withLock
                    monthsInFlight -= month
                    // Requête annulée (accueil quitté) : pas de mois « déjà demandé » sans réponse (comme BUG-028).
                    if (received == null) monthAttempts.remove(month) else applyMonth(month, received, oauth)
                    _months.update { current ->
                        current[month]?.let { current + (month to it.copy(loading = false)) } ?: current
                    }
                }
            }
        }
    }

    /** Sous [mutex]. */
    private fun applyMonth(month: YearMonth, result: NetworkResult<List<PlannedWorkout>>, oauth: Boolean) {
        when (result) {
            is NetworkResult.Success -> _months.update {
                it + (month to MonthSnapshot(workouts = result.value, fetchedAtMillis = nowMillis()))
            }

            is NetworkResult.Failure -> {
                val error = UpcomingError.of(result.error, oauth)
                // BUG-160 : un échec ne compte pas comme mois « déjà demandé » : le prochain affichage réessaie.
                monthAttempts.remove(month)
                if (error.isAccessRefused) {
                    // Clé refusée : plus aucune séance d'un compte qui n'est plus accessible (comme la semaine).
                    _months.value = emptyMap()
                    _state.value = UpcomingSnapshot(error = error)
                } else {
                    _months.update { it + (month to (it[month] ?: MonthSnapshot()).copy(error = error)) }
                }
            }
        }
    }

    /**
     * Séance de la dernière liste reçue (calcul direct depuis l'accueil, CA3), sinon des mois chargés par le
     * calendrier (ticket 082 : détail et calcul d'une séance hors de la semaine). Lecture sans verrou : les flux publiés
     * sont des instantanés cohérents.
     */
    fun find(id: String): PlannedWorkout? = _state.value.workouts?.firstOrNull { it.id == id }
        ?: _months.value.values.firstNotNullOfOrNull { month -> month.workouts?.firstOrNull { it.id == id } }

    /**
     * Déconnexion ou données effacées : plus aucune donnée du compte en mémoire ; les requêtes en cours sont ignorées à
     * leur retour et la prochaine connexion recharge aussitôt.
     */
    suspend fun clear() {
        mutex.withLock {
            generation++
            weekInFlight = false
            lastAttemptAt = null
            monthsInFlight.clear()
            monthAttempts.clear()
            _state.value = UpcomingSnapshot()
            _months.value = emptyMap()
        }
    }

    /** Requête de la semaine en cours : sa génération et l'heure de la demande précédente (restaurée si annulée). */
    private class Request(val generation: Long, val previousAttemptAt: Long?)

    companion object {
        const val MIN_INTERVAL_MS: Long = 60_000L

        /** Ticket 082 : un mois déjà chargé n'est redemandé qu'après 15 min (ou par « Actualiser »). */
        const val MONTH_REFRESH_MS: Long = 15 * 60_000L
    }
}

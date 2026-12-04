package app.fuel.repository

import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Séances planifiées Intervals.icu des 7 prochains jours (ticket 018, INT-1 CA2). */
interface PlannedWorkoutSource {
    /** Une connexion est enregistrée : le bouton « Choisir une séance Intervals.icu » est proposé. */
    val connected: Flow<Boolean>

    /**
     * La connexion passe par OAuth (ticket 054) : un refus signifie « connexion expirée » (se reconnecter) et non
     * « clé refusée ». Faux par défaut (sources de test, clé API).
     */
    suspend fun usesOAuth(): Boolean = false

    suspend fun week(): NetworkResult<List<PlannedWorkout>>

    /**
     * Séances planifiées du [oldest] au [newest] inclus (ticket 082 : mois affiché par le calendrier de l'accueil, passé
     * compris). Par défaut, la semaine filtrée sur ces dates (sources de test qui n'ont qu'une semaine).
     */
    suspend fun range(oldest: LocalDate, newest: LocalDate): NetworkResult<List<PlannedWorkout>> =
        when (val result = week()) {
            is NetworkResult.Success -> NetworkResult.Success(
                result.value.filter { w -> w.start?.toLocalDate()?.let { it in oldest..newest } == true }
            )

            is NetworkResult.Failure -> result
        }
}

/**
 * Plan B (ticket 054, ADR 008 § 9, `intervals.disabled=true`) : Intervals.icu masqué dans cette version, jamais
 * connecté, aucun appel.
 */
object DisabledPlannedWorkoutSource : PlannedWorkoutSource {
    override val connected: Flow<Boolean> = flowOf(false)

    override suspend fun week(): NetworkResult<List<PlannedWorkout>> = NetworkResult.Failure(NetworkError.Unauthorized)
}

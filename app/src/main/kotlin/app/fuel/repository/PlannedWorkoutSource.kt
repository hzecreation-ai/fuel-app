package app.fuel.repository

import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Séances planifiées Intervals.icu des 7 prochains jours (ticket 018, INT-1 CA2). */
interface PlannedWorkoutSource {
    /** Une clé est enregistrée : le bouton « Choisir une séance Intervals.icu » est proposé. */
    val connected: Flow<Boolean>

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

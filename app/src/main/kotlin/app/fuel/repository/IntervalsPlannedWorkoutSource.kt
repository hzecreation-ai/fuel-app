package app.fuel.repository

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsAuthMode
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsAuth
import app.fuel.network.intervals.IntervalsClient
import app.fuel.network.intervals.PlannedWorkout
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Source réelle : jeton OAuth (ou, en debug, clé API) lu dans le coffre au moment de l'appel, jamais gardé dans un
 * état. En OAuth, un refus (401, ou 403 en lecture) arrête tout appel automatique jusqu'à une reconnexion ou un
 * « Tester la connexion » réussi (ticket 054, CA10 ; conditions de l'API Intervals.icu § 5.4).
 */
class IntervalsPlannedWorkoutSource(
    private val account: IntervalsAccountRepository,
    private val client: IntervalsClient,
    private val clock: Clock
) : PlannedWorkoutSource {
    override val connected: Flow<Boolean> = account.connected

    override suspend fun usesOAuth(): Boolean = account.mode.first() == IntervalsAuthMode.OAUTH

    override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
        val today = LocalDate.now(clock)
        return call { athlete, auth ->
            client.plannedWorkouts(athlete, auth, today, today.plusDays(IntervalsClient.DAYS - 1))
        }
    }

    override suspend fun range(oldest: LocalDate, newest: LocalDate): NetworkResult<List<PlannedWorkout>> =
        call { athlete, auth -> client.plannedWorkouts(athlete, auth, oldest, newest) }

    private suspend fun <T> call(
        block: suspend (athleteId: String, auth: IntervalsAuth) -> NetworkResult<T>
    ): NetworkResult<T> {
        val credentials = account.credentials() ?: return NetworkResult.Failure(NetworkError.Unauthorized)
        val oauth = credentials.mode == IntervalsAuthMode.OAUTH
        // Jeton déjà refusé : aucun nouvel appel (pas de boucle de requêtes refusées).
        if (oauth && account.rejected.value) return NetworkResult.Failure(NetworkError.Unauthorized)
        val result = block(credentials.athleteId, credentials.toAuth())
        if (oauth && result == NetworkResult.Failure(NetworkError.Unauthorized)) account.markRejected()
        return result
    }
}

/** Autorisation typée de `:network` pour ces identifiants (Bearer en OAuth, Basic avec la clé). */
fun IntervalsCredentials.toAuth(): IntervalsAuth = when (mode) {
    IntervalsAuthMode.OAUTH -> IntervalsAuth.Bearer(secret)
    IntervalsAuthMode.API_KEY -> IntervalsAuth.ApiKey(secret)
}

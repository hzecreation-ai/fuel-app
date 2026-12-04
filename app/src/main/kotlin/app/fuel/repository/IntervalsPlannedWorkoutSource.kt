package app.fuel.repository

import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsClient
import app.fuel.network.intervals.PlannedWorkout
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Source réelle : clé lue dans le coffre au moment de l'appel, jamais gardée dans un état. */
class IntervalsPlannedWorkoutSource(
    private val account: IntervalsAccountRepository,
    private val client: IntervalsClient,
    private val clock: Clock
) : PlannedWorkoutSource {
    override val connected: Flow<Boolean> = account.connected

    override suspend fun week(): NetworkResult<List<PlannedWorkout>> {
        val credentials = account.credentials() ?: return NetworkResult.Failure(NetworkError.Unauthorized)
        val today = LocalDate.now(clock)
        return client.plannedWorkouts(
            credentials.athleteId,
            credentials.apiKey,
            today,
            today.plusDays(IntervalsClient.DAYS - 1)
        )
    }

    override suspend fun range(oldest: LocalDate, newest: LocalDate): NetworkResult<List<PlannedWorkout>> {
        val credentials = account.credentials() ?: return NetworkResult.Failure(NetworkError.Unauthorized)
        return client.plannedWorkouts(credentials.athleteId, credentials.apiKey, oldest, newest)
    }
}

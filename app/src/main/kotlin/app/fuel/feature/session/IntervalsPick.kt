package app.fuel.feature.session

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.UserProfile
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsClient
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.PlannedWorkoutSource
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

/** Source réelle : clé lue dans le coffre au moment de l'appel, jamais gardée dans un état. */
class IntervalsPlannedWorkoutSource(
    private val account: IntervalsAccountRepository,
    private val client: IntervalsClient,
    private val clock: Clock = Clock.systemDefaultZone()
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

/** Message d'erreur Intervals.icu (INT-1 CA3) : la saisie manuelle reste toujours possible. */
data class IntervalsError(@StringRes val messageRes: Int, val retryAfterSeconds: Long? = null) {
    companion object {
        fun of(error: NetworkError): IntervalsError = when (error) {
            NetworkError.Unauthorized -> IntervalsError(R.string.intervals_error_unauthorized)

            is NetworkError.Http -> if (error.status == 404) {
                IntervalsError(R.string.intervals_error_not_found)
            } else {
                IntervalsError(R.string.intervals_error_service)
            }

            NetworkError.NoNetwork -> IntervalsError(R.string.intervals_error_network)

            NetworkError.Timeout -> IntervalsError(R.string.intervals_error_timeout)

            is NetworkError.RateLimited -> IntervalsError(
                R.string.intervals_error_rate_limited,
                error.retryAfterSeconds
            )

            NetworkError.InvalidRequest -> IntervalsError(R.string.intervals_error_invalid)

            else -> IntervalsError(R.string.intervals_error_service)
        }
    }
}

/**
 * État du choix d'une séance Intervals.icu (non sauvegardé, rien n'est stocké). La liste elle-même vient du cache
 * mémoire partagé avec l'accueil (`NewSessionViewModel.upcoming`, ticket 036).
 *
 * @property applied séance choisie, affichée au-dessus du formulaire (nom, champs à compléter, FTP, cible glucides).
 * @property incomplete ouverte depuis l'accueil sans pouvoir être calculée (ticket 022, CA3c) : bandeau
 * « Il manque des informations ».
 */
data class IntervalsUi(
    val available: Boolean = false,
    val listOpen: Boolean = false,
    val applied: PlannedWorkout? = null,
    val incomplete: Boolean = false
)

@StringRes
fun MissingField.labelRes(): Int = when (this) {
    MissingField.SPORT -> R.string.intervals_missing_sport
    MissingField.DURATION -> R.string.intervals_missing_duration
    MissingField.INTENSITY -> R.string.intervals_missing_intensity
}

package app.fuel.feature.session

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.network.common.NetworkError
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout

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

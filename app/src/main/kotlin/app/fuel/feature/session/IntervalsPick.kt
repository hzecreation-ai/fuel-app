package app.fuel.feature.session

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.engine.IntensityLevel
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsClient
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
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
        return client.plannedWorkouts(credentials, today, today.plusDays(IntervalsClient.DAYS - 1))
    }

    override suspend fun range(oldest: LocalDate, newest: LocalDate): NetworkResult<List<PlannedWorkout>> {
        val credentials = account.credentials() ?: return NetworkResult.Failure(NetworkError.Unauthorized)
        return client.plannedWorkouts(credentials, oldest, newest)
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

/**
 * Le calcul direct n'est pas possible sans saisie (ticket 022, CA3c) : champ manquant (sport non pris en charge,
 * durée, intensité) ou IF Intervals.icu d'une sortie vélo alors que le profil n'a pas de FTP. Même règle pour la
 * pastille « À compléter » de l'accueil et pour l'ouverture du formulaire au lieu du résultat.
 */
fun PlannedWorkout.needsInput(profile: UserProfile): Boolean = missing.isNotEmpty() || ftpNeeded(profile)

/** IF prévu pour le vélo, mais pas de FTP au profil : l'IF n'est pas utilisable (aide « FTP nécessaire »). */
fun PlannedWorkout.ftpNeeded(profile: UserProfile): Boolean =
    sport == Sport.CYCLING && intensityFactor != null && profile.ftpW == null

/**
 * Puissance moyenne déduite des blocs de la séance (ticket 096), en watts : FTP du profil × fraction déduite par
 * [PlannedWorkout.blocksPowerFraction]. La FTP du profil est aussi celle de la NP du moteur (NP = IF × FTP) : le VI
 * implicite reste celui vérifié sur les blocs. `null` si le travail prévu d'Intervals.icu (`joules`) existe (CA4),
 * si l'IF n'est pas utilisable ou si la déduction n'est pas fiable.
 */
fun PlannedWorkout.blocksAveragePowerWatts(profile: UserProfile): Double? {
    val ftp = profile.ftpW ?: return null
    if (sport != Sport.CYCLING || intensityFactor == null || plannedWorkJoules != null || durationMinutes == null) {
        return null
    }
    return blocksPowerFraction?.let { it * ftp }
}

/** Pré-remplissage à partir d'une séance planifiée (ADR 004). Tous les champs restent modifiables. */
fun PlannedWorkout.toPrefill(profile: UserProfile, zone: ZoneId): SessionPrefill {
    val ifUsable = sport == Sport.CYCLING && intensityFactor != null && profile.ftpW != null
    val blocksPower = blocksAveragePowerWatts(profile)
    // Sans `joules`, travail prévu = Pmoy déduite des blocs × durée (ticket 096), par le même chemin que `joules`.
    val blocksWork = blocksPower?.let { watts -> durationMinutes?.let { watts * it * SECONDS_PER_MINUTE } }
    return SessionPrefill(
        sport = sport,
        startAtMillis = start?.atZone(zone)?.toInstant()?.toEpochMilli(),
        startTimeDefaulted = startTimeDefaulted,
        durationMinutes = durationMinutes,
        intensityMode = when {
            ifUsable -> IntensityMode.IF
            level != null -> IntensityMode.LEVEL
            else -> null
        },
        intensityFactor = intensityFactor.takeIf { ifUsable },
        level = level,
        distanceKm = distanceKm.takeIf { sport == Sport.TRAIL },
        plannedWorkJoules = (plannedWorkJoules ?: blocksWork).takeIf { ifUsable },
        blocksAveragePowerWatts = blocksPower.takeIf { ifUsable && blocksWork != null },
        origin = SessionOriginInfo(SessionOrigin.INTERVALS, externalId = id, name = name)
    )
}

private const val SECONDS_PER_MINUTE = 60.0

@StringRes
fun MissingField.labelRes(): Int = when (this) {
    MissingField.SPORT -> R.string.intervals_missing_sport
    MissingField.DURATION -> R.string.intervals_missing_duration
    MissingField.INTENSITY -> R.string.intervals_missing_intensity
}

@StringRes
fun IntensityLevel.shortLabelRes(): Int = when (this) {
    IntensityLevel.VERY_EASY -> R.string.level_very_easy
    IntensityLevel.EASY -> R.string.level_easy
    IntensityLevel.TEMPO -> R.string.level_tempo
    IntensityLevel.THRESHOLD -> R.string.level_threshold
    IntensityLevel.RACE -> R.string.level_race
}

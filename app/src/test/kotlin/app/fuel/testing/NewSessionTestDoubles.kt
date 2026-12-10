package app.fuel.testing

import androidx.lifecycle.SavedStateHandle
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionPrecalculator
import app.fuel.domain.SessionPrefill
import app.fuel.feature.session.NewSessionViewModel
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.repository.PlannedWorkoutSource
import app.fuel.repository.UpcomingWorkoutsRepository
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Doubles par défaut de `NewSessionViewModel` (ticket 091) : ses dépendances sont obligatoires, un test ne passe
 * que celles qu'il observe. Sans permission de localisation, la météo ne part jamais toute seule ; sans compte
 * Intervals.icu, la liste n'est pas proposée (comme avant, quand ces dépendances étaient absentes).
 */
object UnusedWeatherProvider : WeatherProvider {
    override val attributionUrl: String = "https://open-meteo.com/"

    override suspend fun forecastAt(
        latitude: Double,
        longitude: Double,
        startAt: Instant
    ): NetworkResult<WeatherForecast> = NetworkResult.Failure(NetworkError.NoData)
}

/** Position jamais autorisée. */
object NoLocationPermission : CoarseLocationProvider {
    override fun hasPermission(): Boolean = false

    override suspend fun current(): Coordinates? = null
}

/** Aucun compte Intervals.icu enregistré. */
object DisconnectedIntervals : PlannedWorkoutSource {
    override val connected: Flow<Boolean> = flowOf(false)

    override suspend fun week(): NetworkResult<List<PlannedWorkout>> = NetworkResult.Failure(NetworkError.Unauthorized)
}

/** `NewSessionViewModel` avec les doubles ci-dessus pour les dépendances que le test ne fournit pas. */
fun newSessionViewModel(
    profiles: ProfileRepository,
    sessions: SessionRepository,
    clock: Clock,
    savedState: SavedStateHandle = SavedStateHandle(),
    prefill: SessionPrefill? = null,
    weatherProvider: WeatherProvider = UnusedWeatherProvider,
    locationProvider: CoarseLocationProvider = NoLocationPermission,
    upcomingWorkouts: UpcomingWorkoutsRepository = UpcomingWorkoutsRepository(DisconnectedIntervals, clock::millis),
    intervalsWorkout: PlannedWorkout? = null,
    editSessionId: Long? = null,
    precalculator: SessionPrecalculator = SessionPrecalculator(clock = clock),
    editOpensResult: Boolean = false
): NewSessionViewModel = NewSessionViewModel(
    profileRepository = profiles,
    sessionRepository = sessions,
    clock = clock,
    prefill = prefill,
    savedState = savedState,
    weatherProvider = weatherProvider,
    locationProvider = locationProvider,
    upcomingWorkouts = upcomingWorkouts,
    intervalsWorkout = intervalsWorkout,
    editSessionId = editSessionId,
    editOpensResult = editOpensResult,
    precalculator = precalculator
)

package app.fuel.feature.session

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.network.common.NetworkError
import app.fuel.network.weather.ForecastCoverage

/** Cause d'échec de « Récupérer la météo » : jamais bloquante, la saisie manuelle reste possible (HYD-2 CA2). */
enum class WeatherFailure(@StringRes val messageRes: Int) {
    START_TIME_NEEDED(R.string.weather_error_start_time),
    PERMISSION_DENIED(R.string.weather_error_permission),
    NO_LOCATION(R.string.weather_error_location),
    NO_NETWORK(R.string.weather_error_network),
    TIMEOUT(R.string.weather_error_timeout),

    /** Départ au-delà de l'horizon de prévision (16 jours). */
    OUT_OF_RANGE(R.string.weather_error_out_of_range),

    /** Départ passé de plus d'une heure (BUG-022). */
    PAST_START(R.string.weather_error_past_start),

    /** Le service a répondu sans valeur pour ce créneau. */
    NO_FORECAST(R.string.weather_error_no_forecast),

    /** Départ modifié pendant la récupération : prévision ignorée (BUG-020). */
    DEPARTURE_CHANGED(R.string.weather_departure_changed),

    /** Seule la durée a changé pendant la récupération (R2 de BUG-033). */
    DURATION_CHANGED(R.string.weather_duration_changed),
    SERVICE(R.string.weather_error_service);

    companion object {
        fun of(error: NetworkError): WeatherFailure = when (error) {
            NetworkError.NoNetwork -> NO_NETWORK
            NetworkError.Timeout -> TIMEOUT
            NetworkError.NoData -> NO_FORECAST
            else -> SERVICE
        }

        /** Départ hors horizon, détecté avant de chercher la position (R7) ; `null` si couvert. */
        fun of(coverage: ForecastCoverage): WeatherFailure? = when (coverage) {
            ForecastCoverage.COVERED -> null
            ForecastCoverage.PAST -> PAST_START
            ForecastCoverage.TOO_FAR -> OUT_OF_RANGE
        }
    }
}

/** État du bouton « Récupérer la météo ». */
sealed interface WeatherFetch {
    data object Idle : WeatherFetch

    data object Loading : WeatherFetch

    data class Failed(val failure: WeatherFailure) : WeatherFetch
}

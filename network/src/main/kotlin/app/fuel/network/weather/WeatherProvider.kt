package app.fuel.network.weather

import app.fuel.network.common.NetworkResult
import java.time.Instant

/** Prévision retenue pour l'heure de départ d'une séance (HYD-2). */
data class WeatherForecast(
    /** Température à 2 m, en °C. */
    val temperatureCelsius: Double,
    /** Humidité relative à 2 m, en % ; `null` si le service ne la fournit pas pour ce créneau. */
    val relativeHumidityPercent: Double?,
    /** Début du créneau horaire de prévision retenu (heure ronde la plus proche du départ). */
    val forecastTime: Instant
)

/** Position d'un départ par rapport à l'horizon de prévision du fournisseur. */
enum class ForecastCoverage {
    COVERED,

    /** Départ trop ancien (plus d'une heure dans le passé pour Open-Meteo). */
    PAST,

    /** Départ au-delà de l'horizon (16 jours pour Open-Meteo). */
    TOO_FAR
}

/** Fournisseur de météo remplaçable (ADR 005). L'appel n'est jamais bloquant pour la saisie (HYD-2 CA2, R8). */
interface WeatherProvider {
    /** Lien de la source, à afficher avec l'attribution (licence CC BY 4.0 pour Open-Meteo). */
    val attributionUrl: String

    /**
     * Le départ [startAt] est-il dans l'horizon de prévision ? Vérifiable avant de chercher la position (R7) ;
     * [forecastAt] répond `NoData` sans appel hors horizon.
     */
    fun coverage(startAt: Instant): ForecastCoverage = ForecastCoverage.COVERED

    /**
     * Température et humidité prévues à [latitude]/[longitude] pour [startAt].
     * Les coordonnées sont arrondies (~1 km) avant envoi et ne sont conservées nulle part (HYD-2 CA3).
     */
    suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant): NetworkResult<WeatherForecast>
}

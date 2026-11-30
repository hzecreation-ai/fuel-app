package app.fuel.network.weather

import app.fuel.network.common.NetworkResult
import java.time.Duration
import java.time.Instant

/**
 * Prévision retenue pour une séance (HYD-2) : sur la fenêtre départ → fin (BUG-033), ou pour l'heure de départ
 * seule (durée nulle).
 *
 * Valeurs représentatives (choix BUG-033, à valider PO/porteur) : [temperatureCelsius] et [relativeHumidityPercent]
 * sont des **moyennes horaires pondérées** par la part de la fenêtre couverte par chaque créneau ; elles servent aux
 * besoins. L'avertissement chaleur s'appuie sur l'heure la plus chaude ([peakTemperatureCelsius],
 * [peakRelativeHumidityPercent]).
 */
data class WeatherForecast(
    /** Température à 2 m, en °C (moyenne pondérée sur la fenêtre). */
    val temperatureCelsius: Double,
    /** Humidité relative à 2 m, en % (moyenne pondérée) ; `null` si le service ne la fournit pas. */
    val relativeHumidityPercent: Double?,
    /** Premier créneau horaire retenu (heure ronde la plus proche du départ). */
    val forecastTime: Instant,
    /** Température la plus basse des créneaux de la fenêtre. */
    val minTemperatureCelsius: Double = temperatureCelsius,
    /** Température la plus haute des créneaux de la fenêtre (heure la plus chaude). */
    val peakTemperatureCelsius: Double = temperatureCelsius,
    /** Humidité à l'heure la plus chaude ; `null` si inconnue. */
    val peakRelativeHumidityPercent: Double? = relativeHumidityPercent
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
     * Comme [coverage], pour toute la fenêtre [startAt] → [startAt] + [duration] : `TOO_FAR` aussi quand la part de
     * la séance dans l'horizon est trop faible pour une prévision (BUG-047), sans position ni requête.
     */
    fun coverage(startAt: Instant, duration: Duration): ForecastCoverage = coverage(startAt)

    /**
     * Température et humidité prévues à [latitude]/[longitude] pour [startAt].
     * Les coordonnées sont arrondies (~1 km) avant envoi et ne sont conservées nulle part (HYD-2 CA3).
     */
    suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant): NetworkResult<WeatherForecast>

    /**
     * Prévision sur toute la fenêtre [startAt] → [startAt] + [duration] (BUG-033 CA2). L'horizon ([coverage]) est
     * jugé sur le départ. Par défaut (fournisseur sans prévision horaire) : la valeur du départ.
     */
    suspend fun forecastFor(
        latitude: Double,
        longitude: Double,
        startAt: Instant,
        duration: Duration
    ): NetworkResult<WeatherForecast> = forecastAt(latitude, longitude, startAt)
}

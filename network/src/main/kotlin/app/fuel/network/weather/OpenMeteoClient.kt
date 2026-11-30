package app.fuel.network.weather

import app.fuel.network.common.HttpClientFactory
import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import app.fuel.network.common.safeGet
import io.ktor.client.HttpClient
import io.ktor.client.request.parameter
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Client Open-Meteo (ADR 005, architecture §8.2) — sans clé, usage non commercial, CC BY 4.0.
 *
 * Requête (vérifiée le 25/11/2026 sur https://open-meteo.com/en/docs et en appel réel) :
 * `GET /v1/forecast?latitude&longitude&hourly=temperature_2m,relative_humidity_2m&timezone=GMT
 * &timeformat=unixtime&past_hours=1&forecast_hours=N`.
 * - `timezone=GMT` + `timeformat=unixtime` : créneaux aux heures rondes UTC, comparés directement à l'heure
 *   de départ, sans conversion de fuseau ni piège de changement d'heure. Avec `timezone=auto`, les créneaux
 *   suivent les heures rondes **locales** et tombent à :30 / :45 UTC en Inde ou au Népal (BUG-021, vérifié le
 *   25/11/2026). Par sécurité, le créneau retenu est le plus proche du départ à ±30 min, quel que soit le fuseau.
 * - `forecast_hours` (0 à 384 = 16 jours) compte depuis l'heure courante : on ne demande que les heures
 *   utiles jusqu'au départ, au lieu de 16 jours entiers.
 */
class OpenMeteoClient(
    private val httpClient: HttpClient,
    private val clock: Clock = Clock.systemUTC(),
    private val baseUrl: String = BASE_URL
) : WeatherProvider {
    override val attributionUrl: String = ATTRIBUTION_URL

    override fun coverage(startAt: Instant): ForecastCoverage {
        val hoursAhead = hoursAhead(startAt)
        return when {
            hoursAhead < -PAST_HOURS -> ForecastCoverage.PAST
            hoursAhead >= MAX_FORECAST_HOURS -> ForecastCoverage.TOO_FAR
            else -> ForecastCoverage.COVERED
        }
    }

    override fun coverage(startAt: Instant, duration: Duration): ForecastCoverage {
        val onStart = coverage(startAt)
        if (onStart != ForecastCoverage.COVERED || duration.isNegative || duration.isZero) return onStart
        // Dernier créneau disponible : heure courante + 383 h, valable jusqu'à sa demi-heure suivante (BUG-047).
        val horizonEnd = clock.instant().truncatedTo(ChronoUnit.HOURS)
            .plus(Duration.ofHours(MAX_FORECAST_HOURS - 1))
            .plus(HALF_HOUR)
        val endAt = startAt.plus(duration)
        val inside = Duration.between(startAt, minOf(endAt, horizonEnd)).toMillis().coerceAtLeast(0)
        return if (inside < duration.toMillis() * WeatherWindow.MIN_COVERED_SHARE) {
            ForecastCoverage.TOO_FAR
        } else {
            ForecastCoverage.COVERED
        }
    }

    /** Heures entre l'heure courante et l'heure ronde la plus proche du départ (10 h 40 ⇒ 11 h). */
    private fun hoursAhead(startAt: Instant): Long {
        val currentHour = clock.instant().truncatedTo(ChronoUnit.HOURS)
        val target = startAt.plus(HALF_HOUR).truncatedTo(ChronoUnit.HOURS)
        return Duration.between(currentHour, target).toHours()
    }

    override suspend fun forecastAt(
        latitude: Double,
        longitude: Double,
        startAt: Instant
    ): NetworkResult<WeatherForecast> = forecastFor(latitude, longitude, startAt, Duration.ZERO)

    override suspend fun forecastFor(
        latitude: Double,
        longitude: Double,
        startAt: Instant,
        duration: Duration
    ): NetworkResult<WeatherForecast> {
        if (!latitude.isFinite() || latitude !in -90.0..90.0 || !longitude.isFinite() || longitude !in -180.0..180.0) {
            return NetworkResult.Failure(NetworkError.InvalidRequest)
        }
        // Départ passé ou trop lointain (BUG-022), ou séance surtout au-delà de l'horizon (BUG-047) : aucune requête.
        val window = if (duration.isNegative) Duration.ZERO else duration
        if (coverage(startAt, window) != ForecastCoverage.COVERED) return NetworkResult.Failure(NetworkError.NoData)
        val endAt = startAt.plus(window)
        // +1 pour inclure le dernier créneau de la fenêtre (l'heure courante est l'indice 0), +1 de marge d'horloge.
        val forecastHours = (hoursAhead(endAt) + 2).coerceIn(1, MAX_FORECAST_HOURS)

        return httpClient.safeGet(
            url = baseUrl,
            block = {
                parameter("latitude", roundCoordinate(latitude))
                parameter("longitude", roundCoordinate(longitude))
                parameter("hourly", "temperature_2m,relative_humidity_2m")
                parameter("timezone", "GMT")
                parameter("timeformat", "unixtime")
                parameter("past_hours", PAST_HOURS)
                parameter("forecast_hours", forecastHours)
            }
        ) { body -> pick(HttpClientFactory.json.decodeFromString<ForecastResponse>(body), startAt, endAt) }
    }

    private fun pick(response: ForecastResponse, startAt: Instant, endAt: Instant): NetworkResult<WeatherForecast> {
        val hourly = response.hourly ?: return NetworkResult.Failure(NetworkError.InvalidResponse)
        val size = hourly.time.size
        if (hourly.temperature.size != size || hourly.humidity.size != size) {
            return NetworkResult.Failure(NetworkError.InvalidResponse)
        }
        val slots = hourly.time.indices.map {
            HourlySlot(hourly.time[it], hourly.temperature[it], hourly.humidity[it]?.takeIf { h -> h in 0.0..100.0 })
        }
        return if (endAt == startAt) atStart(slots, startAt.epochSecond) else WeatherWindow.of(slots, startAt, endAt)
    }

    /** Départ seul : créneau le plus proche, à ±30 min au plus (le plus tôt en cas d'égalité). */
    private fun atStart(slots: List<HourlySlot>, start: Long): NetworkResult<WeatherForecast> {
        val slot = slots
            .filter { abs(it.time - start) <= HALF_HOUR.seconds }
            .minByOrNull { abs(it.time - start) }
            ?: return NetworkResult.Failure(NetworkError.NoData)
        // Les derniers créneaux de l'horizon peuvent être `null` (modèles pas encore disponibles).
        val temperature = slot.temperature ?: return NetworkResult.Failure(NetworkError.NoData)
        return NetworkResult.Success(WeatherForecast(temperature, slot.humidity, Instant.ofEpochSecond(slot.time)))
    }

    @Serializable
    internal data class ForecastResponse(val hourly: Hourly? = null)

    @Serializable
    internal data class Hourly(
        val time: List<Long>,
        @SerialName("temperature_2m") val temperature: List<Double?>,
        @SerialName("relative_humidity_2m") val humidity: List<Double?>
    )

    companion object {
        const val BASE_URL = "https://api.open-meteo.com/v1/forecast"

        /** Lien affiché avec « Données météo : Open-Meteo.com » (texte dans les ressources de `:app`). */
        const val ATTRIBUTION_URL = "https://open-meteo.com/"

        /** Horizon maximal accepté par `forecast_hours` (16 jours). */
        const val MAX_FORECAST_HOURS = 384L

        /** Un départ jusqu'à une heure dans le passé reste prévisible (séance déjà lancée). */
        const val PAST_HOURS = 1L

        private val HALF_HOUR: Duration = Duration.ofMinutes(30)

        /** Arrondi à 2 décimales (~1 km) : la position exacte ne quitte jamais le téléphone (HYD-2 CA3). */
        internal fun roundCoordinate(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
    }
}

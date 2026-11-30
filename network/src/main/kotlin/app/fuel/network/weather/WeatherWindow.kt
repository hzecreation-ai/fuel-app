package app.fuel.network.weather

import app.fuel.network.common.NetworkError
import app.fuel.network.common.NetworkResult
import java.time.Instant
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Créneau horaire d'une prévision (début en secondes UTC) ; humidité `null` si absente ou hors 0–100 %. */
internal data class HourlySlot(val time: Long, val temperature: Double?, val humidity: Double?)

/**
 * Valeurs représentatives d'une fenêtre départ → fin (BUG-033 CA2). Pure, testée sans réseau.
 *
 * Choix (à valider par le PO et le porteur, fiche BUG-033) :
 * - chaque valeur horaire vaut pour l'heure centrée sur son créneau (t − 30 min ; t + 30 min) ; son **poids** est la
 *   durée de cette heure comprise dans la fenêtre. Ex. 10:00 → 12:30 : 10 h pèse 30 min, 11 h et 12 h 60 min chacun,
 *   13 h 0 ;
 * - température et humidité retenues pour les besoins = **moyennes pondérées** ;
 * - min et max des créneaux de la fenêtre pour l'affichage (« 18–24 °C ») ; l'heure la plus chaude (température et
 *   humidité de ce créneau) sert à l'avertissement chaleur ;
 * - créneaux absents ou `null` (fin d'horizon) ignorés tant qu'ils laissent au moins la moitié de la fenêtre
 *   couverte ; sinon `NoData` (une moyenne sur une petite partie de la séance serait trompeuse).
 */
internal object WeatherWindow {
    private const val HALF_HOUR_SECONDS = 1800L

    /** Part minimale de la séance couverte par des créneaux connus (sinon `NoData`). */
    const val MIN_COVERED_SHARE = 0.5

    fun of(slots: List<HourlySlot>, startAt: Instant, endAt: Instant): NetworkResult<WeatherForecast> {
        val start = startAt.epochSecond
        val end = endAt.epochSecond
        val window = (end - start).coerceAtLeast(1)
        val weighted = slots
            .filter { it.temperature != null }
            .map { it to overlap(it.time, start, end) }
            .filter { (_, weight) -> weight > 0 }
            .sortedBy { (slot, _) -> slot.time }
        val covered = weighted.sumOf { (_, weight) -> weight }
        if (weighted.isEmpty() || covered < window * MIN_COVERED_SHARE) {
            return NetworkResult.Failure(NetworkError.NoData)
        }
        val temperature = weighted.sumOf { (slot, weight) -> requireNotNull(slot.temperature) * weight } / covered
        val withHumidity = weighted.filter { (slot, _) -> slot.humidity != null }
        val humidityWeight = withHumidity.sumOf { (_, weight) -> weight }
        val humidity = if (humidityWeight > 0) {
            withHumidity.sumOf { (slot, weight) -> requireNotNull(slot.humidity) * weight } / humidityWeight
        } else {
            null
        }
        val hottest = weighted.maxBy { (slot, _) -> requireNotNull(slot.temperature) }.first
        return NetworkResult.Success(
            WeatherForecast(
                temperatureCelsius = round1(temperature),
                relativeHumidityPercent = humidity?.let { it.roundToLong().toDouble() },
                forecastTime = Instant.ofEpochSecond(weighted.first().first.time),
                minTemperatureCelsius = weighted.minOf { (slot, _) -> requireNotNull(slot.temperature) },
                peakTemperatureCelsius = requireNotNull(hottest.temperature),
                peakRelativeHumidityPercent = hottest.humidity
            )
        )
    }

    /** Secondes de l'heure centrée sur [time] comprises dans [start] → [end]. */
    private fun overlap(time: Long, start: Long, end: Long): Long =
        max(0L, min(time + HALF_HOUR_SECONDS, end) - max(time - HALF_HOUR_SECONDS, start))

    private fun round1(value: Double): Double = (value * 10).roundToLong() / 10.0
}

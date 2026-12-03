package app.fuel.feature.session

import app.fuel.domain.ForecastWindow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Textes de « Météo prévue de 10:00 à 12:30 : 18–24 °C, 60 % » (BUG-033 CA3). */
data class ForecastWindowSummary(val from: String, val to: String, val temperatures: String, val humidity: String?)

/** Heures dans le fuseau [zone] ; écart arrondi au degré (« 18–24 », une seule valeur s'il n'y a pas d'écart). */
fun ForecastWindow.summary(zone: ZoneId): ForecastWindowSummary {
    val time = DateTimeFormatter.ofPattern("HH:mm")
    val low = minTemperatureCelsius?.let { SessionFormat.number(it) }
    val high = maxTemperatureCelsius?.let { SessionFormat.number(it) }
    val temperatures = when {
        low == null || high == null -> meanTemperatureCelsius?.let { SessionFormat.number(it, 1) }.orEmpty()
        low == high -> low
        else -> "$low–$high"
    }
    return ForecastWindowSummary(
        from = Instant.ofEpochMilli(startMillis).atZone(zone).format(time),
        to = Instant.ofEpochMilli(endMillis).atZone(zone).format(time),
        temperatures = temperatures,
        humidity = humidityPercent?.let { SessionFormat.number(it) }
    )
}

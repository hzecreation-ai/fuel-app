package app.fuel.feature.session

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.EDITABLE_SESSION_STATUSES
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.WeatherSource
import app.fuel.feature.session.SessionForm.Companion.formatDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Séance enregistrée encore modifiable (ticket 023, CA4) : prévue, ni démarrée ni terminée. */
val SessionEntity.editable: Boolean get() = status in EDITABLE_SESSION_STATUSES

/**
 * Nature d'une modification d'une séance enregistrée (ticket 023, CA3), selon ce qui diffère de l'instantané.
 */
enum class SessionChange {
    /** Rien n'a changé. */
    NONE,

    /** Seuls le jour / l'heure de départ ont changé : cibles, plan et horaires relatifs inchangés. */
    START_ONLY,

    /** Durée, intensité, sport, météo, parcours ou profil : les cibles changent, horaires à recalculer. */
    TARGETS
}

object SessionEditing {
    /**
     * [request] / [startAtMillis] : nouveau calcul ; [record] : ce qui est enregistré. L'entrée moteur complète
     * (dont la météo et le profil utilisé) détermine les cibles : toute différence les change.
     */
    fun changeOf(record: SavedSessionRecord, request: SessionRequest, startAtMillis: Long): SessionChange = when {
        request != record.request -> SessionChange.TARGETS
        startAtMillis != record.startAtMillis -> SessionChange.START_ONLY
        else -> SessionChange.NONE
    }

    /** Entrée moteur figée dans la séance ; à défaut (JSON illisible), reconstruite depuis les colonnes. */
    fun storedRequest(session: SessionEntity): SessionRequest = runCatching {
        PersistenceJson.decodeFromString(SessionRequest.serializer(), session.inputsJson)
    }.getOrNull() ?: SessionRequest(
        sport = session.sport,
        intensityMode = session.intensityMode,
        durationMinutes = session.durationMin.toDouble(),
        intensityFactor = session.intensityValue1.takeIf { session.intensityMode == IntensityMode.IF },
        averagePowerWatts = session.intensityValue1.takeIf { session.intensityMode == IntensityMode.POWER_VI },
        variabilityIndex = session.intensityValue2,
        rpe = session.intensityValue1?.toInt().takeIf { session.intensityMode == IntensityMode.RPE },
        level = session.intensityLevel,
        distanceKm = session.distanceKm,
        elevationGainM = session.elevationGainM,
        temperatureCelsius = session.tempC,
        relativeHumidityPercent = session.humidityPct
    )

    /**
     * Formulaire pré-rempli avec **toutes** les valeurs de la séance (CA1) : sport, jour et heure de départ, durée,
     * mode et intensité, parcours trail, température / humidité (source météo conservée), travail prévu et origine
     * Intervals.icu (CA5). Le travail prévu reste lié à la durée et à l'intensité actuelles : les modifier l'efface
     * (règle BUG-024). Jour de départ autre qu'aujourd'hui / demain (passé ou plus tard) : date précise.
     *
     * [hasFtp] : un mode puissance n'est gardé que si le profil a encore une FTP (sinon mode par défaut du sport).
     */
    fun formOf(session: SessionEntity, hasFtp: Boolean, now: Instant, zone: ZoneId): SessionForm {
        val request = storedRequest(session)
        val start = Instant.ofEpochMilli(session.plannedStartAt).atZone(zone)
        val today = now.atZone(zone).toLocalDate()
        val date = start.toLocalDate()
        val duration = request.durationMinutes?.let { Math.round(it).toInt() }
        val base = SessionForm(
            sport = request.sport,
            intensityMode = request.intensityMode,
            startDay = if (date == today.plusDays(1)) StartDay.TOMORROW else StartDay.TODAY,
            startDateIso = date.takeIf { it != today && it != today.plusDays(1) }?.toString(),
            startTimeText = start.toLocalTime().format(TIME_FORMAT),
            durationHoursText = duration?.let { (it / MINUTES_PER_HOUR).toString() }.orEmpty(),
            durationMinutesText = duration?.let { (it % MINUTES_PER_HOUR).toString() }.orEmpty(),
            intensityFactorText = request.intensityFactor?.let(::formatDecimal).orEmpty(),
            averagePowerText = request.averagePowerWatts?.let(::formatDecimal).orEmpty(),
            variabilityIndexText = request.variabilityIndex?.let(::formatDecimal).orEmpty(),
            rpe = request.rpe ?: SessionForm.DEFAULT_RPE,
            level = request.level ?: SessionForm().level,
            distanceText = request.distanceKm?.let(::formatDecimal).orEmpty(),
            elevationText = request.elevationGainM?.let(::formatDecimal).orEmpty(),
            temperatureText = request.temperatureCelsius?.let(::formatDecimal).orEmpty(),
            humidityText = request.relativeHumidityPercent?.let(::formatDecimal).orEmpty(),
            plannedWorkJoules = request.plannedWorkJoules,
            blocksAveragePowerWatts = request.blocksAveragePowerWatts,
            origin = SessionOriginInfo(session.origin, session.originExternalId, session.originName)
        ).withSport(request.sport, hasFtp)
        val auto = session.weatherSource == WeatherSource.AUTO
        return base.copy(
            weatherFromForecast = auto,
            // Prévision liée au départ et à la durée enregistrés : les changer la rend « plus AUTO » (BUG-019, BUG-033).
            forecastDeparture = base.weatherWindowKey.takeIf { auto },
            // Heure la plus chaude gardée dans l'entrée moteur, avec les valeurs qu'elle accompagne : même entrée tant
            // que rien ne change (BUG-033, BUG-044).
            forecastPeakTemperature = request.peakTemperatureCelsius,
            forecastPeakHumidity = request.peakRelativeHumidityPercent,
            // Fenêtre affichée reconstruite (R1) : l'écart horaire n'est pas enregistré, la moyenne est affichée.
            forecastWindow = ForecastWindow(
                startMillis = session.plannedStartAt,
                endMillis = base.endAtMillis(session.plannedStartAt),
                minTemperatureCelsius = null,
                maxTemperatureCelsius = null,
                humidityPercent = request.relativeHumidityPercent,
                meanTemperatureCelsius = request.temperatureCelsius
            ).takeIf { auto && request.temperatureCelsius != null },
            plannedWorkBasis = base.plannedWorkJoules?.let { base.intensityBasis }
        )
    }

    private const val MINUTES_PER_HOUR = 60
    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}

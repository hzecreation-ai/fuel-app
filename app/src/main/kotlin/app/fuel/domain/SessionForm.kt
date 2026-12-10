package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.network.weather.WeatherForecast
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable

/** Jour de départ proposé (la séance se prépare la veille ou le jour même). */
enum class StartDay { TODAY, TOMORROW }

/** Champs de la saisie, dans l'ordre de l'écran (premier champ en erreur, BUG-016). */
enum class SessionField {
    START_TIME,
    DURATION,
    DISTANCE,
    ELEVATION,
    INTENSITY_FACTOR,
    AVERAGE_POWER,
    VARIABILITY_INDEX,
    TEMPERATURE,
    HUMIDITY,

    /** Température de l'eau (sport d'eau, ticket 084-e) : dans « Conditions de l'eau », à la place de la météo. */
    WATER_TEMPERATURE
}

/**
 * Prévision affichée sous la météo (BUG-033 CA3) : fenêtre départ → fin, écart des températures horaires, humidité
 * moyenne. Les champs du formulaire gardent les moyennes (valeurs utilisées par le calcul).
 */
@Serializable
data class ForecastWindow(
    val startMillis: Long,
    val endMillis: Long,
    /** Écart des températures horaires ; `null` pour une séance rouverte (non enregistré, R1) : moyenne affichée. */
    val minTemperatureCelsius: Double?,
    val maxTemperatureCelsius: Double?,
    val humidityPercent: Double?,
    val meanTemperatureCelsius: Double? = null
)

/** Problème de format d'un champ (les bornes sont vérifiées par le moteur, cf. [fieldOf]). */
enum class FieldIssue { REQUIRED, INVALID }

/**
 * Valeurs pré-remplies (ticket 018, séance Intervals.icu ; ou autre point d'entrée). Tout reste modifiable.
 * Les champs `null` gardent la valeur par défaut du formulaire.
 */
data class SessionPrefill(
    val sport: Sport? = null,
    val startAtMillis: Long? = null,
    val durationMinutes: Int? = null,
    val intensityMode: IntensityMode? = null,
    val intensityFactor: Double? = null,
    val averagePowerWatts: Double? = null,
    val variabilityIndex: Double? = null,
    val rpe: Int? = null,
    val level: IntensityLevel? = null,
    val distanceKm: Double? = null,
    val elevationGainM: Double? = null,
    val plannedWorkJoules: Double? = null,
    /** Puissance moyenne déduite des blocs (ticket 096) : [plannedWorkJoules] en vient ; `null` sinon. */
    val blocksAveragePowerWatts: Double? = null,
    val origin: SessionOriginInfo = SessionOriginInfo(),
    /** Heure de [startAtMillis] mise par défaut (événement sans heure, BUG-033) : à signaler. */
    val startTimeDefaulted: Boolean = false,
    /**
     * BUG-159 : « Planifier » d'un jour vide (082) : seul le jour de [startAtMillis] compte, l'heure est à saisir (champ
     * vide, « obligatoire » tant qu'il l'est), comme une séance Intervals.icu sans heure (BUG-154), avec sa propre aide.
     */
    val askStartTime: Boolean = false,
    /**
     * Lieu de nage (ticket 084-h, séance Intervals.icu `Swim` ou `OpenWaterSwim`) ; appliqué après le sport et
     * seulement s'il est proposé par celui-ci. Ravitaillement jamais pré-rempli (faux), eau à sa valeur par défaut.
     */
    val waterVenue: WaterVenue? = null
)

/**
 * Saisie d'une nouvelle séance (texte brut). Pure : aucune dépendance Android, testable sur la JVM.
 *
 * Températures et humidité : saisies à la main au MVP ([weatherSource] `MANUAL`) ; le ticket 011 les remplira
 * depuis la météo via [withWeather] (`AUTO`). Vides ⇒ valeurs par défaut du moteur, signalées en hypothèse.
 *
 * Sport d'eau (`Sport.waterVenues` non vide, ticket 084-e) : pas de météo de l'air ([usesAirWeather] faux) mais un
 * lieu de nage ([waterVenue]), un ravitaillement déclaré ([feedSupport], seulement là où le lieu le permet) et un
 * réglage facultatif de l'eau ([waterTemperatureText], [wetsuit] ; vides ⇒ valeur par défaut du moteur). Changer de
 * sport remet ces champs à zéro ([withSport]) ; un sport à terre ne les envoie jamais au moteur ([toRequest]).
 */
@Serializable
data class SessionForm(
    val sport: Sport = Sport.CYCLING,
    val intensityMode: IntensityMode = IntensityMode.LEVEL,
    val startDay: StartDay = StartDay.TODAY,
    val startTimeText: String = "",
    val durationHoursText: String = "",
    val durationMinutesText: String = "",
    val intensityFactorText: String = "",
    val averagePowerText: String = "",
    val variabilityIndexText: String = "",
    val rpe: Int = DEFAULT_RPE,
    val level: IntensityLevel = IntensityLevel.EASY,
    val distanceText: String = "",
    val elevationText: String = "",
    val temperatureText: String = "",
    val humidityText: String = "",
    val weatherFromForecast: Boolean = false,
    val plannedWorkJoules: Double? = null,
    /** Puissance moyenne déduite des blocs Intervals.icu, d'où vient [plannedWorkJoules] (ticket 096) ; sinon `null`. */
    val blocksAveragePowerWatts: Double? = null,
    val origin: SessionOriginInfo = SessionOriginInfo(),
    /** Départ (jour + heure lue) pour lequel la prévision a été récupérée (BUG-019) ; `null` sans prévision. */
    val forecastDeparture: String? = null,
    /**
     * Date de départ précise (ISO `AAAA-MM-JJ`) quand elle est au-delà de demain : séance Intervals.icu des
     * 7 prochains jours (ticket 018). Prioritaire sur [startDay] ; choisir « Aujourd'hui » / « Demain » l'efface.
     */
    val startDateIso: String? = null,
    /** Durée et intensité au moment du pré-remplissage du travail prévu (BUG-024) ; voir [plannedWorkJoulesInUse]. */
    val plannedWorkBasis: String? = null,
    /** Fenêtre et écart de la prévision affichés (« Météo prévue de 10:00 à 12:30 : 18–24 °C, 60 % », BUG-033). */
    val forecastWindow: ForecastWindow? = null,
    /** Heure la plus chaude de la prévision : avertissement chaleur (BUG-033 CA2). */
    val forecastPeakTemperature: Double? = null,
    val forecastPeakHumidity: Double? = null,
    /**
     * Heure de départ inconnue (séance Intervals.icu à date seule, BUG-033 CA1) : texte laissé dans le champ au
     * pré-remplissage (vide depuis BUG-154, l'heure est demandée) ; l'aide reste affichée tant que [startTimeText]
     * le garde.
     */
    val defaultedStartTimeText: String? = null,
    /** BUG-159 : heure demandée pour un jour choisi sur l'accueil (aide « Indique ton heure de départ. »). */
    val startTimeAsked: Boolean = false,
    /** Lieu de nage choisi (ticket 084-e) ; `null` à terre. Lu par [venue], qui garde un lieu proposé par le sport. */
    val waterVenue: WaterVenue? = null,
    /** Température de l'eau saisie (texte brut, facultative : vide ⇒ valeur par défaut du moteur). */
    val waterTemperatureText: String = "",
    /** Combinaison isothermique portée (facultatif, faux par défaut). */
    val wetsuit: Boolean = false,
    /** Ravitaillement prévu (accompagnateur, bateau, ponton) ; envoyé seulement si [venue] le permet. */
    val feedSupport: Boolean = false
) {
    /** Sport à terre : la météo de l'air compte ; sport d'eau (variantes au catalogue) : seule l'eau compte. */
    val usesAirWeather: Boolean get() = sport.waterVenues.isEmpty()

    /** Lieu de nage retenu : celui choisi s'il est proposé par le sport, sinon le lieu par défaut ; `null` à terre. */
    val venue: WaterVenue? get() = waterVenue?.takeIf { it in sport.waterVenues } ?: defaultVenue(sport)

    /** L'interrupteur « Ravitaillement prévu » s'affiche (eau libre) : lu sur le lieu, jamais sur le sport. */
    val feedSupportOffered: Boolean get() = venue?.feedSupportPossible == true

    /** Réglage de l'eau saisi (température ou combinaison) : sinon, la valeur par défaut est affichée. */
    val waterSettingsCustom: Boolean get() = waterTemperatureText.isNotBlank() || wetsuit

    /** Choisit le lieu de nage ; un lieu sans ravitaillement possible (piscine) remet le ravitaillement à faux. */
    fun withWaterVenue(newVenue: WaterVenue): SessionForm =
        copy(waterVenue = newVenue, feedSupport = feedSupport && newVenue.feedSupportPossible)

    /** « Revenir à la valeur par défaut » : vide la température de l'eau et coupe la combinaison. */
    fun withDefaultWater(): SessionForm = copy(waterTemperatureText = "", wetsuit = false)

    /** Heure de départ toujours à saisir (séance Intervals.icu à date seule, BUG-154). */
    val startTimeDefaulted: Boolean
        get() = defaultedStartTimeText != null && defaultedStartTimeText == startTimeText

    /**
     * Fenêtre de la prévision (départ + durée) sous une forme comparable : changer le départ **ou la durée** rend la
     * prévision périmée (BUG-019, BUG-033 CA3).
     */
    val weatherWindowKey: String get() = "$departureKey ${parseDuration().getOrNull()}"

    /** Ce dont dépend la cohérence du travail prévu : sport, mode, durée, IF, puissance moyenne, VI. */
    val intensityBasis: String
        get() = listOf(
            sport,
            intensityMode,
            durationHoursText,
            durationMinutesText,
            intensityFactorText,
            averagePowerText,
            variabilityIndexText
        )
            .joinToString("|")

    /**
     * Travail prévu (`joules` Intervals.icu) seulement tant que durée et intensité n'ont pas changé depuis le
     * pré-remplissage (BUG-024) : sinon il ne correspond plus à la séance saisie et fausserait l'énergie.
     */
    val plannedWorkJoulesInUse: Double?
        get() = plannedWorkJoules?.takeIf { plannedWorkBasis == intensityBasis }

    /** Date précise de départ, si elle est fixée ([startDateIso]). */
    val startDate: LocalDate? get() = startDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** Départ saisi, sous une forme comparable (jour + heure lue, insensible à « 7h » / « 07:00 »). */
    val departureKey: String get() = "${startDate ?: startDay.name} ${parseTime(startTimeText)}"

    /** Prévision récupérée pour un autre départ que celui saisi : valeurs gardées, mais plus `AUTO` (BUG-019). */
    val forecastOutdated: Boolean
        get() = weatherFromForecast && forecastDeparture != null && forecastDeparture != weatherWindowKey

    /** Prévision périmée parce que seule la durée a changé (message propre, R2 de BUG-033). */
    val forecastDurationOnlyChanged: Boolean
        get() = forecastOutdated && forecastDeparture?.let { departureOf(it) } == departureKey

    /**
     * Température saisie à la main : plus la prévision, donc ni fenêtre ni heure la plus chaude (BUG-033, BUG-044 :
     * le pic suit les valeurs de la prévision, pas la fraîcheur de la fenêtre).
     */
    fun withManualTemperature(text: String): SessionForm = copy(temperatureText = text).manualWeather()

    /** Humidité saisie à la main (voir [withManualTemperature]). */
    fun withManualHumidity(text: String): SessionForm = copy(humidityText = text).manualWeather()

    private fun manualWeather(): SessionForm = copy(
        weatherFromForecast = false,
        forecastWindow = null,
        forecastPeakTemperature = null,
        forecastPeakHumidity = null
    )

    val weatherSource: WeatherSource
        get() = when {
            temperatureText.isBlank() && humidityText.isBlank() -> WeatherSource.NONE
            weatherFromForecast && !forecastOutdated -> WeatherSource.AUTO
            else -> WeatherSource.MANUAL
        }

    /**
     * Change de sport en gardant un mode d'intensité disponible. Un **autre** sport vide les champs d'eau (le moteur
     * refuse eau et ravitaillement à terre, notes du 084-c) et propose le lieu par défaut d'un sport d'eau ; un sport
     * d'eau vide aussi la météo de l'air (ticket 084-e, CA4). Le même sport (profil modifié) ne change rien d'autre.
     */
    fun withSport(newSport: Sport, hasFtp: Boolean): SessionForm {
        val modes = availableModes(newSport, hasFtp)
        val mode = if (intensityMode in modes) intensityMode else defaultMode(newSport, hasFtp)
        val switched = copy(sport = newSport, intensityMode = mode)
        if (newSport == sport) return switched
        val dry = switched.copy(
            waterVenue = defaultVenue(newSport),
            waterTemperatureText = "",
            wetsuit = false,
            feedSupport = false
        )
        return if (dry.usesAirWeather) dry else dry.withoutAirWeather()
    }

    /** Plus de météo de l'air (sport d'eau) : champs vidés, prévision oubliée. */
    private fun withoutAirWeather(): SessionForm = copy(
        temperatureText = "",
        humidityText = "",
        weatherFromForecast = false,
        forecastDeparture = null,
        forecastWindow = null,
        forecastPeakTemperature = null,
        forecastPeakHumidity = null
    )

    /** Point d'insertion de la météo automatique (ticket 011) : prévision pour le départ actuellement saisi. */
    fun withWeather(temperatureCelsius: Double, relativeHumidityPercent: Double?): SessionForm = copy(
        temperatureText = formatDecimal(temperatureCelsius),
        humidityText = relativeHumidityPercent?.let(::formatDecimal).orEmpty(),
        weatherFromForecast = true,
        forecastDeparture = weatherWindowKey,
        forecastWindow = null,
        forecastPeakTemperature = null,
        forecastPeakHumidity = null
    )

    /**
     * Prévision sur la fenêtre [startMillis] → [endMillis] (BUG-033) : moyennes dans les champs (besoins), écart et
     * fenêtre pour l'affichage, heure la plus chaude pour l'avertissement chaleur.
     */
    fun withForecast(forecast: WeatherForecast, startMillis: Long, endMillis: Long): SessionForm =
        withWeather(forecast.temperatureCelsius, forecast.relativeHumidityPercent).copy(
            forecastWindow = ForecastWindow(
                startMillis = startMillis,
                endMillis = endMillis,
                minTemperatureCelsius = forecast.minTemperatureCelsius,
                maxTemperatureCelsius = forecast.peakTemperatureCelsius,
                humidityPercent = forecast.relativeHumidityPercent
            ),
            forecastPeakTemperature = forecast.peakTemperatureCelsius,
            forecastPeakHumidity = forecast.peakRelativeHumidityPercent
        )

    /** Fin de la séance (epoch ms) : départ + durée saisie (durée absente ⇒ départ seul). */
    fun endAtMillis(startMillis: Long): Long =
        startMillis + (parseDuration().getOrNull() ?: 0).toLong() * MILLIS_PER_MINUTE

    /** Ce qui ne doit pas avoir changé pendant une récupération de la météo pour en appliquer la réponse (BUG-020). */
    val weatherFetchKey: String
        get() = listOf(weatherWindowKey, temperatureText, humidityText, weatherFromForecast.toString())
            .joinToString("|")

    /** Trail : D+ saisi sans distance, donc inutilisé (message sous le champ, R8). */
    val elevationIgnored: Boolean
        get() = sport.supportsCourseEstimate && elevationText.isNotBlank() && distanceText.isBlank()

    /** Premier champ à corriger, dans l'ordre de l'écran (format, puis erreurs du moteur). */
    fun firstErrorField(engineErrors: List<InputError>): SessionField? {
        val fields = fieldIssues().keys + engineErrors.mapNotNull(::fieldOf)
        return fields.minByOrNull { it.ordinal }
    }

    /** Erreurs de format, champ par champ (vide si tout est lisible). */
    fun fieldIssues(): Map<SessionField, FieldIssue> = buildMap {
        if (parseTime(startTimeText) == null) {
            put(SessionField.START_TIME, if (startTimeText.isBlank()) FieldIssue.REQUIRED else FieldIssue.INVALID)
        }
        val duration = parseDuration()
        when {
            duration.isFailure -> put(SessionField.DURATION, FieldIssue.INVALID)

            duration.getOrNull() == null && !(sport.supportsCourseEstimate && distanceText.isNotBlank()) ->
                put(SessionField.DURATION, FieldIssue.REQUIRED)
        }
        if (sport.supportsPower && intensityMode == IntensityMode.IF) {
            checkDecimal(SessionField.INTENSITY_FACTOR, intensityFactorText, required = true)
        }
        if (sport.supportsPower && intensityMode == IntensityMode.POWER_VI) {
            checkDecimal(SessionField.AVERAGE_POWER, averagePowerText, required = true)
        }
        if (sport.supportsPower && intensityMode in SessionRequest.POWER_MODES) {
            checkDecimal(SessionField.VARIABILITY_INDEX, variabilityIndexText, required = false)
        }
        if (sport.supportsCourseEstimate) {
            checkDecimal(SessionField.DISTANCE, distanceText, required = false)
            checkDecimal(SessionField.ELEVATION, elevationText, required = false)
        }
        if (usesAirWeather) {
            checkDecimal(SessionField.TEMPERATURE, temperatureText, required = false, signed = true)
            checkDecimal(SessionField.HUMIDITY, humidityText, required = false)
        } else {
            // Signée : « -2 » est lisible, et c'est le moteur qui le refuse avec ses bornes (texte de son erreur).
            checkDecimal(SessionField.WATER_TEMPERATURE, waterTemperatureText, required = false, signed = true)
        }
    }

    private fun MutableMap<SessionField, FieldIssue>.checkDecimal(
        field: SessionField,
        text: String,
        required: Boolean,
        signed: Boolean = false
    ) {
        when {
            text.isBlank() -> if (required) put(field, FieldIssue.REQUIRED)
            parseDecimal(text, signed) == null -> put(field, FieldIssue.INVALID)
        }
    }

    /** Entrée du calcul, ou `null` si un champ est illisible ([fieldIssues] non vide). */
    fun toRequest(profile: UserProfile): SessionRequest? {
        if (fieldIssues().isNotEmpty()) return null
        val power = sport.supportsPower && intensityMode in SessionRequest.POWER_MODES
        val air = usesAirWeather
        val water = venue
        return SessionRequest(
            sport = sport,
            intensityMode = intensityMode,
            durationMinutes = parseDuration().getOrNull()?.toDouble(),
            ftpWatts = profile.ftpW?.toDouble()?.takeIf { power },
            intensityFactor = parseDecimal(intensityFactorText).takeIf { power && intensityMode == IntensityMode.IF },
            averagePowerWatts = parseDecimal(averagePowerText)
                .takeIf { power && intensityMode == IntensityMode.POWER_VI },
            variabilityIndex = parseDecimal(variabilityIndexText).takeIf { power },
            rpe = rpe.takeIf { intensityMode == IntensityMode.RPE },
            level = level.takeIf { intensityMode == IntensityMode.LEVEL },
            distanceKm = parseDecimal(distanceText).takeIf { sport.supportsCourseEstimate },
            elevationGainM = parseDecimal(elevationText)
                .takeIf { sport.supportsCourseEstimate && distanceText.isNotBlank() },
            temperatureCelsius = parseDecimal(temperatureText, signed = true).takeIf { air },
            relativeHumidityPercent = parseDecimal(humidityText).takeIf { air },
            sweatProfile = profile.sweatProfile,
            bodyMassKg = profile.weightKg,
            plannedWorkJoules = plannedWorkJoulesInUse.takeIf { power },
            blocksAveragePowerWatts = blocksAveragePowerWatts.takeIf { power && plannedWorkJoulesInUse != null },
            // Ticket 097 : le réglage ne concerne que le vélo avec puissance (la course garde sa matrice) ; ticket 084-f :
            // et tout sport dont les règles ont un plafond « intestin entraîné » (natation, 90 g/h au-delà de 2 h 30).
            trainedGut =
                (power || EngineParameters.DEFAULT.rulesFor(sport).trainedGutCarbSoftCapGramsPerHour != null) &&
                    profile.trainedGut,
            // Heure la plus chaude : seulement avec la prévision de la fenêtre saisie (décision du porteur, BUG-044) ;
            // départ ou durée modifiés ⇒ nouvelle prévision (relance, ou avant « Calculer »), sinon plus de pic.
            peakTemperatureCelsius = forecastPeakTemperature.takeIf { air && weatherSource == WeatherSource.AUTO },
            peakRelativeHumidityPercent = forecastPeakHumidity.takeIf { air && weatherSource == WeatherSource.AUTO },
            // Ticket 084-e : eau seulement pour un sport d'eau ; ravitaillement seulement là où il est possible.
            waterVenue = water,
            waterTemperatureCelsius = parseDecimal(waterTemperatureText, signed = true).takeIf { water != null },
            wetsuit = wetsuit && water != null,
            feedSupport = feedSupport && water?.feedSupportPossible == true
        )
    }

    /** Heure de départ (epoch ms) dans le fuseau [zone], à partir de [now]. */
    fun startAtMillis(now: Instant, zone: ZoneId): Long? {
        val time = parseTime(startTimeText) ?: return null
        val today = now.atZone(zone).toLocalDate()
        val day = startDate ?: if (startDay == StartDay.TOMORROW) today.plusDays(1) else today
        return ZonedDateTime.of(day, time, zone).toInstant().toEpochMilli()
    }

    /** Durée en minutes ; `null` si vide ; échec si illisible. */
    fun parseDuration(): Result<Int?> {
        if (durationHoursText.isBlank() && durationMinutesText.isBlank()) return Result.success(null)
        val hours = if (durationHoursText.isBlank()) 0 else durationHoursText.trim().toIntOrNullStrict()
        val minutes = if (durationMinutesText.isBlank()) 0 else durationMinutesText.trim().toIntOrNullStrict()
        if (hours == null || minutes == null) return Result.failure(IllegalArgumentException("duration"))
        return Result.success(hours * 60 + minutes)
    }

    companion object {
        const val DEFAULT_RPE: Int = 5

        /** Départ d'une clé de fenêtre ([weatherWindowKey] = départ + durée). */
        fun departureOf(windowKey: String): String = windowKey.substringBeforeLast(' ')
        private const val MILLIS_PER_MINUTE = 60_000L

        /**
         * Lieu de nage proposé par défaut pour [sport] : la première de ses variantes dans l'ordre de [WaterVenue]
         * (piscine, le cas le plus fréquent, maquette 084-a) ; `null` pour un sport à terre.
         */
        fun defaultVenue(sport: Sport): WaterVenue? = WaterVenue.entries.firstOrNull { it in sport.waterVenues }

        /** Modes proposés : IF et Pmoy + VI seulement pour le vélo avec une FTP dans le profil (CAL-1). */
        fun availableModes(sport: Sport, hasFtp: Boolean): List<IntensityMode> = if (sport.supportsPower && hasFtp) {
            listOf(IntensityMode.IF, IntensityMode.POWER_VI, IntensityMode.RPE, IntensityMode.LEVEL)
        } else {
            listOf(IntensityMode.LEVEL, IntensityMode.RPE)
        }

        fun defaultMode(sport: Sport, hasFtp: Boolean): IntensityMode =
            if (sport.supportsPower && hasFtp) IntensityMode.IF else IntensityMode.LEVEL

        /** Formulaire initial : sport principal du profil, départ au prochain quart d'heure. */
        fun initial(profile: UserProfile, now: Instant, zone: ZoneId): SessionForm {
            val sport = profile.mainSport ?: Sport.CYCLING
            val hasFtp = profile.ftpW != null
            val next = now.atZone(zone).toLocalTime().let { t ->
                val minutes = (t.hour * 60 + t.minute + 14) / 15 * 15
                LocalTime.of(minutes / 60 % 24, minutes % 60)
            }
            val rolledOver = next < now.atZone(zone).toLocalTime().withSecond(0).withNano(0)
            return SessionForm(
                sport = sport,
                intensityMode = defaultMode(sport, hasFtp),
                startDay = if (rolledOver) StartDay.TOMORROW else StartDay.TODAY,
                startTimeText = next.format(TIME_FORMAT),
                waterVenue = defaultVenue(sport)
            )
        }

        /**
         * Applique des valeurs pré-remplies (ticket 018) sur le formulaire initial. [askUnknownTime] (BUG-154) : une
         * séance à date seule laisse l'heure vide, à saisir ; `false` pour le pré-calcul de l'accueil (consultation
         * sans enregistrement, BUG-115), qui garde le départ par défaut.
         */
        fun SessionForm.prefilled(
            prefill: SessionPrefill,
            profile: UserProfile,
            now: Instant,
            zone: ZoneId,
            askUnknownTime: Boolean = true
        ): SessionForm {
            val hasFtp = profile.ftpW != null
            var form = this
            prefill.sport?.let { form = form.withSport(it, hasFtp) }
            // Après le sport, qui remet le lieu par défaut (piscine) ; un lieu que le sport ne propose pas est ignoré.
            prefill.waterVenue?.takeIf { it in form.sport.waterVenues }?.let { form = form.withWaterVenue(it) }
            prefill.intensityMode
                ?.takeIf { it in availableModes(form.sport, hasFtp) }
                ?.let { form = form.copy(intensityMode = it) }
            prefill.startAtMillis?.let { millis ->
                val start = Instant.ofEpochMilli(millis).atZone(zone)
                val today = now.atZone(zone).toLocalDate()
                val date = start.toLocalDate()
                form = form.copy(
                    startDay = if (date.isAfter(today)) StartDay.TOMORROW else StartDay.TODAY,
                    // Au-delà de demain (séance Intervals.icu de la semaine) : date précise (ticket 018).
                    startDateIso = date.takeIf { it.isAfter(today.plusDays(1)) }?.toString(),
                    startTimeText = start.toLocalTime().format(TIME_FORMAT)
                )
                // BUG-154 (décision du porteur, 02/12/2026) : date seule ⇒ champ heure vide, l'heure est demandée
                // (une heure inventée fausserait la météo et les horaires) ; 00:00 reste une vraie heure.
                if (prefill.askStartTime) {
                    // BUG-159 : jour choisi sur l'accueil, aucune heure inventée.
                    form = form.copy(startTimeText = "", defaultedStartTimeText = "", startTimeAsked = true)
                } else if (prefill.startTimeDefaulted && askUnknownTime) {
                    form = form.copy(startTimeText = "", defaultedStartTimeText = "")
                } else if (prefill.startTimeDefaulted) {
                    form = form.copy(defaultedStartTimeText = form.startTimeText)
                }
            }
            prefill.durationMinutes?.let {
                form = form.copy(durationHoursText = (it / 60).toString(), durationMinutesText = (it % 60).toString())
            }
            return form.copy(
                intensityFactorText = prefill.intensityFactor?.let(::formatDecimal) ?: form.intensityFactorText,
                averagePowerText = prefill.averagePowerWatts?.let(::formatDecimal) ?: form.averagePowerText,
                variabilityIndexText = prefill.variabilityIndex?.let(::formatDecimal) ?: form.variabilityIndexText,
                rpe = prefill.rpe ?: form.rpe,
                level = prefill.level ?: form.level,
                distanceText = prefill.distanceKm?.let(::formatDecimal) ?: form.distanceText,
                elevationText = prefill.elevationGainM?.let(::formatDecimal) ?: form.elevationText,
                plannedWorkJoules = prefill.plannedWorkJoules,
                blocksAveragePowerWatts = prefill.blocksAveragePowerWatts.takeIf { prefill.plannedWorkJoules != null },
                origin = prefill.origin
            ).let { it.copy(plannedWorkBasis = it.plannedWorkJoules?.let { _ -> it.intensityBasis }) }
        }

        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        private val TIME_REGEX = Regex("""^(\d{1,2})(?:[:hH.](\d{2})|[hH])$""")
        private val DECIMAL = Regex("""^\d+([.,]\d+)?$""")
        private val SIGNED_DECIMAL = Regex("""^-?\d+([.,]\d+)?$""")

        /** « 7:30 », « 07h30 », « 7.30 » → 07:30 ; « 7h » → 07:00 ; `null` si illisible. */
        fun parseTime(text: String): LocalTime? {
            val match = TIME_REGEX.matchEntire(text.trim()) ?: return null
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
            return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
        }

        /** Nombre décimal simple (virgule ou point) ; `null` si vide ou illisible. */
        fun parseDecimal(text: String, signed: Boolean = false): Double? {
            val trimmed = text.trim()
            val regex = if (signed) SIGNED_DECIMAL else DECIMAL
            if (!regex.matches(trimmed)) return null
            return trimmed.replace(',', '.').toDouble()
        }

        /** 0.7 → « 0,7 », 210.0 → « 210 ». */
        fun formatDecimal(value: Double): String =
            java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace('.', ',')

        private fun String.toIntOrNullStrict(): Int? = if (all { it.isDigit() } && length in 1..4) toInt() else null

        /** Champ concerné par une erreur du moteur (`null` : erreur générale, ex. FTP du profil). */
        fun fieldOf(error: InputError): SessionField? = when (error) {
            InputError.DURATION_NOT_POSITIVE, InputError.DURATION_TOO_LONG, InputError.DURATION_TOO_SHORT,
            InputError.DURATION_MISSING -> SessionField.DURATION

            InputError.INTENSITY_FACTOR_OUT_OF_RANGE -> SessionField.INTENSITY_FACTOR

            InputError.AVERAGE_POWER_NOT_POSITIVE -> SessionField.AVERAGE_POWER

            InputError.VARIABILITY_INDEX_BELOW_ONE,
            InputError.VARIABILITY_INDEX_OUT_OF_RANGE -> SessionField.VARIABILITY_INDEX

            InputError.DISTANCE_OUT_OF_RANGE -> SessionField.DISTANCE

            InputError.ELEVATION_GAIN_OUT_OF_RANGE -> SessionField.ELEVATION

            InputError.TEMPERATURE_OUT_OF_RANGE -> SessionField.TEMPERATURE

            InputError.HUMIDITY_OUT_OF_RANGE -> SessionField.HUMIDITY

            InputError.WATER_TEMPERATURE_OUT_OF_RANGE -> SessionField.WATER_TEMPERATURE

            else -> null
        }
    }
}

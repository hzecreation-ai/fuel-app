package app.fuel.domain

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionForm.Companion.formatDecimal
import app.fuel.domain.SessionForm.Companion.parseDecimal
import app.fuel.engine.IntensityLevel
import app.fuel.engine.WaterVenue
import app.fuel.engine.multisport.MultisportLeg
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Valeurs d'un format prérempli (fiche 085-a, valeurs du PO du 09/12/2026 ; intensités du PO du 10/12/2026, revue
 * `docs/revues/2026-12-10-085d-po.md` § 1). Préremplissage du formulaire seulement : jamais lu par le calcul.
 *
 * @property bikeIntensityFactor IF du vélo quand la FTP est connue ; sinon le vélo prend [level] (« Type de séance »).
 * @property level niveau nommé de la natation, de la course et du vélo sans FTP.
 */
data class TriathlonPresetValues(
    val swimMinutes: Int,
    val t1Minutes: Int,
    val bikeMinutes: Int,
    val t2Minutes: Int,
    val runMinutes: Int,
    val swimKm: Double,
    val bikeKm: Double,
    val runKm: Double,
    val bikeIntensityFactor: Double,
    val level: IntensityLevel
) {
    val totalMinutes: Int get() = swimMinutes + t1Minutes + bikeMinutes + t2Minutes + runMinutes

    /**
     * Durée « environ » du résumé (PO, revue du 10/12/2026 § 4) : calculée, jamais écrite en dur. Une durée sur un
     * multiple de 5 min reste telle quelle (1 h 30, 2 h 45) ; sinon, arrondie aux 10 min (5 h 48 → 5 h 50, 12 h 33 →
     * 12 h 30).
     */
    val approximateMinutes: Int
        get() = if (totalMinutes % FIVE == 0) totalMinutes else (totalMinutes / TEN.toDouble()).roundToInt() * TEN

    companion object {
        private const val FIVE = 5
        private const val TEN = 10

        /** Seule table des formats préremplis (S, M, L, XXL). */
        fun of(preset: TriathlonPreset): TriathlonPresetValues = when (preset) {
            TriathlonPreset.SPRINT ->
                TriathlonPresetValues(18, 3, 40, 2, 27, 0.75, 20.0, 5.0, 0.90, IntensityLevel.RACE)

            TriathlonPreset.STANDARD ->
                TriathlonPresetValues(32, 4, 75, 2, 52, 1.5, 40.0, 10.0, 0.85, IntensityLevel.RACE)

            TriathlonPreset.HALF ->
                TriathlonPresetValues(40, 5, 175, 3, 125, 1.9, 90.0, 21.1, 0.78, IntensityLevel.THRESHOLD)

            TriathlonPreset.FULL ->
                TriathlonPresetValues(80, 8, 375, 5, 285, 3.8, 180.0, 42.2, 0.70, IntensityLevel.TEMPO)
        }

        /** Transitions préremplies d'une saisie libre (valeur 4 du PO). */
        const val FREE_T1_MINUTES: Int = 4
        const val FREE_T2_MINUTES: Int = 2
    }
}

/**
 * Saisie d'un segment sportif du triathlon (texte brut, comme [SessionForm]) : durée, distance facultative (jamais
 * envoyée au moteur, revue de l'architecte du 085-d § 4) et intensité. Ni lieu, ni eau, ni combinaison, ni
 * ravitaillement (natation en eau libre imposée, ADR 014 § 3).
 */
@Serializable
data class TriathlonLegForm(
    val durationHoursText: String = "",
    val durationMinutesText: String = "",
    val distanceText: String = "",
    val intensityMode: IntensityMode = IntensityMode.LEVEL,
    val intensityFactorText: String = "",
    val averagePowerText: String = "",
    val variabilityIndexText: String = "",
    val rpe: Int = SessionForm.DEFAULT_RPE,
    val level: IntensityLevel = IntensityLevel.EASY
) {
    /**
     * Formulaire d'une séance simple équivalent au segment [leg] : même lecture des champs, mêmes erreurs de format,
     * même entrée du moteur que le formulaire d'une séance du sport (modes, FTP). Départ fixe (non saisi ici), aucune
     * distance (jamais envoyée au moteur), aucune météo (conditions communes), natation en eau libre sans ravitaillement.
     */
    fun asSessionForm(leg: MultisportLeg): SessionForm {
        val sport = requireNotNull(leg.sport) { "transition sans formulaire de segment" }
        return SessionForm(
            sport = sport,
            intensityMode = intensityMode,
            startTimeText = FIXED_START,
            durationHoursText = durationHoursText,
            durationMinutesText = durationMinutesText,
            intensityFactorText = intensityFactorText,
            averagePowerText = averagePowerText,
            variabilityIndexText = variabilityIndexText,
            rpe = rpe,
            level = level,
            waterVenue = WaterVenue.OPEN_WATER.takeIf { it in sport.waterVenues },
            feedSupport = false
        )
    }

    /** Reprend l'intensité d'un formulaire de séance simple (section « Intensité » partagée avec une séance). */
    fun withIntensityOf(form: SessionForm): TriathlonLegForm = copy(
        intensityMode = form.intensityMode,
        intensityFactorText = form.intensityFactorText,
        averagePowerText = form.averagePowerText,
        variabilityIndexText = form.variabilityIndexText,
        rpe = form.rpe,
        level = form.level
    )

    /** Durée saisie en minutes ; `null` si vide ou illisible. */
    val durationMinutes: Int? get() = asSessionForm(MultisportLeg.RUN).parseDuration().getOrNull()

    /** Distance saisie (km) ; `null` si vide ou illisible. */
    val distanceKm: Double? get() = parseDecimal(distanceText)

    /** Garde un mode d'intensité proposé pour le sport du segment (FTP retirée du profil, R13). */
    fun withAvailableMode(leg: MultisportLeg, hasFtp: Boolean): TriathlonLegForm {
        val sport = leg.sport ?: return this
        val modes = SessionForm.availableModes(sport, hasFtp)
        return if (intensityMode in modes) this else copy(intensityMode = SessionForm.defaultMode(sport, hasFtp))
    }

    companion object {
        private const val FIXED_START = "00:00"

        fun ofMinutes(minutes: Int?): Pair<String, String> =
            minutes?.let { (it / 60).toString() to (it % 60).toString() } ?: ("" to "")
    }
}

/** Problème d'un champ de segment propre au triathlon (contrôle de l'appli, pas du moteur). */
enum class TriathlonFieldIssue {
    /** Distance hors bornes (PO, revue du 10/12/2026 § 2) : > 0 et au plus [TriathlonForm.maxDistanceKm]. */
    DISTANCE_OUT_OF_RANGE,

    /** Natation au-delà de [TriathlonForm.MAX_SWIM_MINUTES] (PO § 2 : 6 h ; message « Durée trop longue … 6 h »). */
    SWIM_DURATION_TOO_LONG
}

/** Les cinq durées et l'intensité des segments : ce que remplace un format (comparé pour la confirmation). */
@Serializable
data class TriathlonLegs(
    val swim: TriathlonLegForm = TriathlonLegForm(),
    val t1Minutes: Int = TriathlonPresetValues.FREE_T1_MINUTES,
    val bike: TriathlonLegForm = TriathlonLegForm(),
    val t2Minutes: Int = TriathlonPresetValues.FREE_T2_MINUTES,
    val run: TriathlonLegForm = TriathlonLegForm()
) {
    fun leg(leg: MultisportLeg): TriathlonLegForm = when (leg) {
        MultisportLeg.SWIM -> swim
        MultisportLeg.BIKE -> bike
        MultisportLeg.RUN -> run
        MultisportLeg.T1, MultisportLeg.T2 -> error("transition sans formulaire de segment")
    }

    fun withLeg(leg: MultisportLeg, form: TriathlonLegForm): TriathlonLegs = when (leg) {
        MultisportLeg.SWIM -> copy(swim = form)
        MultisportLeg.BIKE -> copy(bike = form)
        MultisportLeg.RUN -> copy(run = form)
        MultisportLeg.T1, MultisportLeg.T2 -> this
    }

    fun transitionMinutes(leg: MultisportLeg): Int = when (leg) {
        MultisportLeg.T1 -> t1Minutes
        MultisportLeg.T2 -> t2Minutes
        else -> error("segment sportif sans durée de transition")
    }

    /** Somme des durées lisibles (segments vides comptés 0) : total affiché et fenêtre de la météo. */
    val totalMinutes: Int
        get() = t1Minutes + t2Minutes + SPORT_LEGS.sumOf { leg(it).durationMinutes ?: 0 }

    companion object {
        /** Segments sportifs, dans l'ordre de la course. */
        val SPORT_LEGS: List<MultisportLeg> = MultisportLeg.entries.filter { it.sport != null }

        /** Saisie libre : transitions préremplies, durées vides, modes par défaut du formulaire (maquette § 1.2). */
        fun free(hasFtp: Boolean): TriathlonLegs = TriathlonLegs().let { legs ->
            SPORT_LEGS.fold(legs) { acc, leg ->
                val sport = leg.sport!!
                acc.withLeg(leg, TriathlonLegForm(intensityMode = SessionForm.defaultMode(sport, hasFtp)))
            }
        }

        /**
         * Format prérempli (fiche 085-a ; intensités du PO du 10/12/2026) : natation et course en « Type de séance »,
         * vélo en IF si la FTP est connue, sinon en « Type de séance ».
         */
        fun of(preset: TriathlonPreset, hasFtp: Boolean): TriathlonLegs {
            val v = TriathlonPresetValues.of(preset)
            fun leg(minutes: Int, km: Double) = TriathlonLegForm(
                durationHoursText = (minutes / 60).toString(),
                durationMinutesText = (minutes % 60).toString(),
                distanceText = formatDecimal(km),
                intensityMode = IntensityMode.LEVEL,
                level = v.level
            )
            val bike = leg(v.bikeMinutes, v.bikeKm).let {
                if (hasFtp) {
                    it.copy(
                        intensityMode = IntensityMode.IF,
                        intensityFactorText = formatDecimal(v.bikeIntensityFactor)
                    )
                } else {
                    it
                }
            }
            return TriathlonLegs(
                swim = leg(v.swimMinutes, v.swimKm),
                t1Minutes = v.t1Minutes,
                bike = bike,
                t2Minutes = v.t2Minutes,
                run = leg(v.runMinutes, v.runKm)
            )
        }
    }
}

/**
 * Saisie d'un triathlon (ticket 085-d1, maquette `085-triathlon.md` § 1, revues du PO et de l'architecte du 10/12/2026).
 * Pure, sans dépendance Android. Le départ et la météo restent dans le [SessionForm] du parcours (saisis une fois, pour
 * toute la séance) ; poids, sudation et intestin entraîné viennent du profil.
 *
 * @property formatChosen un format (ou « Libre ») a été choisi ; sinon la section « Enchaînement » est cachée.
 * @property preset format prérempli choisi (`null` : « Libre » si [formatChosen]).
 * @property pristine valeurs posées par le dernier format appliqué : une saisie différente demande confirmation avant
 * d'être remplacée par un autre format ; `null` pour une saisie libre jamais préremplie.
 * @property expanded segment sportif ouvert (un seul à la fois) ; `null` : tous repliés.
 */
@Serializable
data class TriathlonForm(
    val formatChosen: Boolean = false,
    val preset: TriathlonPreset? = null,
    val legs: TriathlonLegs = TriathlonLegs(),
    val pristine: TriathlonLegs? = null,
    val expanded: MultisportLeg? = null
) {
    /** Choisir [target] (`null` = « Libre ») remplacerait une saisie modifiée : confirmation demandée. */
    fun needsReplaceConfirmation(target: TriathlonPreset?): Boolean =
        target != null && formatChosen && target != preset && legs != pristine

    /**
     * Choisit un format : un format prérempli remplace durées, distances, transitions **et** intensités (PO, revue du
     * 10/12/2026 § 1) ; « Libre » ne remplace rien (seul le libellé change), sauf au premier choix (valeurs de la saisie
     * libre). Ne demande aucune confirmation : voir [needsReplaceConfirmation].
     */
    fun withFormat(target: TriathlonPreset?, hasFtp: Boolean): TriathlonForm = when {
        target != null -> {
            val values = TriathlonLegs.of(target, hasFtp)
            copy(formatChosen = true, preset = target, legs = values, pristine = values)
        }

        formatChosen -> copy(preset = null)

        else -> {
            val values = TriathlonLegs.free(hasFtp)
            copy(formatChosen = true, preset = null, legs = values, pristine = values)
        }
    }

    /** Modifie un segment sportif. */
    fun editLeg(leg: MultisportLeg, transform: (TriathlonLegForm) -> TriathlonLegForm): TriathlonForm =
        copy(legs = legs.withLeg(leg, transform(legs.leg(leg))))

    /** Durée d'une transition, bornée de [MIN_TRANSITION_MINUTES] à [MAX_TRANSITION_MINUTES] (PO § 2). */
    fun withTransition(leg: MultisportLeg, minutes: Int): TriathlonForm {
        val bounded = minutes.coerceIn(MIN_TRANSITION_MINUTES, MAX_TRANSITION_MINUTES)
        return when (leg) {
            MultisportLeg.T1 -> copy(legs = legs.copy(t1Minutes = bounded))
            MultisportLeg.T2 -> copy(legs = legs.copy(t2Minutes = bounded))
            else -> this
        }
    }

    /** Ouvre [leg] (referme l'autre, sans rien effacer) ; le rouvrir le referme. */
    fun toggle(leg: MultisportLeg): TriathlonForm = copy(expanded = if (expanded == leg) null else leg)

    /** Garde des modes d'intensité proposés quand la FTP du profil change (R13). */
    fun withProfile(hasFtp: Boolean): TriathlonForm = copy(
        legs = TriathlonLegs.SPORT_LEGS.fold(legs) { acc, leg ->
            acc.withLeg(leg, acc.leg(leg).withAvailableMode(leg, hasFtp))
        }
    )

    /** Erreurs de format d'un segment (champ obligatoire, illisible), comme une séance simple du même sport. */
    fun fieldIssues(leg: MultisportLeg): Map<SessionField, FieldIssue> =
        legs.leg(leg).asSessionForm(leg).fieldIssues() - SessionField.START_TIME

    /** Contrôles propres au triathlon (distance, durée de la natation), par champ. */
    fun triathlonIssues(leg: MultisportLeg): Map<SessionField, TriathlonFieldIssue> = buildMap {
        val form = legs.leg(leg)
        val distance = form.distanceKm
        if (form.distanceText.isNotBlank() && distance != null && (distance <= 0.0 || distance > maxDistanceKm(leg))) {
            put(SessionField.DISTANCE, TriathlonFieldIssue.DISTANCE_OUT_OF_RANGE)
        }
        val minutes = form.durationMinutes
        if (leg == MultisportLeg.SWIM && minutes != null && minutes > MAX_SWIM_MINUTES) {
            put(SessionField.DURATION, TriathlonFieldIssue.SWIM_DURATION_TOO_LONG)
        }
    }

    /** Distance illisible : « Valeur illisible. » sous le champ. */
    fun distanceUnreadable(leg: MultisportLeg): Boolean {
        val text = legs.leg(leg).distanceText
        return text.isNotBlank() && parseDecimal(text) == null
    }

    /** Segments sportifs en erreur de saisie (format, distance, natation), dans l'ordre. */
    fun legsWithIssues(): List<MultisportLeg> = TriathlonLegs.SPORT_LEGS.filter {
        fieldIssues(it).isNotEmpty() || triathlonIssues(it).isNotEmpty() || distanceUnreadable(it)
    }

    /** Distances saisies par segment sportif (`null` : vide ; jamais 0, refusé par [triathlonIssues]). */
    fun distances(): Map<MultisportLeg, Double?> =
        TriathlonLegs.SPORT_LEGS.associateWith { leg -> legs.leg(leg).distanceKm?.takeIf { it > 0.0 } }

    /**
     * Entrée du moteur (ADR 014 § 1) ou `null` si un champ est à corriger (format non choisi, champ illisible ou hors
     * bornes de l'appli, départ ou météo du [host] illisibles). Chaque segment est construit comme une séance simple du
     * sport (`SessionForm.toRequest`), **sans distance** et sans les conditions communes, portées par
     * [MultisportRequest.conditions] : air du [host] (saisi ou prévu), poids, sudation et intestin entraîné du profil.
     */
    fun toRequest(host: SessionForm, profile: UserProfile): MultisportRequest? {
        if (!formatChosen || legsWithIssues().isNotEmpty() || hostIssues(host).isNotEmpty()) return null
        fun request(leg: MultisportLeg): SessionRequest =
            requireNotNull(legs.leg(leg).asSessionForm(leg).toRequest(profile))
                .copy(
                    distanceKm = null,
                    elevationGainM = null,
                    temperatureCelsius = null,
                    relativeHumidityPercent = null,
                    peakTemperatureCelsius = null,
                    peakRelativeHumidityPercent = null,
                    sweatProfile = null,
                    bodyMassKg = null,
                    trainedGut = false,
                    waterVenue = null,
                    waterTemperatureCelsius = null,
                    wetsuit = false,
                    feedSupport = false
                )
        val auto = host.weatherSource == WeatherSource.AUTO
        return MultisportRequest(
            swim = request(MultisportLeg.SWIM),
            t1Minutes = legs.t1Minutes.toDouble(),
            bike = request(MultisportLeg.BIKE),
            t2Minutes = legs.t2Minutes.toDouble(),
            run = request(MultisportLeg.RUN),
            preset = preset,
            conditions = MultisportConditions(
                temperatureCelsius = parseDecimal(host.temperatureText, signed = true),
                relativeHumidityPercent = parseDecimal(host.humidityText),
                peakTemperatureCelsius = host.forecastPeakTemperature.takeIf { auto },
                peakRelativeHumidityPercent = host.forecastPeakHumidity.takeIf { auto },
                sweatProfile = profile.sweatProfile,
                bodyMassKg = profile.weightKg,
                trainedGut = profile.trainedGut
            )
        )
    }

    companion object {
        const val MIN_TRANSITION_MINUTES: Int = 1
        const val MAX_TRANSITION_MINUTES: Int = 30

        /** Durée maximale de la natation (PO, revue du 10/12/2026 § 2) : 6 h. */
        const val MAX_SWIM_MINUTES: Int = 360

        /** Champs du formulaire commun lus pour un triathlon : départ et météo (le reste n'est pas affiché). */
        private val HOST_FIELDS = setOf(SessionField.START_TIME, SessionField.TEMPERATURE, SessionField.HUMIDITY)

        /** Erreurs de format du départ et de la météo saisis une fois pour la séance. */
        fun hostIssues(host: SessionForm): Map<SessionField, FieldIssue> = host.fieldIssues().filterKeys {
            it in
                HOST_FIELDS
        }

        /** Distance maximale plausible d'un segment (PO § 2) : natation 10 km, vélo 400 km, course 100 km. */
        fun maxDistanceKm(leg: MultisportLeg): Double = when (leg) {
            MultisportLeg.SWIM -> 10.0
            MultisportLeg.BIKE -> 400.0
            MultisportLeg.RUN -> 100.0
            MultisportLeg.T1, MultisportLeg.T2 -> 0.0
        }

        /**
         * Saisie relue d'un triathlon enregistré (réouverture, modification) : [request] (`inputsJson`) et distances
         * lues dans `session_segment` ([distances]). Valeurs de référence pour la confirmation : celles du format
         * enregistré (une saisie qui s'en écarte demande confirmation avant d'être remplacée).
         */
        fun of(request: MultisportRequest, distances: Map<MultisportLeg, Double?>, hasFtp: Boolean): TriathlonForm {
            fun leg(leg: MultisportLeg, r: SessionRequest): TriathlonLegForm {
                val (hours, minutes) = TriathlonLegForm.ofMinutes(r.durationMinutes?.roundToInt())
                return TriathlonLegForm(
                    durationHoursText = hours,
                    durationMinutesText = minutes,
                    distanceText = distances[leg]?.let(::formatDecimal).orEmpty(),
                    intensityMode = r.intensityMode,
                    intensityFactorText = r.intensityFactor?.let(::formatDecimal).orEmpty(),
                    averagePowerText = r.averagePowerWatts?.let(::formatDecimal).orEmpty(),
                    variabilityIndexText = r.variabilityIndex?.let(::formatDecimal).orEmpty(),
                    rpe = r.rpe ?: SessionForm.DEFAULT_RPE,
                    level = r.level ?: IntensityLevel.EASY
                ).withAvailableMode(leg, hasFtp)
            }
            val legs = TriathlonLegs(
                swim = leg(MultisportLeg.SWIM, request.swim),
                t1Minutes = request.t1Minutes.roundToInt(),
                bike = leg(MultisportLeg.BIKE, request.bike),
                t2Minutes = request.t2Minutes.roundToInt(),
                run = leg(MultisportLeg.RUN, request.run)
            )
            return TriathlonForm(
                formatChosen = true,
                preset = request.preset,
                legs = legs,
                pristine = request.preset?.let { TriathlonLegs.of(it, hasFtp) }
            )
        }
    }
}

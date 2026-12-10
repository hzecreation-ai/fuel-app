package app.fuel.network.intervals

import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeParseException
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Événement Intervals.icu (schéma OpenAPI `Event`, champs demandés par `fields`, valeurs nulles omises). Les nombres
 * sont lus en `Double` : un entier annoncé `int32` qui arriverait décimal (`joules`, charge…) reste lisible.
 */
@Serializable
internal data class EventDto(
    val id: Long? = null,
    val name: String? = null,
    val category: String? = null,
    val type: String? = null,
    @SerialName("start_date_local") val startDateLocal: String? = null,
    @SerialName("moving_time") val movingTime: Double? = null,
    @SerialName("icu_intensity") val icuIntensity: Double? = null,
    @SerialName("icu_ftp") val icuFtp: Double? = null,
    val joules: Double? = null,
    @SerialName("icu_training_load") val icuTrainingLoad: Double? = null,
    val distance: Double? = null,
    val indoor: Boolean? = null,
    @SerialName("carbs_per_hour") val carbsPerHour: Double? = null,
    /** Étapes (ticket 026), lues à part : un document inattendu n'écarte pas la séance. */
    @SerialName("workout_doc") val workoutDoc: JsonElement? = null,
    /** Description écrite dans Intervals.icu (ticket 082, détail de la séance). */
    val description: String? = null
)

/** Champ à compléter à la main après la sélection (INT-1, « champ manquant »). */
enum class MissingField { SPORT, DURATION, INTENSITY }

/**
 * Séance planifiée prête à pré-remplir « Nouvelle séance » (ADR 004). Tous les champs sont facultatifs ; ceux qui
 * manquent sont listés dans [missing].
 *
 * @property intensityFactor IF en fraction (0,72), normalisé depuis `icu_intensity` (pourcentage, D5).
 * @property level niveau équivalent (course, trail, ou vélo sans FTP dans le profil), seuils propres au sport
 * ([PlannedWorkoutMapper.levelOf], ticket 098).
 * @property segments étapes à plat pour le mini-graphique de l'accueil (ticket 026) ; vide sans étapes.
 * @property startTimeDefaulted événement sans heure : [start] vaut le jour à
 * [PlannedWorkoutMapper.DEFAULT_START_TIME] (BUG-033), à signaler à l'utilisateur.
 * @property description texte de la séance tel qu'écrit dans Intervals.icu (ticket 082) ; `null` s'il est vide.
 * @property steps étapes structurées, répétitions gardées (ticket 082, détail) ; vide sans étapes.
 * @property blocksPowerFraction vélo : puissance moyenne déduite des blocs, en fraction de la FTP (ticket 096,
 * [WorkoutAveragePower]) ; `null` si les blocs ne permettent pas une déduction fiable. [plannedWorkJoules] prime.
 * @property waterVenue sport d'eau : variante lue sur le type (`Swim` piscine, `OpenWaterSwim` eau libre, ticket
 * 084-h, [IntervalsSportTypes.waterVenueOf]) ; `null` à terre ou pour un type inconnu. Aucun ravitaillement n'est
 * déduit d'Intervals.icu (aucun champ prévu) : le pré-remplissage le laisse à faux.
 */
data class PlannedWorkout(
    val id: String,
    val name: String?,
    val category: String?,
    val typeLabel: String?,
    val sport: Sport?,
    val start: LocalDateTime?,
    val durationMinutes: Int?,
    val intensityFactor: Double?,
    val level: IntensityLevel?,
    val ftpWatts: Int?,
    val plannedWorkJoules: Double?,
    val distanceKm: Double?,
    val trainingLoad: Int?,
    val carbsPerHour: Int?,
    val missing: Set<MissingField>,
    val segments: List<WorkoutSegment> = emptyList(),
    val startTimeDefaulted: Boolean = false,
    val description: String? = null,
    val steps: List<WorkoutStep> = emptyList(),
    val blocksPowerFraction: Double? = null,
    val waterVenue: WaterVenue? = null
)

/** Correspondance `Event` → [PlannedWorkout] (table de l'ADR 004 ; sports : [IntervalsSportTypes]). Pure, testée. */
object PlannedWorkoutMapper {
    /**
     * Seuils IF → niveau des sports sans puissance (course, trail) et des séances au sport inconnu : < 0,65 très
     * facile, < 0,80 facile, < 0,90 tempo, < 1,00 seuil, sinon course. Choix du projet, inchangé par le ticket 098 :
     * l'IF d'une séance de course (allure ou fréquence cardiaque, selon Intervals.icu) ne se lit pas comme un IF de
     * puissance. La matrice niveau → g/h (D1) est validée telle quelle par le porteur le 28/11/2026.
     */
    internal val LEVEL_THRESHOLDS: List<Pair<Double, IntensityLevel>> = listOf(
        0.65 to IntensityLevel.VERY_EASY,
        0.80 to IntensityLevel.EASY,
        0.90 to IntensityLevel.TEMPO,
        1.00 to IntensityLevel.THRESHOLD
    )

    /**
     * Seuils IF → niveau d'un sport à puissance ([Sport.supportsPower], vélo) quand le profil n'a pas de FTP
     * (ticket 098, décision du porteur du 03/12/2026) : < 0,60 très facile, < 0,75 facile, < 0,85 tempo, < 0,95
     * seuil, sinon course. Ce sont les milieux entre les points d'ancrage de
     * `HydrationParameters.DEFAULT_INDEX_BY_IF` (0,50 / 0,70 / 0,80 / 0,90 / 1,00) : une même séance donne à peu
     * près le même indice d'intensité avec ou sans FTP, pour les glucides et pour l'eau. Choix du projet
     * [INCERTAIN]. L'écart restant avec le calcul avec FTP (matrice du consensus contre dépense mesurée, plus
     * prudente sans puissance connue) est documenté dans `engine/SOURCES.md` (CAL-2, « Vélo sans capteur importé
     * d'Intervals.icu »).
     */
    internal val POWER_LEVEL_THRESHOLDS: List<Pair<Double, IntensityLevel>> = listOf(
        0.60 to IntensityLevel.VERY_EASY,
        0.75 to IntensityLevel.EASY,
        0.85 to IntensityLevel.TEMPO,
        0.95 to IntensityLevel.THRESHOLD
    )

    private const val MIN_IF = 0.30
    private const val MAX_IF = 1.50

    /** Au-delà, `icu_intensity` est un pourcentage (72 ⇒ 0,72) ; en dessous, déjà une fraction. */
    private const val PERCENT_THRESHOLD = 3.0

    /** D5 : `icu_intensity` est un pourcentage (ex. 72,4) ; une fraction (0,724) est aussi acceptée. */
    fun normalizeIntensity(value: Double?): Double? {
        val fraction = when {
            value == null || !value.isFinite() || value <= 0.0 -> return null
            value > PERCENT_THRESHOLD -> value / 100.0
            else -> value
        }
        return fraction.takeIf { it in MIN_IF..MAX_IF }
    }

    /**
     * Niveau ressenti équivalent à [intensityFactor] pour [sport] : seuils [POWER_LEVEL_THRESHOLDS] si le sport a
     * une puissance ([Sport.supportsPower]), [LEVEL_THRESHOLDS] sinon (y compris sport inconnu). Pour le vélo, ce
     * niveau ne sert que si le profil n'a pas de FTP (sinon l'IF est utilisé directement).
     */
    fun levelOf(intensityFactor: Double, sport: Sport?): IntensityLevel {
        val thresholds = if (sport?.supportsPower == true) POWER_LEVEL_THRESHOLDS else LEVEL_THRESHOLDS
        return thresholds.firstOrNull { intensityFactor < it.first }?.second ?: IntensityLevel.RACE
    }

    internal fun map(event: EventDto): PlannedWorkout {
        val sport = IntervalsSportTypes.sportOf(event.type)
        // Variante d'eau du même type (084-h), gardée seulement si le sport reconnu la propose.
        val waterVenue = IntervalsSportTypes.waterVenueOf(event.type)?.takeIf {
            sport?.waterVenues?.contains(it) == true
        }
        val durationMinutes = event.movingTime?.takeIf {
            it > 0 && it.isFinite()
        }?.let { (it / 60.0).roundToInt() }?.takeIf {
            it >
                0
        }
        // IF : `icu_intensity`, sinon déduit de la charge (TSS = h × IF² × 100) si la durée est connue.
        val intensity = normalizeIntensity(event.icuIntensity)
            ?: event.icuTrainingLoad?.takeIf { it > 0 && durationMinutes != null }?.let { load ->
                normalizeIntensity(sqrt(load / (100.0 * durationMinutes!! / 60.0)))
            }
        val missing = buildSet {
            if (sport == null) add(MissingField.SPORT)
            if (durationMinutes == null) add(MissingField.DURATION)
            if (intensity == null) add(MissingField.INTENSITY)
        }
        // Événement sans heure (date seule `2026-11-27`) : départ par défaut documenté, signalé à l'écran (BUG-033
        // CA1). Une heure à minuit (`T00:00:00`) est une vraie heure et reste 00:00 (décision du porteur, 30/11).
        val dateOnly = event.startDateLocal?.let(::parseDateOnly)
        val start = dateOnly?.atTime(DEFAULT_START_TIME) ?: event.startDateLocal?.let(::parseLocal)
        return PlannedWorkout(
            id = event.id?.toString().orEmpty(),
            name = event.name?.trim()?.takeIf { it.isNotEmpty() },
            category = event.category,
            typeLabel = event.type,
            sport = sport,
            start = start,
            startTimeDefaulted = dateOnly != null,
            durationMinutes = durationMinutes,
            intensityFactor = intensity?.takeIf { sport?.supportsPower == true },
            level = intensity?.let { levelOf(it, sport) },
            // Sport d'eau (084-h) : aucune FTP reprise, même si l'événement en porte une.
            ftpWatts = event.icuFtp?.takeIf { it.isFinite() && waterVenue == null }?.roundToInt()?.takeIf {
                it in 50..600
            },
            plannedWorkJoules = event.joules?.takeIf { it > 0 && it.isFinite() && sport?.supportsPower == true },
            distanceKm = event.distance?.takeIf { it > 0 && sport?.supportsPower != true }?.let { it / 1000.0 },
            trainingLoad = event.icuTrainingLoad?.takeIf { it.isFinite() }?.roundToInt(),
            carbsPerHour = event.carbsPerHour?.takeIf { it > 0 && it.isFinite() }?.roundToInt(),
            missing = missing,
            segments = WorkoutProfile.segments(
                event.workoutDoc,
                ftpWatts = event.icuFtp?.takeIf { it.isFinite() && it > 0 },
                speedMps = event.distance?.let { d -> event.movingTime?.takeIf { it > 0 }?.let { d / it } }
            ),
            description = event.description?.trim()?.takeIf { it.isNotEmpty() },
            steps = WorkoutSteps.steps(event.workoutDoc, ftpWatts = event.icuFtp?.takeIf { it.isFinite() && it > 0 }),
            blocksPowerFraction = intensity?.takeIf { sport?.supportsPower == true }?.let {
                WorkoutAveragePower.fraction(event.workoutDoc, event.icuFtp, event.movingTime, it)
            },
            waterVenue = waterVenue
        )
    }

    /** Heure de départ retenue pour un événement sans heure (BUG-033) : 09:00, heure locale. */
    val DEFAULT_START_TIME: LocalTime = LocalTime.of(9, 0)

    private const val DATE_ONLY_LENGTH = 10

    /** Date seule `2026-11-27` (événement sans heure) ; `null` sinon. */
    private fun parseDateOnly(text: String): LocalDate? = try {
        text.trim().takeIf { it.length == DATE_ONLY_LENGTH }?.let(LocalDate::parse)
    } catch (e: DateTimeParseException) {
        null
    }

    /** `2026-11-26T09:30:00[.000][Z]`. */
    private fun parseLocal(text: String): LocalDateTime? = try {
        LocalDateTime.parse(text.trim().removeSuffix("Z").take(19))
    } catch (e: DateTimeParseException) {
        null
    }
}

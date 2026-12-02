package app.fuel.network.intervals

import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel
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
 * @property level niveau équivalent (course, trail, ou vélo sans FTP dans le profil).
 * @property segments étapes à plat pour le mini-graphique de l'accueil (ticket 026) ; vide sans étapes.
 * @property startTimeDefaulted événement sans heure : [start] vaut le jour à
 * [PlannedWorkoutMapper.DEFAULT_START_TIME] (BUG-033), à signaler à l'utilisateur.
 * @property description texte de la séance tel qu'écrit dans Intervals.icu (ticket 082) ; `null` s'il est vide.
 * @property steps étapes structurées, répétitions gardées (ticket 082, détail) ; vide sans étapes.
 * @property blocksPowerFraction vélo : puissance moyenne déduite des blocs, en fraction de la FTP (ticket 096,
 * [WorkoutAveragePower]) ; `null` si les blocs ne permettent pas une déduction fiable. [plannedWorkJoules] prime.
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
    val blocksPowerFraction: Double? = null
)

/** Correspondance `Event` → [PlannedWorkout] (table de l'ADR 004). Pure, testée sur fixtures. */
object PlannedWorkoutMapper {
    private val CYCLING_TYPES = setOf("Ride", "VirtualRide", "GravelRide", "MountainBikeRide", "EBikeRide", "TrackRide")
    private val RUNNING_TYPES = setOf("Run", "VirtualRun")
    private val TRAIL_TYPES = setOf("TrailRun")

    /** Seuils IF → niveau (hypothèse, à valider avec la décision D1) : < 0,65 très facile, < 0,80 facile… */
    private val LEVEL_THRESHOLDS = listOf(
        0.65 to IntensityLevel.VERY_EASY,
        0.80 to IntensityLevel.EASY,
        0.90 to IntensityLevel.TEMPO,
        1.00 to IntensityLevel.THRESHOLD
    )

    private const val MIN_IF = 0.30
    private const val MAX_IF = 1.50

    /** Au-delà, `icu_intensity` est un pourcentage (72 ⇒ 0,72) ; en dessous, déjà une fraction. */
    private const val PERCENT_THRESHOLD = 3.0

    fun sportOf(type: String?): Sport? = when (type) {
        in CYCLING_TYPES -> Sport.CYCLING
        in RUNNING_TYPES -> Sport.RUNNING
        in TRAIL_TYPES -> Sport.TRAIL
        else -> null
    }

    /** D5 : `icu_intensity` est un pourcentage (ex. 72,4) ; une fraction (0,724) est aussi acceptée. */
    fun normalizeIntensity(value: Double?): Double? {
        val fraction = when {
            value == null || !value.isFinite() || value <= 0.0 -> return null
            value > PERCENT_THRESHOLD -> value / 100.0
            else -> value
        }
        return fraction.takeIf { it in MIN_IF..MAX_IF }
    }

    fun levelOf(intensityFactor: Double): IntensityLevel =
        LEVEL_THRESHOLDS.firstOrNull { intensityFactor < it.first }?.second ?: IntensityLevel.RACE

    internal fun map(event: EventDto): PlannedWorkout {
        val sport = sportOf(event.type)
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
            intensityFactor = intensity?.takeIf { sport == Sport.CYCLING },
            level = intensity?.let(::levelOf),
            ftpWatts = event.icuFtp?.takeIf { it.isFinite() }?.roundToInt()?.takeIf { it in 50..600 },
            plannedWorkJoules = event.joules?.takeIf { it > 0 && it.isFinite() && sport == Sport.CYCLING },
            distanceKm = event.distance?.takeIf { it > 0 && sport != Sport.CYCLING }?.let { it / 1000.0 },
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
            blocksPowerFraction = intensity?.takeIf { sport == Sport.CYCLING }?.let {
                WorkoutAveragePower.fraction(event.workoutDoc, event.icuFtp, event.movingTime, it)
            }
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

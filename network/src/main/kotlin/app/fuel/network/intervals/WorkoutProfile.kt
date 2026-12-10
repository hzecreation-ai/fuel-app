package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Étapes d'une séance (`workout_doc` de l'`Event` Intervals.icu). La doc OpenAPI officielle
 * (https://intervals.icu/api/v1/docs, lue le 29/11/2026) déclare `workout_doc` comme un objet libre
 * (`additionalProperties`) sans schéma : les champs ci-dessous sont ceux décrits sur le forum officiel
 * (« API access to Intervals.icu ») : `steps[]` ; une étape a `duration` (s) ou `distance` (m), une cible `power`,
 * `hr` ou `pace` (`value`, ou `start`/`end`, et `units` : `%ftp`, `w`, `power_zone`, `%lthr`, `%hr`, `hr_zone`,
 * `%pace`, `pace_zone`), `ramp`, `freeride`, et un bloc répété a `reps` + des `steps` imbriquées.
 * Tout est facultatif et lu en `Double` : un document inattendu donne simplement un profil vide.
 */
@Serializable
internal data class WorkoutDocDto(val steps: List<StepDto>? = null)

@Serializable
internal data class StepDto(
    val duration: Double? = null,
    val distance: Double? = null,
    val reps: Double? = null,
    val steps: List<StepDto>? = null,
    val ramp: Boolean? = null,
    val freeride: Boolean? = null,
    val power: StepValueDto? = null,
    val hr: StepValueDto? = null,
    val pace: StepValueDto? = null,
    /** Texte de l'étape (« Effort », « 3x ») et nature (ticket 082, détail de la séance). */
    val text: String? = null,
    val warmup: Boolean? = null,
    val cooldown: Boolean? = null
)

@Serializable
internal data class StepValueDto(
    val value: Double? = null,
    val start: Double? = null,
    val end: Double? = null,
    val units: String? = null
)

/**
 * Segment du mini-graphique : durée et intensité en **% du seuil** (équivalent % FTP), au début et à la fin
 * (rampe si différents). Intensité `null` : étape libre ou sans cible, dessinée en neutre.
 */
data class WorkoutSegment(val durationSec: Double, val startPercent: Double?, val endPercent: Double?) {
    val isRamp: Boolean get() = startPercent != null && endPercent != null && startPercent != endPercent

    /** Intensité moyenne du segment (rampe : moyenne du début et de la fin). */
    val meanPercent: Double? get() = if (startPercent != null && endPercent != null) {
        (startPercent + endPercent) / 2.0
    } else {
        startPercent ?: endPercent
    }

    /** Intensité la plus haute atteinte. */
    val peakPercent: Double? get() = listOfNotNull(startPercent, endPercent).maxOrNull()
}

/** Conversion étapes → segments (pure, testée) et zones d'intensité (7 zones, bornes en % FTP). */
object WorkoutProfile {
    /** Bornes hautes des zones 1 à 6 (% FTP) ; au-delà de 150 % : zone 7. */
    private val ZONE_BOUNDS = doubleArrayOf(55.0, 75.0, 90.0, 105.0, 120.0, 150.0)

    /** Intensité représentative d'une zone (milieu de zone, % FTP), pour les cibles données en zone. */
    private val ZONE_PERCENT = doubleArrayOf(45.0, 65.0, 83.0, 98.0, 113.0, 135.0, 160.0)

    /** Bornes hautes des zones FC 1 à 4 (% FC au seuil) ; au-delà : zone 5. */
    private val HR_ZONE_BOUNDS = doubleArrayOf(68.0, 83.0, 94.0, 105.0)

    /** FC max ≈ FC au seuil / 0,9 (approximation pour les cibles en % FC max). */
    private const val LTHR_OF_MAX_HR = 0.9

    /** Allure supposée (m/s) pour une étape donnée en distance quand la séance ne donne pas sa vitesse moyenne. */
    private const val DEFAULT_SPEED_MPS = 3.0

    private const val MAX_REPS = 50
    private const val MAX_DEPTH = 4
    private const val MAX_SEGMENTS = 300
    private const val MAX_VISITS = 5_000
    private const val MAX_PERCENT = 300.0

    /** Zone (1 à 7) d'une intensité en % FTP. */
    fun zoneOf(percent: Double): Int = ZONE_BOUNDS.count { percent >= it } + 1

    /**
     * Segments à plat, dans l'ordre : répétitions dépliées, rampes gardées (début ≠ fin), étapes sans durée ni
     * distance ignorées. [ftpWatts] sert aux cibles en watts ; [speedMps] aux étapes données en distance.
     */
    internal fun segments(
        doc: WorkoutDocDto?,
        ftpWatts: Double? = null,
        speedMps: Double? = null
    ): List<WorkoutSegment> {
        val out = mutableListOf<WorkoutSegment>()
        val speed = speedMps?.takeIf { it.isFinite() && it > 0 } ?: DEFAULT_SPEED_MPS
        flatten(doc?.steps.orEmpty(), depth = 0, ftpWatts, speed, out, intArrayOf(MAX_VISITS))
        return out
    }

    /** Lecture tolérante du `workout_doc` brut : un document illisible donne une liste vide, jamais d'erreur. */
    internal fun segments(raw: JsonElement?, ftpWatts: Double?, speedMps: Double?): List<WorkoutSegment> {
        if (raw == null) return emptyList()
        val doc = try {
            HttpClientFactory.json.decodeFromJsonElement(WorkoutDocDto.serializer(), raw)
        } catch (e: IllegalArgumentException) {
            return emptyList()
        }
        return segments(doc, ftpWatts, speedMps)
    }

    private fun flatten(
        steps: List<StepDto>,
        depth: Int,
        ftp: Double?,
        speed: Double,
        out: MutableList<WorkoutSegment>,
        budget: IntArray
    ) {
        for (step in steps) {
            // Budget d'étapes visitées : des répétitions imbriquées sans étape valide restent bornées (pas 50⁴ tours).
            if (out.size >= MAX_SEGMENTS || budget[0]-- <= 0) return
            val children = step.steps
            if (!children.isNullOrEmpty()) {
                if (depth >= MAX_DEPTH) continue
                val reps = step.reps?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(1, MAX_REPS) ?: 1
                repeat(reps) { flatten(children, depth + 1, ftp, speed, out, budget) }
            } else {
                segmentOf(step, ftp, speed)?.let(out::add)
            }
        }
    }

    private fun segmentOf(step: StepDto, ftp: Double?, speed: Double): WorkoutSegment? {
        val seconds = step.duration?.takeIf { it.isFinite() && it > 0 }
            ?: step.distance?.takeIf { it.isFinite() && it > 0 }?.let { it / speed }
            ?: return null
        if (step.freeride == true) return WorkoutSegment(seconds, null, null)
        val (start, end) = intensity(step, ftp) ?: return WorkoutSegment(seconds, null, null)
        return if (step.ramp == true) {
            WorkoutSegment(seconds, start, end)
        } else {
            // Plage sans rampe (« 75-85 % ») : cible au milieu, palier plat.
            val mid = (start + end) / 2.0
            WorkoutSegment(seconds, mid, mid)
        }
    }

    /** Intensité de début et de fin en % FTP : puissance d'abord, sinon FC, sinon allure. */
    private fun intensity(step: StepDto, ftp: Double?): Pair<Double, Double>? =
        step.power?.let { percents(it, ftp, defaultUnits = "%ftp") }
            ?: step.hr?.let { percents(it, ftp, defaultUnits = "%lthr") }
            ?: step.pace?.let { percents(it, ftp, defaultUnits = "%pace") }

    private fun percents(target: StepValueDto, ftp: Double?, defaultUnits: String): Pair<Double, Double>? {
        val start = (target.start ?: target.value)?.takeIf { it.isFinite() } ?: return null
        val end = (target.end ?: target.value ?: start).takeIf { it.isFinite() } ?: start
        val units = target.units?.lowercase() ?: defaultUnits
        val a = toPercent(start, units, ftp) ?: return null
        val b = toPercent(end, units, ftp) ?: a
        return a.coerceIn(0.0, MAX_PERCENT) to b.coerceIn(0.0, MAX_PERCENT)
    }

    private fun toPercent(value: Double, units: String, ftp: Double?): Double? = when (units) {
        "%ftp", "%pace" -> value
        "w", "watts" -> ftp?.takeIf { it > 0 }?.let { value / it * 100.0 }
        "power_zone", "pace_zone" -> zonePercent(value)
        "hr_zone" -> zonePercent(value.coerceAtMost(5.0))
        "%lthr" -> zonePercent(hrZone(value).toDouble())
        "%hr" -> zonePercent(hrZone(value / LTHR_OF_MAX_HR).toDouble())
        else -> null
    }

    private fun hrZone(percentLthr: Double): Int = HR_ZONE_BOUNDS.count { percentLthr >= it } + 1

    private fun zonePercent(zone: Double): Double? {
        val index = zone.toInt() - 1
        return ZONE_PERCENT.getOrNull(index)
    }

    /** Zone où la séance passe le plus de temps (intensité moyenne de chaque segment) ; `null` sans intensité. */
    fun dominantZone(segments: List<WorkoutSegment>): Int? = segments
        .mapNotNull { s -> s.meanPercent?.let { zoneOf(it) to s.durationSec } }
        .groupBy({ it.first }, { it.second })
        .maxByOrNull { (_, durations) -> durations.sum() }
        ?.key

    /** Zone la plus haute atteinte ; `null` sans intensité. */
    fun peakZone(segments: List<WorkoutSegment>): Int? =
        segments.mapNotNull { it.peakPercent }.maxOrNull()?.let(::zoneOf)
}

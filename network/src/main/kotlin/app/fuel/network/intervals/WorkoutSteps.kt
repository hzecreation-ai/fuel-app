package app.fuel.network.intervals

import app.fuel.network.common.HttpClientFactory
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonElement

/** Nature d'une étape, lue dans `workout_doc` (`warmup`, `cooldown`) : sert au nom par défaut affiché. */
enum class StepKind { WARMUP, COOLDOWN, WORK }

/**
 * Cible d'une étape **telle qu'écrite dans Intervals.icu** (ticket 082, détail de la séance) : valeur ou plage
 * ([start] → [end]) et unité d'origine (`%ftp`, `w`, `power_zone`, `%lthr`, `%hr`, `hr_zone`, `%pace`, `pace_zone`).
 * [kind] dit si c'est une puissance, une fréquence cardiaque ou une allure.
 */
data class StepTarget(val kind: TargetKind, val start: Double, val end: Double, val units: String) {
    val isRange: Boolean get() = start != end
}

enum class TargetKind { POWER, HEART_RATE, PACE }

/**
 * Étape de la structure d'une séance (ticket 082) : la structure est **gardée** (répétitions et sous-étapes), à
 * l'inverse des segments à plat du mini-graphique ([WorkoutSegment]).
 */
sealed interface WorkoutStep {
    /**
     * Étape simple. [label] : texte de l'étape dans Intervals.icu (« Effort »), `null` s'il n'y en a pas ;
     * [durationSec] ou [distanceMeters] ; [percent] : intensité moyenne en % du seuil (zone de la pastille) ;
     * [freeride] : étape libre, sans cible.
     */
    data class Single(
        val label: String?,
        val kind: StepKind,
        val durationSec: Double?,
        val distanceMeters: Double?,
        val target: StepTarget?,
        val ramp: Boolean,
        val freeride: Boolean,
        val percent: Double?
    ) : WorkoutStep

    /** Bloc répété [reps] fois (badge « × 8 ») avec ses sous-étapes, dans l'ordre. */
    data class Repeat(val reps: Int, val label: String?, val steps: List<WorkoutStep>) : WorkoutStep
}

/** Lecture des étapes structurées (pure, testée) : même tolérance que [WorkoutProfile] (document inattendu = vide). */
object WorkoutSteps {
    private const val MAX_REPS = 50
    private const val MAX_DEPTH = 4
    private const val MAX_STEPS = 200

    /** Étapes de [raw] (`workout_doc` brut) ; [ftpWatts] sert à convertir une cible en watts en % du seuil. */
    internal fun steps(raw: JsonElement?, ftpWatts: Double?): List<WorkoutStep> {
        if (raw == null) return emptyList()
        val doc = try {
            HttpClientFactory.json.decodeFromJsonElement(WorkoutDocDto.serializer(), raw)
        } catch (e: IllegalArgumentException) {
            return emptyList()
        }
        val budget = intArrayOf(MAX_STEPS)
        return convert(doc.steps.orEmpty(), depth = 0, ftpWatts, budget)
    }

    private fun convert(steps: List<StepDto>, depth: Int, ftp: Double?, budget: IntArray): List<WorkoutStep> =
        buildList {
            for (step in steps) {
                if (budget[0]-- <= 0) break
                val children = step.steps
                if (!children.isNullOrEmpty()) {
                    if (depth >= MAX_DEPTH) continue
                    val reps = step.reps?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(1, MAX_REPS) ?: 1
                    val inner = convert(children, depth + 1, ftp, budget)
                    if (inner.isNotEmpty()) add(WorkoutStep.Repeat(reps, step.text.clean(), inner))
                } else {
                    single(step, ftp)?.let(::add)
                }
            }
        }

    private fun single(step: StepDto, ftp: Double?): WorkoutStep.Single? {
        val duration = step.duration?.takeIf { it.isFinite() && it > 0 }
        val distance = step.distance?.takeIf { it.isFinite() && it > 0 }
        if (duration == null && distance == null) return null
        val target = if (step.freeride == true) null else targetOf(step)
        // Intensité de la pastille de zone : même conversion que le mini-graphique (vitesse sans effet ici).
        val segment = WorkoutProfile.segments(WorkoutDocDto(listOf(step)), ftp, null).firstOrNull()
        return WorkoutStep.Single(
            label = step.text.clean(),
            kind = when {
                step.warmup == true -> StepKind.WARMUP
                step.cooldown == true -> StepKind.COOLDOWN
                else -> StepKind.WORK
            },
            durationSec = duration,
            distanceMeters = distance.takeIf { duration == null },
            target = target,
            ramp = step.ramp == true,
            freeride = step.freeride == true,
            percent = segment?.meanPercent
        )
    }

    private fun targetOf(step: StepDto): StepTarget? = step.power?.let { value(it, TargetKind.POWER, "%ftp") }
        ?: step.hr?.let { value(it, TargetKind.HEART_RATE, "%lthr") }
        ?: step.pace?.let { value(it, TargetKind.PACE, "%pace") }

    private fun value(v: StepValueDto, kind: TargetKind, defaultUnits: String): StepTarget? {
        val start = (v.start ?: v.value)?.takeIf { it.isFinite() } ?: return null
        val end = (v.end ?: v.value ?: start).takeIf { it.isFinite() } ?: start
        return StepTarget(kind, start, end, v.units?.lowercase() ?: defaultUnits)
    }

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

    /** Durée totale des étapes (répétitions comprises), en secondes ; étapes en distance ignorées. */
    fun totalSeconds(steps: List<WorkoutStep>): Double = steps.sumOf { step ->
        when (step) {
            is WorkoutStep.Single -> step.durationSec ?: 0.0
            is WorkoutStep.Repeat -> step.reps * totalSeconds(step.steps)
        }
    }
}

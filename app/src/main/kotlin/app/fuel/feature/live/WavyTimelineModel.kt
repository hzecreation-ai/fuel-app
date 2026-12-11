package app.fuel.feature.live

import androidx.compose.runtime.Immutable
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.CompanionStop
import app.fuel.domain.StopState
import app.fuel.reminders.ReminderPlan
import kotlin.math.floor

/**
 * Perle de la frise (ticket 068, `024-j-specs.md` §2 `WavyTimeline`) : [DONE] prise faite (citron + coche), [SKIPPED]
 * sautée ou manquée (creuse grise + trait), [CURRENT] prise courante ou notifiée sans réponse (ambre, plus grosse),
 * [UPCOMING] à venir (anneau ambre), [PASSED] heure passée d'un arrêt sans suivi (gris plein, sans coche ni trait :
 * séance sans rappel, ticket 084-g, BUG-207).
 */
enum class PearlKind { DONE, SKIPPED, CURRENT, UPCOMING, PASSED }

/** Perle placée à [position] (0 = départ, 1 = fin prévue de la séance). */
@Immutable
data class Pearl(val position: Float, val kind: PearlKind)

/**
 * Ce que dessine la frise : [elapsed] = part écoulée de la séance (0 à 1, arrondie à [WavyTimelineModel.STEPS]),
 * une perle par prise du plan dans l'ordre des horaires, nombre de prises faites et heure de course de la prochaine
 * (`null` s'il n'y en a plus), pour la description.
 */
@Immutable
data class TimelineState(val elapsed: Float, val pearls: List<Pearl>, val done: Int, val nextOffsetSec: Int?) {
    val total: Int get() = pearls.size
}

/** Calculs de la frise de la séance en cours (ticket 068), purs et testés en JVM. */
object WavyTimelineModel {
    /**
     * Finesse de l'avancée de l'onde : 1/1000 de la séance (7,2 s pour 2 h). L'état ne change donc au plus qu'une
     * fois par pas, et le dessin n'est refait que si l'état change (ENF-8, CA5) ; une onde de 1 000 px n'avance
     * jamais de plus d'un pixel par pas.
     */
    const val STEPS: Int = 1_000

    private const val MS_PER_SECOND = 1_000L
    private const val SECONDS_PER_MINUTE = 60.0

    /**
     * État de la frise pour [session] et ses [intakes] à l'heure murale [nowMs] ; [current] : prise courante de l'écran
     * (triathlon, BUG-221 : jamais une prise d'un sport dépassé), sinon `ReminderPlan.current`.
     */
    fun of(
        session: SessionEntity,
        intakes: List<ScheduledIntakeEntity>,
        nowMs: Long,
        current: ScheduledIntakeEntity? = ReminderPlan.current(intakes)
    ): TimelineState {
        val durationSec = session.durationMin * SECONDS_PER_MINUTE
        val ordered = intakes.sortedWith(compareBy({ it.plannedOffsetSec }, { it.id }))
        val elapsedSec = ReminderPlan.elapsedMs(session, nowMs).toDouble() / MS_PER_SECOND
        return TimelineState(
            elapsed = quantize(fraction(elapsedSec, durationSec)),
            pearls = ordered.map { Pearl(fraction(it.plannedOffsetSec.toDouble(), durationSec), kindOf(it, current)) },
            done = intakes.count { it.status == IntakeStatus.TAKEN },
            nextOffsetSec = current?.plannedOffsetSec
        )
    }

    /** Nature d'une perle ; la prise courante (celle de « Pris » / « Sauté ») est toujours « en cours ». */
    fun kindOf(intake: ScheduledIntakeEntity, current: ScheduledIntakeEntity?): PearlKind = when {
        intake.status == IntakeStatus.TAKEN -> PearlKind.DONE
        intake.status == IntakeStatus.SKIPPED || intake.status == IntakeStatus.MISSED -> PearlKind.SKIPPED
        intake.status == IntakeStatus.FIRED || intake.id == current?.id -> PearlKind.CURRENT
        else -> PearlKind.UPCOMING
    }

    /** Part [value] / [total] bornée à 0..1 (0 si la durée est nulle). */
    fun fraction(value: Double, total: Double): Float =
        if (total > 0.0) (value / total).coerceIn(0.0, 1.0).toFloat() else 0f

    /**
     * BUG-130 (décision du chef de projet, délégation du porteur, 02/12/2026) : vrai si deux perles voisines sont à
     * moins de [minGap] l'une de l'autre sur une piste de [trackWidth] (même unité) ; les prises autres que la prise
     * en cours deviennent alors des traits fins, pour que l'onde reste visible. Une seule perle : jamais.
     */
    fun usesTicks(pearls: List<Pearl>, trackWidth: Float, minGap: Float): Boolean =
        pearls.map { it.position }.sorted().zipWithNext { a, b -> (b - a) * trackWidth }.any { it < minGap }

    /** Arrondi par défaut au pas de [STEPS]. */
    fun quantize(fraction: Float): Float = (floor(fraction.toDouble() * STEPS) / STEPS).toFloat()

    /** Heure de course de la prochaine prise pour la description (« 1:20 »). */
    fun formatNext(offsetSec: Int): String = ReminderPlan.formatSessionTime(offsetSec * MS_PER_SECOND)

    /**
     * Frise d'une séance sans rappel (ticket 084-g, maquette 084-a § 5) : perles d'après l'heure seule, jamais d'après
     * un état « pris » : heure passée = [PearlKind.PASSED] (gris plein, sans coche, BUG-207), prochaine ou
     * « Maintenant » = [PearlKind.CURRENT], à venir = [PearlKind.UPCOMING]. [done] vaut toujours 0.
     */
    fun silent(
        session: SessionEntity,
        stops: List<CompanionStop>,
        states: List<StopState>,
        nowMs: Long
    ): TimelineState {
        val durationSec = session.durationMin * SECONDS_PER_MINUTE
        val elapsedSec = ReminderPlan.elapsedMs(session, nowMs).toDouble() / MS_PER_SECOND
        val pearls = stops.zip(states) { stop, state ->
            val kind = when (state) {
                StopState.PASSED -> PearlKind.PASSED
                StopState.NOW, StopState.NEXT -> PearlKind.CURRENT
                StopState.LATER -> PearlKind.UPCOMING
            }
            Pearl(fraction(stop.offsetSec.toDouble(), durationSec), kind)
        }
        val next = CompanionPlanModel.current(states)?.let { stops[it].offsetSec }
        return TimelineState(quantize(fraction(elapsedSec, durationSec)), pearls, done = 0, nextOffsetSec = next)
    }
}

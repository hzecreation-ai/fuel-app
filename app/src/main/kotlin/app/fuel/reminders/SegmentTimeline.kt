package app.fuel.reminders

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import kotlin.math.roundToInt

/**
 * Un segment d'un triathlon sur l'axe de la séance en cours (ticket 085-e, ADR 014 § 4). Temps en ms **de séance**
 * (depuis le départ, hors pauses), comme `scheduled_intake.plannedOffsetSec`.
 *
 * @property plannedStartMs début prévu : somme des durées des segments précédents, transitions comprises.
 * @property startMs début effectif : heure confirmée par le bouton ([confirmed]) ou, sinon, fin effective du segment
 * précédent (passage automatique à la durée prévue).
 */
data class LiveSegment(
    val position: Int,
    val kind: SegmentKind,
    val sport: Sport?,
    val plannedStartMs: Long,
    val durationMs: Long,
    val startMs: Long,
    val confirmed: Boolean
) {
    val endMs: Long get() = startMs + durationMs

    /** Écart entre le début effectif et le début prévu (ms) : il décale les prises et rappels du segment. */
    val shiftMs: Long get() = startMs - plannedStartMs

    /** Rappels pendant ce segment : lu dans le catalogue des sports, par segment ; jamais en transition. */
    val remindersDuringEffort: Boolean get() = sport?.remindersDuringEffort == true
}

/**
 * Axe de temps d'un triathlon en cours (ticket 085-e, ADR 014 § 4), pur et testé en JVM :
 * - passage **automatique** au segment suivant à la durée prévue : le début d'un segment non confirmé est la fin du
 *   précédent ;
 * - le bouton « Je pars en vélo » confirme le **premier** segment non confirmé ([next]) ; son heure de début
 *   (`session_segment.startedAt`) devient son début effectif, et les prises de ce segment et des suivants sont décalées
 *   de l'écart réel / prévu ([effective]) ; les heures enregistrées des prises (`plannedOffsetSec`) ne changent pas ;
 * - pauses : l'heure de début d'un segment suit la convention des heures prévues des prises
 *   (`session.startedAt + pausedTotalMs + temps de séance`) ; à la reprise, celles des segments confirmés sont décalées
 *   de la durée de la pause (`SessionRepository.shiftSegmentStarts`), le temps de séance de chaque début reste donc fixe.
 */
class SegmentTimeline(val segments: List<LiveSegment>) {
    init {
        require(segments.isNotEmpty()) { "triathlon sans segment" }
    }

    /** Fin effective de la séance (ms de séance) : fin du dernier segment. */
    val endMs: Long get() = segments.last().endMs

    /** Segment en cours au temps de séance [elapsedMs] : le dernier commencé (le premier avant le départ). */
    fun current(elapsedMs: Long): LiveSegment = segments.lastOrNull { it.startMs <= elapsedMs } ?: segments.first()

    /** Segment que démarre le bouton : le premier non confirmé ; `null` quand tous le sont (course confirmée). */
    fun next(): LiveSegment? = segments.firstOrNull { !it.confirmed }

    fun segment(position: Int): LiveSegment? = segments.firstOrNull { it.position == position }

    /** Segment d'une prise : sa position (`segmentPosition`), sinon celui où tombe son heure prévue. */
    fun segmentOf(intake: ScheduledIntakeEntity): LiveSegment {
        intake.segmentPosition?.let { position -> segment(position)?.let { return it } }
        val plannedMs = intake.plannedOffsetSec * MS_PER_SECOND
        return segments.lastOrNull { it.plannedStartMs <= plannedMs } ?: segments.first()
    }

    /** Prise à son heure effective : heure prévue + écart du début de son segment (s). */
    fun effective(intake: ScheduledIntakeEntity): ScheduledIntakeEntity {
        val shiftSec = secondsOf(segmentOf(intake).shiftMs)
        return if (shiftSec == 0) intake else intake.copy(plannedOffsetSec = intake.plannedOffsetSec + shiftSec)
    }

    /** Toutes les prises à leur heure effective, dans l'ordre de l'échéancier. */
    fun effective(intakes: List<ScheduledIntakeEntity>): List<ScheduledIntakeEntity> =
        intakes.map(::effective).sortedWith(compareBy({ it.plannedOffsetSec }, { it.id }))

    companion object {
        private const val MS_PER_SECOND = 1_000L
        private const val MS_PER_MINUTE = 60_000L

        /**
         * Axe d'un triathlon ; `null` pour une séance simple ou sans segment. Segments pris dans l'ordre de leur
         * position ; un segment confirmé ne commence jamais avant le segment précédent.
         */
        fun of(session: SessionEntity, segments: List<SessionSegmentEntity>): SegmentTimeline? {
            if (session.format != SessionFormat.MULTISPORT || segments.isEmpty()) return null
            var planned = 0L
            var previousStart = 0L
            var previousEnd = 0L
            val live = segments.sortedBy { it.position }.mapIndexed { index, segment ->
                val durationMs = segment.durationMin.coerceAtLeast(0) * MS_PER_MINUTE
                val confirmedAt = segment.startedAt?.takeIf { session.startedAt != null }
                val start = when {
                    confirmedAt != null -> maxOf(elapsedAt(session, confirmedAt), previousStart)
                    index == 0 -> 0L
                    else -> previousEnd
                }
                LiveSegment(
                    position = segment.position,
                    kind = segment.kind,
                    sport = segment.sport,
                    plannedStartMs = planned,
                    durationMs = durationMs,
                    startMs = start,
                    confirmed = confirmedAt != null
                ).also {
                    planned += durationMs
                    previousStart = start
                    previousEnd = start + durationMs
                }
            }
            return SegmentTimeline(live)
        }

        /**
         * Temps de séance (ms) d'une heure de début de segment enregistrée [wallMs] : inverse de [startedAtFor]
         * (`session.startedAt + pausedTotalMs + temps de séance`).
         */
        fun elapsedAt(session: SessionEntity, wallMs: Long): Long =
            (wallMs - (session.startedAt ?: wallMs) - session.pausedTotalMs).coerceAtLeast(0)

        /**
         * Heure de début à enregistrer pour un segment confirmé à [nowMs] : l'heure réelle quand la séance tourne ; en
         * pause, l'heure du début de la pause (le temps de séance est figé), décalée de la pause à la reprise.
         */
        fun startedAtFor(session: SessionEntity, nowMs: Long): Long =
            (session.startedAt ?: nowMs) + session.pausedTotalMs + ReminderPlan.elapsedMs(session, nowMs)

        private fun secondsOf(ms: Long): Int = (ms / MS_PER_SECOND.toDouble()).roundToInt()
    }
}

/** Nom du segment (« Natation », « T1 », « Vélo », « T2 », « Course »), lu par sa position (ordre fixe, ADR 014). */
@StringRes
fun LiveSegment.labelRes(): Int = when (MultisportLeg.entries.firstOrNull { it.position == position }) {
    MultisportLeg.SWIM -> R.string.schedule_tri_leg_swim
    MultisportLeg.T1 -> R.string.schedule_tri_leg_t1
    MultisportLeg.T2 -> R.string.schedule_tri_leg_t2
    MultisportLeg.RUN -> R.string.schedule_tri_leg_run
    MultisportLeg.BIKE, null -> R.string.schedule_tri_leg_bike
}

package app.fuel.reminders

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import kotlin.math.roundToInt

/**
 * Un segment d'un triathlon sur l'axe de la séance en cours (ticket 085-e, ADR 014 § 4, amendé par le porteur le
 * 11/12/2026). Temps en ms **de séance** (depuis le départ, hors pauses), comme `scheduled_intake.plannedOffsetSec`.
 *
 * @property plannedStartMs début prévu : somme des durées des segments précédents, transitions comprises.
 * @property durationMs durée prévue du segment.
 * @property startMs début effectif : départ de la séance (natation), appui sur le bouton du sport ([confirmed]) ou fin
 * effective du segment précédent (passage automatique).
 * @property endMs fin effective : appui sur le bouton du sport suivant, sinon fin prévue ; pour un sport [held], fin
 * prévue allongée de [SegmentTimeline.SPORT_OVERRUN_LIMIT] (le sport ne passe pas seul au suivant avant).
 * @property confirmed heure de début posée (`session_segment.startedAt`) : départ de la séance ou bouton.
 * @property held sport démarré par l'athlète (« Démarrer la séance » pour la natation, bouton pour le vélo et la course) :
 * il ne passe pas de lui-même au segment suivant à sa durée prévue, seulement à la limite.
 */
data class LiveSegment(
    val position: Int,
    val kind: SegmentKind,
    val sport: Sport?,
    val plannedStartMs: Long,
    val durationMs: Long,
    val startMs: Long,
    val endMs: Long,
    val confirmed: Boolean,
    val held: Boolean = false
) {
    /** Fin à la durée prévue, comptée depuis le début effectif. */
    val expectedEndMs: Long get() = startMs + durationMs

    /** Écart entre le début effectif et le début prévu (ms) : il décale les prises et rappels du segment. */
    val shiftMs: Long get() = startMs - plannedStartMs

    /** Rappels pendant ce segment : lu dans le catalogue des sports, par segment ; jamais en transition. */
    val remindersDuringEffort: Boolean get() = sport?.remindersDuringEffort == true
}

/**
 * Axe de temps d'un triathlon en cours (ticket 085-e, ADR 014 § 4 amendé par les décisions du porteur du 11/12/2026),
 * pur et testé en JVM :
 * - **un appui par sport** : le bouton nomme le prochain sport (« Je pars à vélo » pendant la natation ou T1, « Je pars
 *   courir » pendant le vélo ou T2, [next]) ; il pose l'heure de début de ce sport (`session_segment.startedAt`), qui
 *   termine du même coup le sport précédent et la transition qui les sépare ; les transitions n'ont pas d'appui ;
 * - un sport **démarré par l'athlète** ([LiveSegment.held] : la natation au départ de la séance, le vélo et la course par
 *   le bouton) ne passe pas seul au suivant à sa durée prévue, mais à sa durée prévue + [SPORT_OVERRUN_LIMIT] ; ensuite
 *   (et pour un sport passé automatiquement), passage automatique à la durée prévue ;
 * - les prises d'un segment et des suivants sont décalées de l'écart réel / prévu de son début ([effective]) ; les
 *   heures enregistrées des prises (`plannedOffsetSec`) ne changent pas ;
 * - pauses : l'heure de début d'un segment suit la convention des heures prévues des prises
 *   (`session.startedAt + pausedTotalMs + temps de séance`) ; à la reprise, celles des segments confirmés sont décalées
 *   de la durée de la pause, le temps de séance de chaque début reste donc fixe.
 */
class SegmentTimeline(val segments: List<LiveSegment>) {
    init {
        require(segments.isNotEmpty()) { "triathlon sans segment" }
    }

    /** Fin effective de la séance (ms de séance) : fin du dernier segment. */
    val endMs: Long get() = segments.last().endMs

    /** Segment en cours au temps de séance [elapsedMs] : le dernier commencé (le premier avant le départ). */
    fun current(elapsedMs: Long): LiveSegment = segments.lastOrNull { it.startMs <= elapsedMs } ?: segments.first()

    /**
     * Sport que démarre le bouton au temps de séance [elapsedMs] : le premier sport après le segment en cours (le vélo
     * pendant la natation ou T1, la course pendant le vélo ou T2) ; `null` pendant la course (rien après) ou s'il est
     * déjà démarré.
     */
    fun next(elapsedMs: Long): LiveSegment? {
        val current = current(elapsedMs)
        return segments.firstOrNull { it.position > current.position && it.sport != null }?.takeUnless { it.confirmed }
    }

    /**
     * Sport que l'appui démarre **vraiment** au temps de séance [elapsedMs] : [next], sauf si le sport en cours, démarré
     * par l'athlète ([LiveSegment.held] : « Démarrer la séance » pour la natation, bouton pour le vélo), a commencé il y
     * a moins de [MIN_SPORT_BEFORE_NEXT_MS] (BUG-215 : un double appui sur « Je pars à vélo », le bouton devenu
     * « Je pars courir » au même endroit, démarrait aussi la course et retirait tous les rappels du vélo).
     */
    fun startable(elapsedMs: Long): LiveSegment? {
        val next = next(elapsedMs) ?: return null
        val current = current(elapsedMs)
        val tooSoon = current.held && current.sport != null && elapsedMs - current.startMs < MIN_SPORT_BEFORE_NEXT_MS
        return next.takeUnless { tooSoon }
    }

    /**
     * Fin de séance à afficher au temps de séance [elapsedMs] : [endMs], sans la marge d'un sport en cours démarré par
     * l'athlète ([LiveSegment.held]) tant qu'elle n'est pas consommée (on annonce la fin prévue, pas la limite).
     */
    fun projectedEndMs(elapsedMs: Long): Long {
        val current = current(elapsedMs)
        if (!current.held || current == segments.last()) return endMs
        val margin = current.endMs - maxOf(elapsedMs, current.expectedEndMs)
        return endMs - margin.coerceAtLeast(0)
    }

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

    /**
     * Prises encore prescrites, à leur heure effective : [effective] sans les prises **en attente** tombées après la fin
     * effective de leur segment (sport terminé en avance par le bouton du suivant : « Je pars courir » arrête les prises
     * du vélo) ; une prise déjà notifiée ou décidée reste affichée.
     */
    fun prescribed(intakes: List<ScheduledIntakeEntity>): List<ScheduledIntakeEntity> =
        effective(intakes).filter { it.status != IntakeStatus.PENDING || !isAfterItsSegment(it) }

    /**
     * BUG-221 : prise d'un segment **dépassé** au temps de séance [elapsedMs] : un sport placé après son segment a déjà
     * commencé (bouton « Je pars courir » ou passage automatique). En T2, la prise du vélo n'est pas encore dépassée
     * (BUG-219 : elle peut y être prise) ; dès le départ de la course, elle l'est. Son statut ne change pas : restée sans
     * réponse, elle passe « Non confirmé » à la fin de la séance (défaut D3), rien de plus.
     */
    fun isPassed(intake: ScheduledIntakeEntity, elapsedMs: Long): Boolean {
        val own = segmentOf(intake)
        return segments.any { it.sport != null && it.position > own.position && it.startMs <= elapsedMs }
    }

    /**
     * BUG-221 (règle du 11/12/2026, avis PO « on ne compense pas en course ») : prise sur laquelle agissent « Pris » /
     * « Sauté » au temps de séance [elapsedMs] : [ReminderPlan.current] sans les prises d'un segment dépassé
     * ([isPassed]). Une prise du vélo restée sans réponse n'est donc jamais la prise « À prendre » de la course : elle
     * n'est ni reportée ni fusionnée avec la première prise de la course, qui s'affiche à son heure.
     */
    fun currentIntake(intakes: List<ScheduledIntakeEntity>, elapsedMs: Long): ScheduledIntakeEntity? =
        ReminderPlan.current(intakes.filterNot { isPassed(it, elapsedMs) })

    /**
     * BUG-219 / BUG-222 : segment « calme » au temps de séance [elapsedMs] : le segment en cours n'a pas de rappel
     * (natation, T1, T2) et la prise courante [current] n'est pas due (ni notifiée, ni à son heure). Ni « Pris » ni
     * « Sauté » alors, à l'écran comme dans la notification ; une prise due reste répondable.
     */
    fun quiet(elapsedMs: Long, current: ScheduledIntakeEntity?): Boolean {
        if (current(elapsedMs).remindersDuringEffort) return false
        val due = current != null &&
            (current.status == IntakeStatus.FIRED || current.plannedOffsetSec * MS_PER_SECOND <= elapsedMs)
        return !due
    }

    /** Prise (à son heure effective) tombée après la fin effective de son segment. */
    private fun isAfterItsSegment(effectiveIntake: ScheduledIntakeEntity): Boolean =
        effectiveIntake.plannedOffsetSec * MS_PER_SECOND > segmentOf(effectiveIntake).endMs

    companion object {
        /**
         * Marge d'un sport démarré par l'athlète (décision du porteur du 11/12/2026) : sans appui sur le bouton du sport
         * suivant, il passe seul au segment suivant à sa durée prévue + 50 %, plus tôt jamais.
         */
        const val SPORT_OVERRUN_LIMIT = 0.5

        /**
         * Durée minimale (temps de séance) d'un sport démarré par l'athlète avant que le bouton puisse démarrer le sport
         * suivant (BUG-215, anti double appui) : 1 min.
         */
        const val MIN_SPORT_BEFORE_NEXT_MS = 60_000L

        private const val MS_PER_SECOND = 1_000L
        private const val MS_PER_MINUTE = 60_000L

        /**
         * Axe d'un triathlon ; `null` pour une séance simple ou sans segment. Segments pris dans l'ordre de leur
         * position ; l'heure de début d'une transition n'est pas lue (elle passe toujours d'elle-même), celle d'un sport
         * ne le place jamais avant le début du sport précédent.
         */
        fun of(session: SessionEntity, segments: List<SessionSegmentEntity>): SegmentTimeline? {
            if (session.format != SessionFormat.MULTISPORT || segments.isEmpty()) return null
            val sorted = segments.sortedBy { it.position }
            val started = session.startedAt != null
            val plannedStarts = sorted.runningFold(0L) { sum, segment -> sum + durationOf(segment) }
            // Début confirmé (temps de séance) d'un sport : départ de la séance pour le premier, bouton pour les autres.
            val firstSport = sorted.indexOfFirst { it.sport != null }
            fun confirmedAt(index: Int): Long? {
                val segment = sorted[index]
                if (!started || segment.sport == null) return null
                return segment.startedAt?.let { elapsedAt(session, it) } ?: if (index == firstSport) 0L else null
            }
            val live = ArrayList<LiveSegment>(sorted.size)
            var cursor = 0L
            var index = 0
            while (index < sorted.size) {
                val segment = sorted[index]
                val confirmedAt = confirmedAt(index)
                val held = confirmedAt != null
                val start = if (index == firstSport) cursor else maxOf(cursor, confirmedAt ?: cursor)
                if (segment.sport == null) {
                    // Transition sans sport avant elle (pas dans un triathlon) : à sa durée prévue.
                    live += segment.toLive(plannedStarts[index], start, start + durationOf(segment), false, false)
                    cursor = start + durationOf(segment)
                    index++
                    continue
                }
                val nextSport = (index + 1 until sorted.size).firstOrNull { sorted[it].sport != null }
                val duration = durationOf(segment)
                val natural = if (held && nextSport != null) {
                    start + (duration * (1 + SPORT_OVERRUN_LIMIT)).toLong()
                } else {
                    start + duration
                }
                val nextConfirmed = nextSport?.let(::confirmedAt)?.coerceAtLeast(start)
                val end = if (nextConfirmed != null) minOf(nextConfirmed, natural) else natural
                live += segment.toLive(plannedStarts[index], start, end, segment.startedAt != null && started, held)
                // Transitions jusqu'au sport suivant : d'elles-mêmes, à leur durée prévue, closes par son bouton.
                cursor = end
                val lastTransition = (nextSport ?: sorted.size) - 1
                for (t in index + 1..lastTransition) {
                    val transition = sorted[t]
                    val transitionEnd = when {
                        nextConfirmed == null -> cursor + durationOf(transition)
                        t == lastTransition -> maxOf(cursor, nextConfirmed)
                        else -> minOf(cursor + durationOf(transition), nextConfirmed)
                    }
                    live += transition.toLive(plannedStarts[t], cursor, transitionEnd, false, false)
                    cursor = transitionEnd
                }
                index = lastTransition + 1
            }
            return SegmentTimeline(live)
        }

        private fun durationOf(segment: SessionSegmentEntity): Long =
            segment.durationMin.coerceAtLeast(0) * MS_PER_MINUTE

        private fun SessionSegmentEntity.toLive(
            plannedStartMs: Long,
            startMs: Long,
            endMs: Long,
            confirmed: Boolean,
            held: Boolean
        ) = LiveSegment(
            position = position,
            kind = kind,
            sport = sport,
            plannedStartMs = plannedStartMs,
            durationMs = durationOf(this),
            startMs = startMs,
            endMs = maxOf(startMs, endMs),
            confirmed = confirmed,
            held = held
        )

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

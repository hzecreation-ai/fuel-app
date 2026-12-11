package app.fuel.feature.live

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.reminders.LiveSegment
import app.fuel.reminders.SegmentTimeline
import app.fuel.reminders.labelRes

/**
 * Bloc « segment » d'un triathlon en cours (ticket 085-e) à l'instant [elapsedMs] (temps de séance, hors pauses).
 *
 * @property current segment en cours (départ, bouton du sport ou passage automatique).
 * @property inSegmentMs temps passé dans ce segment.
 * @property following segment qui suit dans l'ordre ; `null` pendant la course.
 * @property followingInMs temps avant le passage à [following] : fin prévue du segment en cours ; `null` quand elle est
 * dépassée pour un sport démarré par l'athlète (il attend son appui, jusqu'à la limite) ou sans segment suivant.
 * @property next sport que démarre le bouton (« Je pars à vélo », « Je pars courir ») ; `null` pendant la course.
 * @property nextEnabled bouton actionnable : faux pendant la première minute d'un sport démarré par l'athlète
 * ([SegmentTimeline.startable], BUG-215 : double appui) ; le bouton et son libellé restent affichés.
 */
data class TriathlonLiveState(
    val current: LiveSegment,
    val inSegmentMs: Long,
    val following: LiveSegment?,
    val followingInMs: Long?,
    val next: LiveSegment?,
    val nextEnabled: Boolean = next != null
)

/** Règles pures de l'affichage d'un triathlon en cours (ticket 085-e), testées en JVM. */
object TriathlonLiveModel {
    fun state(timeline: SegmentTimeline, elapsedMs: Long): TriathlonLiveState {
        val current = timeline.current(elapsedMs)
        val following = timeline.segments.firstOrNull { it.position > current.position }
        // Sport démarré par l'athlète : on annonce sa fin prévue, pas la limite ; une fois dépassée, plus de compte à
        // rebours (le segment suivant commence à l'appui, ou à la limite).
        val passageInMs = (if (current.held) current.expectedEndMs else current.endMs) - elapsedMs
        return TriathlonLiveState(
            current = current,
            inSegmentMs = (elapsedMs - current.startMs).coerceAtLeast(0),
            following = following,
            followingInMs = when {
                following == null -> null
                current.held && passageInMs <= 0 -> null
                else -> passageInMs.coerceAtLeast(0)
            },
            next = timeline.next(elapsedMs),
            nextEnabled = timeline.startable(elapsedMs) != null
        )
    }

    /**
     * Minutes passées dans un segment, arrondies à la minute inférieure (« 23 min », avis du PO du 11/12/2026 : « 0:23 »
     * se lisait 23 secondes).
     */
    fun elapsedMinutes(ms: Long): Double = (ms.coerceAtLeast(0) / MS_PER_MINUTE).toDouble()

    /** Minutes avant un passage, arrondies à la minute supérieure (jamais « dans 0 min » tant qu'il reste du temps). */
    fun remainingMinutes(ms: Long): Double = ((ms.coerceAtLeast(0) + MS_PER_MINUTE - 1) / MS_PER_MINUTE).toDouble()

    private const val MS_PER_MINUTE = 60_000L

    /** Nom du segment (« Natation », « T1 », « Vélo », « T2 », « Course »), lu par sa position (ordre fixe). */
    @StringRes
    fun labelRes(segment: LiveSegment): Int = segment.labelRes()

    /**
     * Libellé du bouton qui **nomme le sport qu'il démarre** (décision du porteur du 11/12/2026, un appui par sport) :
     * « Je pars courir » pour la course, « Je pars à vélo » sinon.
     */
    @StringRes
    fun startLabelRes(segment: LiveSegment): Int =
        if (MultisportLeg.entries.firstOrNull { it.position == segment.position } == MultisportLeg.RUN) {
            R.string.live_tri_start_run
        } else {
            R.string.live_tri_start_bike
        }

    /**
     * Phrase sous le segment en cours : « Rien à prendre pendant la natation. » / « … pendant la transition. » pour un
     * segment sans rappel ; « Bois selon ta soif. » pour un vélo ou une course sans aucune prise prévue (triathlon sans
     * glucides, décision du porteur du 11/12/2026) ; `null` sinon.
     */
    @StringRes
    fun quietRes(segment: LiveSegment, timeline: SegmentTimeline, intakes: List<ScheduledIntakeEntity>): Int? = when {
        segment.sport == null -> R.string.live_tri_quiet_transition
        !segment.remindersDuringEffort -> R.string.live_tri_quiet_swim
        intakes.none { timeline.segmentOf(it).position == segment.position } -> R.string.result_tri_drink_to_thirst
        else -> null
    }
}

package app.fuel.feature.live

import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.reminders.LiveSegment
import app.fuel.reminders.SegmentTimeline
import app.fuel.reminders.labelRes

/**
 * Bloc « segment » d'un triathlon en cours (ticket 085-e) à l'instant [elapsedMs] (temps de séance, hors pauses).
 *
 * @property current segment en cours (passage automatique à la durée prévue, ou confirmé par le bouton).
 * @property inSegmentMs temps passé dans ce segment.
 * @property following segment qui suit dans l'ordre ; `null` pendant la course.
 * @property followingInMs temps avant le passage automatique à [following].
 * @property next segment que démarre le bouton (premier non confirmé) ; `null` quand tous le sont.
 */
data class TriathlonLiveState(
    val current: LiveSegment,
    val inSegmentMs: Long,
    val following: LiveSegment?,
    val followingInMs: Long,
    val next: LiveSegment?
)

/** Règles pures de l'affichage d'un triathlon en cours (ticket 085-e), testées en JVM. */
object TriathlonLiveModel {
    fun state(timeline: SegmentTimeline, elapsedMs: Long): TriathlonLiveState {
        val current = timeline.current(elapsedMs)
        val following = timeline.segments.firstOrNull { it.position > current.position }
        return TriathlonLiveState(
            current = current,
            inSegmentMs = (elapsedMs - current.startMs).coerceAtLeast(0),
            following = following,
            followingInMs = following?.let { (it.startMs - elapsedMs).coerceAtLeast(0) } ?: 0,
            next = timeline.next()
        )
    }

    /** Nom du segment (« Natation », « T1 », « Vélo », « T2 », « Course »), lu par sa position (ordre fixe). */
    @StringRes
    fun labelRes(segment: LiveSegment): Int = segment.labelRes()

    /** Libellé du bouton qui **nomme le segment qu'il démarre** (« Je pars en vélo », ADR 014 § 4). */
    @StringRes
    fun startLabelRes(segment: LiveSegment): Int = when (legOf(segment)) {
        MultisportLeg.SWIM -> R.string.live_tri_start_swim
        MultisportLeg.T1 -> R.string.live_tri_start_t1
        MultisportLeg.BIKE -> R.string.live_tri_start_bike
        MultisportLeg.T2 -> R.string.live_tri_start_t2
        MultisportLeg.RUN -> R.string.live_tri_start_run
    }

    /**
     * Phrase d'un segment sans rappel (natation, transitions : téléphone hors de portée) ; `null` pour un segment avec
     * rappels (vélo, course).
     */
    @StringRes
    fun quietRes(segment: LiveSegment): Int? = when {
        segment.remindersDuringEffort -> null
        segment.sport == null -> R.string.live_tri_quiet_transition
        else -> R.string.live_tri_quiet_swim
    }

    private fun legOf(segment: LiveSegment): MultisportLeg =
        MultisportLeg.entries.firstOrNull { it.position == segment.position } ?: MultisportLeg.BIKE
}

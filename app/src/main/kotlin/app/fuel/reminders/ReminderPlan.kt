package app.fuel.reminders

import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionStatus

/**
 * Un rappel de la séance en cours (ticket 015).
 *
 * @property key identifiant stable dans la séance : `i<id>` pour une prise enregistrée (`ScheduledIntakeEntity`),
 * `h<n>` pour un rappel de boisson seul (« Bidon 1 à finir », gorgées, ticket 028), recalculé et non enregistré.
 * @property intakeId prise enregistrée ; `null` pour un rappel de boisson seul.
 * @property offsetSec décalage depuis le départ, hors pauses (s).
 * @property title titre de la notification « Prises » (≤ 40 caractères, relais montre / compteur, RAP-2 CA2).
 * @property text texte de la notification (≤ 40 caractères).
 */
data class LiveReminder(val key: String, val intakeId: Long?, val offsetSec: Int, val title: String, val text: String)

/**
 * Logique pure des rappels de la séance en cours (aucune dépendance Android, testée en JVM).
 *
 * Le plan est exprimé en **heure murale** (`SessionEntity.startedAt`, epoch ms) pour survivre à un redémarrage
 * (l'horloge `elapsedRealtime` repart de 0) ; la conversion vers `ELAPSED_REALTIME_WAKEUP` se fait à la
 * programmation de chaque alarme (`ReminderScheduler`). Limite connue : un changement manuel de l'heure pendant la
 * séance décale les rappels suivants (note du ticket 002).
 */
object ReminderPlan {
    /** Longueur maximale des textes de notification (relais montre / compteur, architecture §8.3). */
    const val MAX_NOTIFICATION_TEXT = 40

    /** Au-delà de ce retard, une prise rattrapée (redémarrage, alarme perdue) est déclarée manquée sans notification. */
    const val CATCH_UP_LIMIT_MS = 5 * 60_000L

    /** Mode dégradé (`setWindow`, fenêtre portée à 10 min par Android 12+) : 10 min de fenêtre + 5 min. */
    const val DEGRADED_CATCH_UP_LIMIT_MS = 15 * 60_000L

    /**
     * Alarmes programmées à la fois (note du ticket 007) : Android limite le nombre d'alarmes en attente par appli
     * (≈ 500) alors qu'un échéancier peut compter 600 prises. Les suivantes sont programmées au fil des déclenchements.
     */
    const val MAX_SCHEDULED_ALARMS = 50

    private const val MS_PER_SECOND = 1_000L
    private const val SECONDS_PER_MINUTE = 60L
    private const val MINUTES_PER_HOUR = 60L

    /** Temps de séance écoulé hors pauses (ms) : figé pendant une pause et après l'arrêt. */
    fun elapsedMs(session: SessionEntity, nowWallMs: Long): Long {
        val start = session.startedAt ?: return 0
        val end = when (session.status) {
            SessionStatus.PAUSED -> session.pausedAt ?: nowWallMs
            SessionStatus.DONE, SessionStatus.ABANDONED -> session.endedAt ?: nowWallMs
            else -> nowWallMs
        }
        return (end - start - session.pausedTotalMs).coerceAtLeast(0)
    }

    /** Heure murale prévue d'un rappel pour une séance en cours (les pauses terminées décalent le plan). */
    fun plannedWallMs(session: SessionEntity, offsetSec: Int): Long =
        (session.startedAt ?: 0L) + session.pausedTotalMs + offsetSec * MS_PER_SECOND

    /**
     * Rappel encore à envoyer : prise `PENDING`, ou rappel de boisson seul dont l'heure n'est pas passée (non
     * enregistré : il n'est jamais rattrapé).
     */
    fun isPending(reminder: LiveReminder, statuses: Map<Long, IntakeStatus>, session: SessionEntity, nowWallMs: Long) =
        when (val id = reminder.intakeId) {
            null -> plannedWallMs(session, reminder.offsetSec) > nowWallMs
            else -> statuses[id] == IntakeStatus.PENDING
        }

    /** Prises `PENDING` échues (alarme perdue ou mode dégradé) ; vide hors séance `RUNNING`. */
    fun due(
        session: SessionEntity,
        reminders: List<LiveReminder>,
        statuses: Map<Long, IntakeStatus>,
        nowWallMs: Long
    ): List<LiveReminder> = if (session.status != SessionStatus.RUNNING) {
        emptyList()
    } else {
        reminders.filter {
            it.intakeId != null && statuses[it.intakeId] == IntakeStatus.PENDING &&
                plannedWallMs(session, it.offsetSec) <= nowWallMs
        }
    }

    /** Les [limit] prochains rappels à programmer (heure future, encore à envoyer), dans l'ordre. */
    fun upcoming(
        session: SessionEntity,
        reminders: List<LiveReminder>,
        statuses: Map<Long, IntakeStatus>,
        nowWallMs: Long,
        limit: Int = MAX_SCHEDULED_ALARMS
    ): List<LiveReminder> = if (session.status != SessionStatus.RUNNING) {
        emptyList()
    } else {
        reminders.asSequence()
            .filter { plannedWallMs(session, it.offsetSec) > nowWallMs && isPending(it, statuses, session, nowWallMs) }
            .sortedBy { it.offsetSec }
            .take(limit)
            .toList()
    }

    /** Prise sur laquelle agissent « Pris » / « Sauté » : la plus ancienne notifiée sans réponse, sinon la prochaine. */
    fun current(intakes: List<ScheduledIntakeEntity>): ScheduledIntakeEntity? {
        val ordered = intakes.sortedWith(compareBy({ it.plannedOffsetSec }, { it.id }))
        return ordered.firstOrNull { it.status == IntakeStatus.FIRED }
            ?: ordered.firstOrNull { it.status == IntakeStatus.PENDING }
    }

    /** Durée au format `h:mm` (« 1:20 »), comme sur un compteur. */
    fun formatSessionTime(ms: Long): String {
        val totalMinutes = ms.coerceAtLeast(0) / (SECONDS_PER_MINUTE * MS_PER_SECOND)
        return "%d:%02d".format(totalMinutes / MINUTES_PER_HOUR, totalMinutes % MINUTES_PER_HOUR)
    }

    /** Chrono `h:mm:ss` (« 1:12:45 »). */
    fun formatChrono(ms: Long): String {
        val totalSeconds = ms.coerceAtLeast(0) / MS_PER_SECOND
        val hours = totalSeconds / (SECONDS_PER_MINUTE * MINUTES_PER_HOUR)
        val minutes = totalSeconds / SECONDS_PER_MINUTE % MINUTES_PER_HOUR
        return "%d:%02d:%02d".format(hours, minutes, totalSeconds % SECONDS_PER_MINUTE)
    }

    /** Compte à rebours `m:ss` (« 6:20 »), `h:mm:ss` au-delà d'une heure ; arrondi à la seconde supérieure. */
    fun formatCountdown(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0) + MS_PER_SECOND - 1) / MS_PER_SECOND
        val hours = totalSeconds / (SECONDS_PER_MINUTE * MINUTES_PER_HOUR)
        val minutes = totalSeconds / SECONDS_PER_MINUTE % MINUTES_PER_HOUR
        val seconds = totalSeconds % SECONDS_PER_MINUTE
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
    }

    /** Tronque un texte de notification à [MAX_NOTIFICATION_TEXT] caractères (ellipse comprise). */
    fun fitNotificationText(text: String): String {
        if (text.length <= MAX_NOTIFICATION_TEXT) return text
        var cut = MAX_NOTIFICATION_TEXT - 1
        // Pas de paire de substitution coupée (émoji).
        if (Character.isLowSurrogate(text[cut])) cut--
        return text.take(cut).trimEnd() + "…"
    }
}

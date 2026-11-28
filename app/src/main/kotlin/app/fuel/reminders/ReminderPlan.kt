package app.fuel.reminders

/**
 * Logique pure de l'échéancier du PoC (aucune dépendance Android, testée en JVM).
 *
 * Le plan est exprimé en heure murale (ms epoch) pour survivre à un redémarrage (l'horloge
 * `elapsedRealtime` repart de 0) ; la conversion vers `ELAPSED_REALTIME_WAKEUP` se fait à la
 * programmation de chaque alarme (voir `ReminderScheduler`).
 */
object ReminderPlan {
    /** Longueur maximale des textes de notification (relais montre / compteur, architecture §8.3). */
    const val MAX_NOTIFICATION_TEXT = 40

    /** Au-delà de ce retard, une prise rattrapée après redémarrage est déclarée manquée plutôt que notifiée. */
    const val CATCH_UP_LIMIT_MS = 5 * 60_000L

    fun plannedWallMs(session: PocSession, index: Int): Long {
        require(index in 1..session.intakeCount) { "index hors plan : $index" }
        return session.startWallMs + session.pausedTotalMs + index * session.intervalMs
    }

    /** Temps de séance (hors pauses) au moment de la prise [index]. */
    fun sessionTimeMs(session: PocSession, index: Int): Long = index * session.intervalMs

    fun pendingIndices(session: PocSession): List<Int> =
        (1..session.intakeCount).filterNot { it in session.handledIndices }

    fun nextPending(session: PocSession): Int? = pendingIndices(session).firstOrNull()

    /** Prises en attente dont l'heure est passée ; vide si la séance n'est pas en cours. */
    fun dueIndices(session: PocSession, nowWallMs: Long): List<Int> = if (session.status != SessionStatus.RUNNING) {
        emptyList()
    } else {
        pendingIndices(session).filter { plannedWallMs(session, it) <= nowWallMs }
    }

    fun markHandled(session: PocSession, index: Int): PocSession {
        val handled = session.handledIndices + index
        val finished = handled.size >= session.intakeCount
        return session.copy(
            handledIndices = handled,
            status = if (finished && session.status == SessionStatus.RUNNING) SessionStatus.FINISHED else session.status
        )
    }

    fun pause(session: PocSession, nowWallMs: Long): PocSession {
        if (session.status != SessionStatus.RUNNING) return session
        return session.copy(status = SessionStatus.PAUSED, pauseStartWallMs = nowWallMs)
    }

    /** Reprise : la durée de pause décale toutes les prises restantes (RAP-1 CA3). */
    fun resume(session: PocSession, nowWallMs: Long): PocSession {
        val pauseStart = session.pauseStartWallMs
        if (session.status != SessionStatus.PAUSED || pauseStart == null) return session
        return session.copy(
            status = SessionStatus.RUNNING,
            pausedTotalMs = session.pausedTotalMs + (nowWallMs - pauseStart).coerceAtLeast(0),
            pauseStartWallMs = null
        )
    }

    /** Durée au format `h:mm` (« 1:20 »), comme sur un compteur. */
    fun formatSessionTime(ms: Long): String {
        val totalMinutes = ms.coerceAtLeast(0) / 60_000
        return "%d:%02d".format(totalMinutes / 60, totalMinutes % 60)
    }

    /** Tronque un texte de notification à [MAX_NOTIFICATION_TEXT] caractères (ellipse comprise). */
    fun fitNotificationText(text: String): String =
        if (text.length <= MAX_NOTIFICATION_TEXT) text else text.take(MAX_NOTIFICATION_TEXT - 1) + "…"
}

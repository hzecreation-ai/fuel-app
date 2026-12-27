package app.fuel.reminders

/**
 * Calendrier du rappel de départ d'une séance (ticket 126, décision du porteur du 27/12/2026 ; ADR 015 § 3.4). Pur :
 * aucune horloge ni Android, toutes les heures en epoch ms.
 *
 * - Premier rappel à l'heure prévue [startAt] (H), puis relance toutes les 5 min ([RELAUNCH_MS]).
 * - Limite [limitAt] : 1 h après H ([LIMIT_MS]), jamais après la fin prévue de la séance (H + durée) ; aucun rappel
 *   après elle. « Dans 5 min » ne la repousse pas.
 * - [anchor] : H, ou l'heure de la relance demandée par « Dans 5 min » (ou un balayage) ; les relances suivantes
 *   repartent de là, de 5 min en 5 min.
 * - Le dernier rappel ([lastAlertAt]) annonce qu'il est le dernier ; la notification est retirée 5 min après
 *   ([removeAt]).
 */
data class DepartureCycle(val startAt: Long, val limitAt: Long, val anchor: Long = startAt) {
    init {
        require(anchor in startAt..limitAt) { "relance hors de la fenêtre du rappel" }
    }

    /** Dernier rappel : la dernière relance de la grille de [anchor] qui ne dépasse pas [limitAt]. */
    val lastAlertAt: Long get() = anchor + (limitAt - anchor) / RELAUNCH_MS * RELAUNCH_MS

    /** Retrait de la notification, 5 min après le dernier rappel (le temps d'appuyer). */
    val removeAt: Long get() = lastAlertAt + RELAUNCH_MS

    /**
     * Prochain rappel **après** [now] (tolérance [tolerance] : une alarme exacte en avance de quelques
     * millisecondes ne refait pas sonner la même relance), `null` après le dernier.
     */
    fun nextAlertAfter(now: Long, tolerance: Long = TOLERANCE_MS): Long? {
        val from = now + tolerance
        if (from < anchor) return anchor
        val next = anchor + ((from - anchor) / RELAUNCH_MS + 1) * RELAUNCH_MS
        return next.takeIf { it <= limitAt }
    }

    /**
     * Ce que le rappel doit montrer à [now], et l'heure de la prochaine alarme. [tolerance] : seulement pour le tir
     * d'une alarme ; un recalcul sans alarme (ouverture de l'appli, écriture en base) juste avant l'heure prévue ou une
     * relance ne doit ni afficher la notification sans son, ni sauter cette relance (revue + QA 126).
     */
    fun phaseAt(now: Long, tolerance: Long = TOLERANCE_MS): DeparturePhase = when {
        now + tolerance < startAt -> DeparturePhase.Waiting(alarmAt = startAt)

        now + tolerance < anchor -> DeparturePhase.Snoozed(alarmAt = anchor)

        now < removeAt -> {
            val next = nextAlertAfter(now, tolerance)
            DeparturePhase.Showing(alarmAt = next ?: removeAt, last = next == null)
        }

        else -> DeparturePhase.Over
    }

    /**
     * « Dans 5 min » (ou balayage) à [now] : relance 5 min après l'appui ; `null` si elle tomberait après [limitAt]
     * (le rappel s'arrête : la limite n'est jamais repoussée).
     */
    fun snoozedAt(now: Long): DepartureCycle? {
        val at = now + RELAUNCH_MS
        return if (at > limitAt) null else copy(anchor = at.coerceAtLeast(startAt))
    }

    companion object {
        const val RELAUNCH_MS: Long = 5 * 60_000L
        const val LIMIT_MS: Long = 60 * 60_000L

        /** Fenêtre la plus longue d'un rappel : limite plus retrait (séances lues à partir de maintenant − cette durée). */
        const val MAX_WINDOW_MS: Long = LIMIT_MS + RELAUNCH_MS

        /** Écart toléré sur l'heure d'une alarme exacte. */
        const val TOLERANCE_MS: Long = 2_000L

        /** Cycle d'une séance prévue à [startAt] pour [durationMin] minutes (limite : 1 h, ou la fin si plus tôt). */
        fun of(startAt: Long, durationMin: Int, anchor: Long? = null): DepartureCycle {
            val limit = startAt + minOf(LIMIT_MS, durationMin.coerceAtLeast(0) * 60_000L)
            return DepartureCycle(startAt, limit, anchor?.coerceIn(startAt, limit) ?: startAt)
        }
    }
}

/** État du rappel de départ à un instant donné ([DepartureCycle.phaseAt]). */
sealed interface DeparturePhase {
    /** Avant l'heure prévue : aucune notification, alarme (heure murale) à l'heure prévue. */
    data class Waiting(val alarmAt: Long) : DeparturePhase

    /** « Dans 5 min » appuyé : notification retirée jusqu'à [alarmAt]. */
    data class Snoozed(val alarmAt: Long) : DeparturePhase

    /** Notification affichée ; prochaine relance (ou retrait si [last]) à [alarmAt]. */
    data class Showing(val alarmAt: Long, val last: Boolean) : DeparturePhase

    /** Fenêtre passée : plus rien. */
    data object Over : DeparturePhase
}

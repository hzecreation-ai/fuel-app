package app.fuel.reminders

/** Méthode `AlarmManager` utilisée pour chaque prise (ADR 003, variantes A et B du ticket 002). */
enum class AlarmVariant {
    /** Variante A : `setExactAndAllowWhileIdle` (horloge `ELAPSED_REALTIME_WAKEUP`). */
    EXACT_ALLOW_WHILE_IDLE,

    /** Variante B : `setAlarmClock` (sort de Doze, affiche l'icône réveil). */
    ALARM_CLOCK
}

/** Service de premier plan « Séance en cours » : absent ou type `specialUse` (ADR 003 ; `health` écarté au PoC). */
enum class FgsMode { NONE, SPECIAL_USE }

enum class SessionStatus { RUNNING, PAUSED, FINISHED, STOPPED }

/** Origine du déclenchement d'une prise, journalisée pour comparer les mécanismes. */
enum class FireSource {
    /** Alarme `AlarmManager` (exacte, réveil, ou fenêtre en mode dégradé). */
    ALARM,

    /** Minuterie interne du service de premier plan (mode dégradé sans alarme exacte). */
    TIMER,

    /** Rattrapage après redémarrage / mise à jour / changement d'autorisation. */
    RESCHEDULE,

    /** Action de l'utilisateur (écran de debug, notification). */
    USER
}

enum class LogEvent {
    STARTED,
    FIRED,
    TAKEN,
    SKIPPED,
    MISSED,
    PAUSED,
    RESUMED,
    STOPPED,
    FINISHED,
    RESCHEDULED,
    FGS_ERROR
}

/**
 * Séance de test du PoC. Les prises sont numérotées de 1 à [intakeCount] ; la prise `i` est prévue à
 * `startWallMs + pausedTotalMs + i × intervalMs` (heure murale, voir [ReminderPlan]).
 */
data class PocSession(
    val id: Long,
    val startWallMs: Long,
    val intervalMs: Long,
    val intakeCount: Int,
    val variant: AlarmVariant,
    val fgsMode: FgsMode,
    val status: SessionStatus,
    val pausedTotalMs: Long = 0,
    val pauseStartWallMs: Long? = null,
    /** Prises déjà déclenchées ou déclarées manquées : elles ne sont plus reprogrammées. */
    val handledIndices: Set<Int> = emptySet()
)

/** Ligne du journal horodaté (export CSV) : base du calcul de dérive (RAP-1 CA2). */
data class LogEntry(
    val sessionId: Long,
    val event: LogEvent,
    val index: Int? = null,
    val plannedWallMs: Long? = null,
    val actualWallMs: Long,
    /** `SystemClock.elapsedRealtime()` au moment de l'événement : insensible aux changements d'heure. */
    val elapsedMs: Long,
    val source: FireSource,
    val variant: AlarmVariant,
    val fgsMode: FgsMode,
    val exactAllowed: Boolean,
    val deviceIdle: Boolean,
    val screenOn: Boolean,
    val detail: String = ""
) {
    /** Retard (positif) ou avance (négatif) par rapport à l'heure prévue, en ms. */
    val driftMs: Long? get() = plannedWallMs?.let { actualWallMs - it }
}

/** Synthèse d'une séance pour le rapport de mesures. */
data class LogSummary(
    val fired: Int,
    val missed: Int,
    val taken: Int,
    val skipped: Int,
    val maxAbsDriftMs: Long?,
    val meanDriftMs: Long?,
    val firedBySource: Map<FireSource, Int>
)

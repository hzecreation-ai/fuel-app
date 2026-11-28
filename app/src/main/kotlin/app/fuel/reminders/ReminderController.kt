package app.fuel.reminders

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Orchestration du PoC : démarrage, pause/reprise, arrêt, déclenchement des prises, rattrapage.
 *
 * Tous les appels arrivent sur le thread principal (activité, récepteurs, service) : pas de concurrence.
 * Réutilisable par le ticket 015, qui remplacera [SessionStore] par Room et le plan par l'échéancier de `:engine`.
 */
class ReminderController(
    private val context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val elapsedClock: () -> Long = SystemClock::elapsedRealtime,
    private val store: SessionStore = SessionStore(context),
    private val log: ReminderLogFile = ReminderLogFile(context),
    // Même horloge que le contrôleur : heures prévues et déclenchements cohérents (et testables).
    val scheduler: ReminderScheduler = ReminderScheduler(context, clock, elapsedClock)
) {
    private val power: PowerManager = context.getSystemService(PowerManager::class.java)

    private val _session = MutableStateFlow(store.load())
    val session: StateFlow<PocSession?> = _session.asStateFlow()

    /** Incrémenté à chaque écriture du journal, pour rafraîchir l'écran de debug. */
    private val _logVersion = MutableStateFlow(0)
    val logVersion: StateFlow<Int> = _logVersion.asStateFlow()

    val logFile get() = log.file

    fun logEntries(): List<LogEntry> = log.readAll()

    fun start(intakeCount: Int, intervalMs: Long, variant: AlarmVariant, fgsMode: FgsMode) {
        _session.value?.let { stopInternal(it) }
        val now = clock()
        val session = PocSession(
            id = now,
            startWallMs = now,
            intervalMs = intervalMs,
            intakeCount = intakeCount,
            variant = variant,
            fgsMode = fgsMode,
            status = SessionStatus.RUNNING
        )
        persist(session)
        val mechanism = scheduler.scheduleAll(session)
        record(
            session,
            LogEvent.STARTED,
            FireSource.USER,
            detail = "n=$intakeCount interval_ms=$intervalMs mechanism=$mechanism"
        )
        syncService(session)
    }

    fun pause() {
        val current = _session.value ?: return
        if (current.status != SessionStatus.RUNNING) return
        scheduler.cancelAll(current)
        val paused = ReminderPlan.pause(current, clock())
        persist(paused)
        record(paused, LogEvent.PAUSED, FireSource.USER)
        syncService(paused)
    }

    fun resume() {
        val current = _session.value ?: return
        if (current.status != SessionStatus.PAUSED) return
        val resumed = ReminderPlan.resume(current, clock())
        persist(resumed)
        val mechanism = scheduler.scheduleAll(resumed)
        record(
            resumed,
            LogEvent.RESUMED,
            FireSource.USER,
            detail = "paused_total_ms=${resumed.pausedTotalMs} mechanism=$mechanism"
        )
        syncService(resumed)
    }

    fun stop() {
        _session.value?.let { stopInternal(it) }
    }

    /** Alarme reçue pour la prise [index]. Les alarmes d'une ancienne séance sont ignorées. */
    fun onAlarm(sessionId: Long, index: Int) {
        val current = _session.value ?: return
        if (current.id != sessionId) return
        fire(current, index, FireSource.ALARM)
    }

    /** Minuterie interne du service (mode dégradé) : déclenche les prises échues. */
    fun fireDue(source: FireSource) {
        var current = _session.value ?: return
        for (index in ReminderPlan.dueIndices(current, clock())) {
            fire(current, index, source)
            current = _session.value ?: return
        }
    }

    fun onAction(sessionId: Long, index: Int, taken: Boolean) {
        // La notification disparaît dans tous les cas, même si elle vient d'une ancienne séance.
        ReminderNotifications.cancelIntake(context, index)
        val current = _session.value ?: return
        if (current.id != sessionId || index !in 1..current.intakeCount) return
        record(
            current,
            if (taken) LogEvent.TAKEN else LogEvent.SKIPPED,
            FireSource.USER,
            index = index,
            planned = ReminderPlan.plannedWallMs(current, index)
        )
    }

    /**
     * Redémarrage, mise à jour de l'appli ou changement de l'autorisation « Alarmes et rappels » :
     * les alarmes ont été perdues ou doivent changer de mécanisme. Les prises échues depuis peu sont notifiées,
     * les plus anciennes déclarées manquées, les autres reprogrammées.
     */
    fun reschedule(reason: String) {
        var current = _session.value ?: return
        if (current.status != SessionStatus.RUNNING) {
            if (current.status == SessionStatus.PAUSED) syncService(current)
            return
        }
        val now = clock()
        for (index in ReminderPlan.dueIndices(current, now)) {
            val planned = ReminderPlan.plannedWallMs(current, index)
            if (now - planned > ReminderPlan.CATCH_UP_LIMIT_MS) {
                current = ReminderPlan.markHandled(current, index)
                persist(current)
                record(
                    current,
                    LogEvent.MISSED,
                    FireSource.RESCHEDULE,
                    index = index,
                    planned = planned,
                    detail = reason
                )
            } else {
                fire(current, index, FireSource.RESCHEDULE)
                current = _session.value ?: return
            }
        }
        if (current.status == SessionStatus.RUNNING) {
            val mechanism = scheduler.scheduleAll(current)
            record(current, LogEvent.RESCHEDULED, FireSource.RESCHEDULE, detail = "$reason mechanism=$mechanism")
        } else {
            record(current, LogEvent.FINISHED, FireSource.RESCHEDULE)
        }
        syncService(current)
    }

    fun clearLog() {
        log.clear()
        _logVersion.value++
    }

    private fun fire(session: PocSession, index: Int, source: FireSource) {
        if (session.status != SessionStatus.RUNNING || index in session.handledIndices) return
        if (index !in 1..session.intakeCount) return
        val planned = ReminderPlan.plannedWallMs(session, index)
        val updated = ReminderPlan.markHandled(session, index)
        persist(updated)
        ReminderNotifications.showIntake(context, updated, index)
        record(
            updated,
            LogEvent.FIRED,
            source,
            index = index,
            planned = planned,
            detail = "notif_ok=${ReminderNotifications.notificationsOk(context)}"
        )
        if (updated.status == SessionStatus.FINISHED) record(updated, LogEvent.FINISHED, source)
        syncService(updated)
    }

    private fun stopInternal(session: PocSession) {
        scheduler.cancelAll(session)
        var current = session
        if (current.status == SessionStatus.RUNNING || current.status == SessionStatus.PAUSED) {
            // Prises échues jamais déclenchées : comptées comme manquées dans le rapport.
            val now = clock()
            for (index in ReminderPlan.pendingIndices(current)) {
                val planned = ReminderPlan.plannedWallMs(current, index)
                if (current.status == SessionStatus.RUNNING && planned <= now) {
                    current = current.copy(handledIndices = current.handledIndices + index)
                    record(current, LogEvent.MISSED, FireSource.USER, index = index, planned = planned, detail = "stop")
                }
            }
            current = current.copy(status = SessionStatus.STOPPED)
            persist(current)
            record(current, LogEvent.STOPPED, FireSource.USER)
        }
        syncService(current)
    }

    private fun persist(session: PocSession) {
        store.save(session)
        _session.value = session
    }

    private fun syncService(session: PocSession) {
        val active = session.status == SessionStatus.RUNNING || session.status == SessionStatus.PAUSED
        if (session.fgsMode != FgsMode.NONE && active) {
            LiveSessionService.startOrUpdate(context)
        } else {
            LiveSessionService.stop(context)
        }
    }

    fun record(
        session: PocSession,
        event: LogEvent,
        source: FireSource,
        index: Int? = null,
        planned: Long? = null,
        detail: String = ""
    ) {
        log.append(
            LogEntry(
                sessionId = session.id,
                event = event,
                index = index,
                plannedWallMs = planned,
                actualWallMs = clock(),
                elapsedMs = elapsedClock(),
                source = source,
                variant = session.variant,
                fgsMode = session.fgsMode,
                exactAllowed = scheduler.canScheduleExact(),
                deviceIdle = power.isDeviceIdleMode,
                screenOn = power.isInteractive,
                detail = detail
            )
        )
        _logVersion.value++
    }
}

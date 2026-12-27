package app.fuel.reminders

import android.content.Context
import androidx.core.content.edit
import app.fuel.BackgroundErrorReporter
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.PlannedSessionReadiness
import app.fuel.runSuspendCatching
import app.fuel.ui.labelRes
import java.time.Clock
import java.time.LocalDate
import java.util.TimeZone
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Mémoire du rappel de départ (ADR 015 § 3.4), propre à ce téléphone : `shared_prefs/departure_reminder.xml`, **exclu
 * des sauvegardes** comme `live_session` (ses alarmes n'existent pas ailleurs).
 *
 * - [armed] : séances dont le rappel a été préparé **avant** leur heure (D1 point 3 : une séance enregistrée après son
 *   heure n'a pas de rappel ; l'athlète a l'appli dans la main) ;
 * - [stopped] : « Ne plus rappeler », « Démarrer » (un démarrage annulé ne refait pas de rappel ce jour-là, CA3), ou
 *   « Dans 5 min » trop près de la limite, ou rappel remplacé par celui d'une séance plus récente déjà à l'heure
 *   (Q126-2) ;
 * - [snooze] : relance demandée par « Dans 5 min » ou un balayage, et son heure.
 *
 * Une séance déplacée a une autre clé ([DepartureKey]) : son rappel repart de zéro (ADR 015 Q3).
 */
data class DepartureMemory(
    val armed: Set<DepartureKey> = emptySet(),
    val stopped: Set<DepartureKey> = emptySet(),
    val snooze: Pair<DepartureKey, Long>? = null
) {
    /** Sans les séances passées depuis plus d'un jour (la mémoire ne grossit pas). */
    fun pruned(nowMs: Long): DepartureMemory {
        val keep = { key: DepartureKey -> key.plannedStartAt > nowMs - KEEP_MS }
        return DepartureMemory(
            armed.filter(keep).toSet(),
            stopped.filter(keep).toSet(),
            snooze?.takeIf {
                keep(it.first)
            }
        )
    }

    private companion object {
        const val KEEP_MS = 24 * 60 * 60_000L
    }
}

/** Lecture et écriture de [DepartureMemory] (remplaçable dans les tests). */
open class DepartureStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    open fun read(): DepartureMemory = DepartureMemory(
        armed = prefs.getStringSet(KEY_ARMED, null).orEmpty().mapNotNull(DepartureKey::parse).toSet(),
        stopped = prefs.getStringSet(KEY_STOPPED, null).orEmpty().mapNotNull(DepartureKey::parse).toSet(),
        snooze = DepartureKey.parse(prefs.getString(KEY_SNOOZE_KEY, null))?.let { key ->
            prefs.getLong(KEY_SNOOZE_AT, NONE).takeIf { it != NONE }?.let { key to it }
        }
    )

    // Écriture synchrone : l'état doit être sur disque avant que le processus puisse être tué (comme `live_session`).
    open fun write(memory: DepartureMemory) = prefs.edit(commit = true) {
        putStringSet(KEY_ARMED, memory.armed.map { it.text }.toSet())
        putStringSet(KEY_STOPPED, memory.stopped.map { it.text }.toSet())
        val snooze = memory.snooze
        if (snooze == null) {
            remove(KEY_SNOOZE_KEY)
            remove(KEY_SNOOZE_AT)
        } else {
            putString(KEY_SNOOZE_KEY, snooze.first.text)
            putLong(KEY_SNOOZE_AT, snooze.second)
        }
    }

    open fun clear() = prefs.edit(commit = true) { clear() }

    companion object {
        /** `shared_prefs/departure_reminder.xml` : exclu de `backup_rules.xml` et `data_extraction_rules.xml`. */
        const val FILE = "departure_reminder"
        private const val KEY_ARMED = "armed"
        private const val KEY_STOPPED = "stopped"
        private const val KEY_SNOOZE_KEY = "snooze_key"
        private const val KEY_SNOOZE_AT = "snooze_at"
        private const val NONE = -1L
    }
}

/**
 * Rappel de départ (ticket 126, ADR 015 § 3) : une notification à l'heure prévue de la prochaine séance prête, avec
 * « Démarrer », « Dans 5 min » et « Ne plus rappeler » ; relance toutes les 5 min jusqu'à 1 h après l'heure prévue.
 *
 * [sync] est **idempotente** : elle relit la base, le réglage et la mémoire, puis pose l'**unique** alarme de départ
 * (heure prévue, relance ou retrait) et affiche, garde ou retire la notification. Elle est appelée par l'observateur de
 * la base ([observe], lancé par l'application), l'alarme, les récepteurs système (redémarrage, mise à jour, heure,
 * fuseau, autorisation des alarmes), l'ouverture de l'appli et les actions. **Rien ne démarre tout seul** : seule
 * [start], appelée par l'action « Démarrer », démarre une séance (CA14).
 */
class DepartureReminders(
    private val context: Context,
    private val sessions: SessionRepository,
    private val profiles: ProfileRepository,
    private val live: LiveSessionController,
    private val clock: Clock,
    private val scheduler: ReminderScheduler = live.scheduler,
    private val store: DepartureStore = DepartureStore(context)
) {
    private val mutex = Mutex()

    /** Mécanisme de la dernière alarme de départ posée (`WINDOW` = mode dégradé), `null` sans alarme. */
    @Volatile
    var lastMechanism: ReminderScheduler.Mechanism? = null
        private set

    /** Recalcule le rappel ; [alert] : appel de l'alarme (la notification sonne et vibre si elle est due). */
    suspend fun sync(alert: Boolean = false): Unit = mutex.withLock { syncLocked(alert) }

    /**
     * Observateur de la base et du réglage (ADR 015 § 2.2 A) : toute écriture sur les séances à venir, leur plan, leurs
     * prises (création, déplacement, suppression, horaires, démarrage, fin, import, effacement) ou sur le réglage
     * relance [sync]. Une erreur d'un calcul est signalée par [report] sans arrêter l'observateur.
     */
    fun observe(scope: CoroutineScope, report: BackgroundErrorReporter): Job =
        scope.launch(CoroutineName(OBSERVER_NAME)) {
            val from = clock.millis() - DepartureCycle.MAX_WINDOW_MS
            combine(
                sessions.departureCandidates(from),
                profiles.profile.map { it.departureReminderEnabled }.distinctUntilChanged()
            ) { list, enabled -> list to enabled }
                .distinctUntilChanged()
                .collect {
                    runSuspendCatching { sync() }.onFailure { report.report(OBSERVER_NAME, it) }
                }
        }

    /**
     * « Démarrer » (CA8) : même chemin que ▶ de l'accueil ([LiveSessionController.start] : réglages figés, alarmes des
     * prises, service, verrou anti double démarrage) ; l'échéancier part de l'appui. La notification de départ est
     * remplacée par la confirmation (D126-4) ou par l'erreur (D126-5). Une exception remonte (ADR 007) : la
     * notification reste et les relances continuent.
     */
    suspend fun start(key: DepartureKey): Unit = mutex.withLock {
        // CA8 : séance devenue non éligible entre-temps (« à recalculer », horaires effacés…) : rien ne démarre. Déjà
        // en cours (second appui, téléphone puis montre) : le contrôleur répond « démarrée » sans rien refaire.
        val details = sessions.getDetails(key.sessionId)
        val startable = details != null && (
            details.session.status == SessionStatus.RUNNING || details.session.status == SessionStatus.PAUSED ||
                PlannedSessionReadiness.hasDepartureReminder(details, LocalDate.now(clock), clock.zone)
            )
        val result = if (startable) live.start(key.sessionId) else StartResult.NotStartable
        if (result == StartResult.Started) {
            val memory = store.read()
            store.write(memory.copy(stopped = memory.stopped + key, snooze = memory.snooze?.takeIf { it.first != key }))
            DepartureNotifications.cancel(context)
            DepartureNotifications.showStarted(context, firstIntakeAt(key.sessionId))
        } else {
            DepartureNotifications.cancel(context)
            DepartureNotifications.showFailed(context)
        }
        syncLocked(alert = false)
    }

    /**
     * « Dans 5 min » ([dismissed] faux) ou balayage ([dismissed] vrai, même effet, décision du porteur du 27/12) : la
     * notification part tout de suite et revient 5 min après l'appui, jamais après la limite (sinon le rappel s'arrête).
     * Un balayage hors de la fenêtre d'affichage (retrait par le système à la fin) ne change rien.
     */
    suspend fun snooze(key: DepartureKey, dismissed: Boolean = false): Unit = mutex.withLock {
        val now = clock.millis()
        val session = sessions.get(key.sessionId)
        val memory = store.read()
        if (session != null && session.plannedStartAt == key.plannedStartAt) {
            val cycle = cycleOf(key, session.durationMin, memory)
            val showing = cycle.phaseAt(now) is DeparturePhase.Showing
            if (!dismissed || showing) {
                DepartureNotifications.cancel(context)
                val next = cycle.snoozedAt(now)
                store.write(
                    if (next == null) {
                        memory.copy(stopped = memory.stopped + key, snooze = null)
                    } else {
                        memory.copy(snooze = key to next.anchor)
                    }
                )
            }
        }
        syncLocked(alert = false)
    }

    /** « Ne plus rappeler » (CA7) : plus de relance pour **cette** séance ; la séance, son ravito et ses horaires restent. */
    suspend fun stop(key: DepartureKey): Unit = mutex.withLock {
        val memory = store.read()
        store.write(memory.copy(stopped = memory.stopped + key, snooze = memory.snooze?.takeIf { it.first != key }))
        DepartureNotifications.cancel(context)
        syncLocked(alert = false)
    }

    /**
     * « Supprimer toutes mes données » (ticket 017) : alarme, notifications et mémoire effacées. Appelé sous le verrou
     * du contrôleur de séance ([LiveSessionController.stopAllAndRun]), sans attendre celui du rappel : rien d'autre.
     */
    fun clearAll() {
        scheduler.cancelDeparture()
        lastMechanism = null
        DepartureNotifications.cancelAll(context)
        store.clear()
    }

    private suspend fun syncLocked(alert: Boolean) {
        val now = clock.millis()
        var memory = store.read().pruned(now)
        val enabled = runSuspendCatching { profiles.current().departureReminderEnabled }.getOrDefault(true)
        // Réglage coupé (CA12) ou notifications impossibles (CA10, ADR 015 § 3.6) : ni alarme ni notification.
        if (!enabled || !DepartureNotifications.enabled(context)) {
            clearAlarmAndNotification()
            store.write(memory.copy(snooze = null))
            return
        }
        val candidates = sessions.getDepartureCandidates(now - DepartureCycle.MAX_WINDOW_MS)
        // CA4 : une séance en cours a la priorité ; l'observateur recalcule à sa fin.
        if (candidates.any {
                it.session.status == SessionStatus.RUNNING || it.session.status == SessionStatus.PAUSED
            }
        ) {
            clearAlarmAndNotification()
            store.write(memory)
            return
        }
        val today = LocalDate.now(clock)
        val eligible = candidates.filter { PlannedSessionReadiness.hasDepartureReminder(it, today, clock.zone) }
        memory = memory.copy(armed = memory.armed + eligible.filter { it.session.plannedStartAt > now }.map(::keyOf))
        // Tolérance d'une alarme exacte en avance seulement au tir de l'alarme (revue + QA 126).
        val tolerance = if (alert) DepartureCycle.TOLERANCE_MS else 0L
        val actives = eligible.mapNotNull { details -> active(details, memory, now, tolerance) }
        // Q126-2 (CA4, deux séances rapprochées) : parmi les rappels dont l'heure est passée, le plus récent ; sinon le
        // prochain à venir. Dès l'heure de la 2e séance, son rappel remplace celui de la 1re, qui s'arrête pour de bon
        // (« remplacé ») : il ne revient pas si la 2e est arrêtée, démarrée ou déplacée ensuite.
        val due = actives.filter { it.phase !is DeparturePhase.Waiting }
        val chosen = due.maxByOrNull { it.key.plannedStartAt } ?: actives.minByOrNull { it.key.plannedStartAt }
        val superseded = due.filter { it !== chosen }.map { it.key }.toSet()
        if (superseded.isNotEmpty()) {
            memory = memory.copy(
                stopped = memory.stopped + superseded,
                snooze = memory.snooze?.takeIf { it.first !in superseded }
            )
        }
        store.write(memory)
        if (chosen == null) {
            clearAlarmAndNotification()
            return
        }
        // Une seule alarme : si la séance suivante commence avant la prochaine relance du rappel affiché, l'alarme
        // vise son heure prévue (la bascule sonne une fois, à l'heure de la 2e séance).
        val nextStartAt = actives.filter { it.phase is DeparturePhase.Waiting && it !== chosen }
            .minOfOrNull { it.key.plannedStartAt }
        apply(chosen, now, alert, nextStartAt)
    }

    /** Rappel en cours de [details] à [now], `null` s'il est arrêté, pas préparé avant l'heure ou terminé. */
    private fun active(details: SessionDetails, memory: DepartureMemory, now: Long, tolerance: Long): ActiveDeparture? {
        val key = keyOf(details)
        if (key in memory.stopped) return null
        if (key.plannedStartAt <= now && key !in memory.armed) return null
        val cycle = cycleOf(key, details.session.durationMin, memory)
        val phase = cycle.phaseAt(now, tolerance)
        return if (phase == DeparturePhase.Over) null else ActiveDeparture(key, details, cycle, phase)
    }

    private fun apply(chosen: ActiveDeparture, now: Long, alert: Boolean, nextStartAt: Long?) {
        val shown = DepartureNotifications.shown(context)
        when (val phase = chosen.phase) {
            is DeparturePhase.Waiting -> {
                if (shown != null) DepartureNotifications.cancel(context)
                lastMechanism = scheduler.scheduleDeparture(phase.alarmAt, wallClockAlarm = true)
            }

            is DeparturePhase.Snoozed -> {
                if (shown != null) DepartureNotifications.cancel(context)
                scheduleRelaunch(phase.alarmAt, nextStartAt)
            }

            is DeparturePhase.Showing -> {
                if (shown != null && shown != chosen.key) DepartureNotifications.cancel(context)
                // Alarme : la notification sonne (heure prévue, relance). Sinon (redémarrage, ouverture de l'appli),
                // elle n'est remise que si elle manque, sans bruit.
                if (alert || shown != chosen.key) show(chosen, now, phase, alert)
                scheduleRelaunch(phase.alarmAt, nextStartAt)
            }

            DeparturePhase.Over -> clearAlarmAndNotification()
        }
    }

    /** Relance à [relaunchAt] (horloge `elapsed`), ou l'heure prévue de la séance suivante si elle vient avant (RTC). */
    private fun scheduleRelaunch(relaunchAt: Long, nextStartAt: Long?) {
        lastMechanism = if (nextStartAt != null && nextStartAt <= relaunchAt) {
            scheduler.scheduleDeparture(nextStartAt, wallClockAlarm = true)
        } else {
            scheduler.scheduleDeparture(relaunchAt, wallClockAlarm = false)
        }
    }

    private fun show(chosen: ActiveDeparture, now: Long, phase: DeparturePhase.Showing, alert: Boolean) {
        val resources = context.resources
        val zone = TimeZone.getTimeZone(clock.zone)
        val session = chosen.details.session
        val name = session.originName?.takeIf { it.isNotBlank() } ?: resources.getString(session.sport.labelRes())
        val notification = DepartureNotifications.build(
            context,
            chosen.key,
            title = DepartureTexts.title(resources, chosen.key.plannedStartAt, now, zone),
            text = DepartureTexts.text(resources, name, last = phase.last),
            alert = alert,
            timeoutMs = chosen.cycle.removeAt - now
        )
        DepartureNotifications.show(context, notification)
    }

    private fun clearAlarmAndNotification() {
        scheduler.cancelDeparture()
        lastMechanism = null
        if (DepartureNotifications.shown(context) != null) DepartureNotifications.cancel(context)
    }

    /** Heure de la 1re prise de l'échéancier réel (calé sur l'appui), pour « 1re prise à 8:20 ». */
    private fun firstIntakeAt(sessionId: Long): Long? {
        val snapshot = live.live.value?.takeIf { it.session.id == sessionId } ?: return null
        val first = snapshot.reminders.filter { it.intakeId != null }.minByOrNull { it.offsetSec }
            ?: snapshot.reminders.minByOrNull { it.offsetSec }
            ?: return null
        return ReminderPlan.plannedWallMs(snapshot.session, first.offsetSec)
    }

    private fun cycleOf(key: DepartureKey, durationMin: Int, memory: DepartureMemory): DepartureCycle =
        DepartureCycle.of(key.plannedStartAt, durationMin, anchor = memory.snooze?.takeIf { it.first == key }?.second)

    private fun keyOf(details: SessionDetails) = DepartureKey(details.session.id, details.session.plannedStartAt)

    private data class ActiveDeparture(
        val key: DepartureKey,
        val details: SessionDetails,
        val cycle: DepartureCycle,
        val phase: DeparturePhase
    )

    companion object {
        const val OBSERVER_NAME = "departure-observer"
    }
}

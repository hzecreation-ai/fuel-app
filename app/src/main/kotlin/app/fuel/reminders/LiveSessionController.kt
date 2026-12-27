package app.fuel.reminders

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SegmentSchedule
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCapabilities
import app.fuel.runSuspendCatching
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * État de la séance en cours vu par les rappels : sert à la notification du service et aux décisions.
 *
 * Triathlon (ticket 085-e) : [segments] = ses segments (vide pour une séance simple) ; [intakes] sont à leur heure
 * **effective** (décalées de l'écart réel / prévu du début de leur segment, [SegmentTimeline]).
 */
data class LiveSnapshot(
    val session: SessionEntity,
    val reminders: List<LiveReminder>,
    val intakes: List<ScheduledIntakeEntity>,
    val segments: List<SessionSegmentEntity> = emptyList()
) {
    /** Axe des segments d'un triathlon ; `null` pour une séance simple. */
    val timeline: SegmentTimeline? by lazy { SegmentTimeline.of(session, segments) }

    val statuses: Map<Long, IntakeStatus> get() = intakes.associate { it.id to it.status }

    /** Prise sur laquelle agissent « Pris » / « Sauté », sans tenir compte de l'heure (séance simple). */
    val current: ScheduledIntakeEntity? get() = ReminderPlan.current(intakes)

    /**
     * Prise courante à l'heure murale [nowWallMs] : [current] pour une séance simple ; pour un triathlon (BUG-221), sans
     * les prises d'un sport dépassé (`SegmentTimeline.currentIntake`).
     */
    fun currentAt(nowWallMs: Long): ScheduledIntakeEntity? {
        val timeline = timeline ?: return current
        return timeline.currentIntake(intakes, ReminderPlan.elapsedMs(session, nowWallMs))
    }

    /**
     * BUG-222 : prise que proposent « Pris » / « Sauté » à [nowWallMs] : [currentAt], sauf pour un triathlon dans un
     * segment calme (`SegmentTimeline.quiet` : natation, T1, T2 sans prise due), où il n'y en a pas. Séance simple
     * inchangée.
     */
    fun decisionAt(nowWallMs: Long): ScheduledIntakeEntity? {
        val current = currentAt(nowWallMs) ?: return null
        val timeline = timeline ?: return current
        return current.takeUnless { timeline.quiet(ReminderPlan.elapsedMs(session, nowWallMs), it) }
    }

    /** Glucides des prises `TAKEN` (HIS-1 CA2). */
    val realizedCarbsG: Double get() = intakes.filter { it.status == IntakeStatus.TAKEN }.sumOf { it.carbsG }

    /**
     * Prochain rappel à venir ou en attente de réponse ; pour un triathlon (BUG-221), jamais celui d'une prise d'un
     * sport dépassé.
     */
    fun nextReminder(nowWallMs: Long): LiveReminder? {
        val statuses = statuses
        val passed = timeline?.let { timeline ->
            val elapsedMs = ReminderPlan.elapsedMs(session, nowWallMs)
            intakes.filter { timeline.isPassed(it, elapsedMs) }.map { it.id }.toSet()
        }.orEmpty()
        return reminders.sortedBy { it.offsetSec }.firstOrNull { reminder ->
            when (val id = reminder.intakeId) {
                null -> ReminderPlan.plannedWallMs(session, reminder.offsetSec) > nowWallMs
                else -> id !in passed && (statuses[id] == IntakeStatus.PENDING || statuses[id] == IntakeStatus.FIRED)
            }
        }
    }
}

/** Issue de « Démarrer la séance ». */
sealed interface StartResult {
    data object Started : StartResult

    /** Une autre séance est déjà en cours ou en pause : l'écran l'ouvre au lieu d'en démarrer une seconde. */
    data class OtherActive(val sessionId: Long) : StartResult

    /** Séance absente ou pas au statut `PLANNED`. */
    data object NotStartable : StartResult
}

/** Actions de l'écran « Séance en cours » (interface pour tester le ViewModel sans alarmes). */
interface LiveSessionActions {
    suspend fun pause()

    suspend fun resume()

    /** Arrête la séance en cours ; retourne son identifiant, `null` s'il n'y en avait pas. */
    suspend fun stop(): Long?

    /**
     * Annule la séance en cours ou en pause démarrée par erreur (BUG-155) : elle redevient prévue, sans historique ;
     * retourne son identifiant, `null` s'il n'y en avait pas.
     */
    suspend fun cancel(): Long?

    /** « Pris » / « Sauté » ; retourne le statut précédent (pour « Annuler »), `null` si rien n'a changé. */
    suspend fun decide(sessionId: Long, intakeId: Long, status: IntakeStatus): IntakeStatus?

    /** « Annuler » (5 s) : remet la prise à son [previous] statut (`PENDING` ou `FIRED`). */
    suspend fun undo(sessionId: Long, intakeId: Long, previous: IntakeStatus)

    /**
     * Triathlon (ticket 085-e) : bouton « Je pars à vélo » / « Je pars courir » de la séance [sessionId] ; démarre le
     * prochain sport et recale les rappels restants. `false` si rien n'a changé (pas un triathlon, pendant la course…).
     */
    suspend fun startNextSegment(sessionId: Long): Boolean = false
}

/** Effets Android de la séance en cours (notifications, service) : remplaçable dans les tests. */
interface LiveEffects {
    fun showReminder(sessionId: Long, reminder: LiveReminder)

    fun cancelReminder(key: String)

    fun cancelReminders()

    /** Démarre ou met à jour le service « Séance en cours » ; [snapshot] nul : l'arrête. */
    fun syncService(snapshot: LiveSnapshot?)
}

/**
 * Appareil sur lequel la séance en cours a été démarrée (préférences **exclues des sauvegardes**). Une séance
 * `RUNNING` / `PAUSED` restaurée depuis un autre téléphone n'a ni marqueur ni alarmes ici : elle est abandonnée
 * (note M5 de la revue du ticket 008) au lieu d'être reprise avec des heures sans signification.
 */
open class LiveSessionDevice(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    open fun owns(sessionId: Long): Boolean = prefs.getLong(KEY_SESSION, NONE) == sessionId

    // Écriture synchrone (M1) : le marqueur doit être sur disque avant que le processus puisse être tué.
    open fun mark(sessionId: Long) = prefs.edit(commit = true) { putLong(KEY_SESSION, sessionId) }

    open fun clear() = prefs.edit { remove(KEY_SESSION) }

    companion object {
        /** `shared_prefs/live_session.xml` : exclu de `backup_rules.xml` et `data_extraction_rules.xml`. */
        const val FILE = "live_session"
        private const val KEY_SESSION = "session_id"
        private const val NONE = -1L
    }
}

/**
 * Orchestration des rappels de la séance en cours (ticket 015, ADR 003 variante A) : démarrage, pause / reprise,
 * arrêt, déclenchements, actions « Pris » / « Sauté », reprogrammation (redémarrage, mise à jour, ouverture).
 *
 * Persistance : Room (`SessionRepository`), qui remplace `SessionStore` du PoC. Les appels arrivent de l'écran, des
 * récepteurs (`goAsync` + coroutine) et du service : un [Mutex] les sérialise. Les transitions de données sont déjà
 * idempotentes (`markIntakeFired` sur `PENDING` seulement, `setIntakeStatus` ignore une action répétée).
 */
class LiveSessionController(
    private val context: Context,
    private val sessions: SessionRepository,
    private val profiles: ProfileRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val elapsedClock: () -> Long = SystemClock::elapsedRealtime,
    // Même horloge que le contrôleur : heures prévues et déclenchements cohérents (et testables).
    val scheduler: ReminderScheduler = ReminderScheduler(context, clock, elapsedClock),
    private val device: LiveSessionDevice = LiveSessionDevice(context),
    private val effects: LiveEffects = AndroidLiveEffects(context, scheduler, clock)
) : LiveSessionActions {
    private val mutex = Mutex()

    private val _live = MutableStateFlow<LiveSnapshot?>(null)

    /** Dernier état connu de la séance en cours (`null` sans séance active) ; lu par le service. */
    val live: StateFlow<LiveSnapshot?> = _live.asStateFlow()

    /** Mécanisme de la dernière alarme programmée ; `WINDOW` = mode dégradé (fiabilité réduite). */
    @Volatile
    var lastMechanism: ReminderScheduler.Mechanism? = null
        private set

    suspend fun start(sessionId: Long): StartResult = mutex.withLock {
        val active = sessions.activeSession()
        if (active != null) {
            return if (active.id == sessionId) StartResult.Started else StartResult.OtherActive(active.id)
        }
        val session = sessions.get(sessionId)
        // Ticket 085-d1 (architecte § 7) : garde à l'entrée de la séance en cours (triathlon illisible refusé).
        if (session == null || session.status != SessionStatus.PLANNED || !SessionCapabilities.canStart(session)) {
            return StartResult.NotStartable
        }
        // I1 : intervalle, rythme d'hydratation et option « gorgées » figés dans la séance au démarrage.
        val profile = runSuspendCatching { profiles.current() }.getOrDefault(UserProfile())
        val started = LiveReminders.frozen(session, profile).copy(
            status = SessionStatus.RUNNING,
            startedAt = clock(),
            pausedAt = null,
            endedAt = null,
            pausedTotalMs = 0
        )
        // Ticket 085-e : segments d'un triathlon tels qu'avant le démarrage (rétablis si le démarrage échoue).
        val segmentsBefore = if (session.format == SessionFormat.MULTISPORT) sessions.segments(sessionId) else null
        sessions.update(started)
        var snapshot: LiveSnapshot? = null
        try {
            if (segmentsBefore != null) startSegments(started, segmentsBefore, profile)
            device.mark(sessionId)
            snapshot = load(started)
            if (snapshot == null) {
                undoStart(session, null, segmentsBefore = segmentsBefore)
                return StartResult.NotStartable
            }
            scheduleUpcoming(snapshot)
            publish(snapshot)
        } catch (e: Throwable) {
            // BUG-065 : échec après l'écriture `RUNNING` (service refusé, `AlarmManager`…) : la séance redevient
            // « prévue » et tout le reste est défait, pour qu'un nouvel appui sur « Démarrer » reparte de zéro.
            undoStart(session, snapshot, e, segmentsBefore)
            throw e
        }
        StartResult.Started
    }

    /**
     * Démarrage d'un triathlon (ticket 085-e) : intervalle et rythme de chaque segment figés (comme I1), et la natation,
     * premier segment, confirmée au départ de la séance.
     */
    private suspend fun startSegments(
        started: SessionEntity,
        segments: List<SessionSegmentEntity>,
        profile: UserProfile
    ) {
        sessions.freezeSegmentSchedules(started.id, LiveReminders.frozenSegments(started, segments, profile))
        segments.minByOrNull { it.position }?.let { first ->
            sessions.setSegmentStartedAt(started.id, first.position, started.startedAt)
        }
    }

    /**
     * BUG-065 : défait un démarrage interrompu, sous le verrou de [start] : séance remise telle qu'avant
     * ([planned], statut `PLANNED`), marqueur effacé, alarmes annulées, état publié vidé et service arrêté. Hors
     * annulation (il doit aller au bout) ; chaque étape est tentée même si une autre échoue, et ses échecs sont
     * rattachés à [cause] sans la masquer.
     */
    private suspend fun undoStart(
        planned: SessionEntity,
        snapshot: LiveSnapshot?,
        cause: Throwable? = null,
        segmentsBefore: List<SessionSegmentEntity>? = null
    ) = withContext(NonCancellable) {
        fun attempt(step: () -> Unit) {
            try {
                step()
            } catch (e: Exception) {
                cause?.addSuppressed(e)
            }
        }
        try {
            sessions.update(planned)
        } catch (e: Exception) {
            cause?.addSuppressed(e)
        }
        // Ticket 085-e : segments d'un triathlon remis comme avant (aucun confirmé, réglages d'origine).
        if (segmentsBefore != null) {
            try {
                sessions.clearSegmentStarts(planned.id)
                sessions.freezeSegmentSchedules(
                    planned.id,
                    segmentsBefore.associate {
                        it.position to SegmentSchedule(it.intakeIntervalMin, it.hydrationRhythmMin)
                    }
                )
            } catch (e: Exception) {
                cause?.addSuppressed(e)
            }
        }
        attempt { device.clear() }
        val intakeKeys = try {
            sessions.intakes(planned.id).first().map { "i${it.id}" }
        } catch (e: Exception) {
            cause?.addSuppressed(e)
            emptyList()
        }
        val keys = snapshot?.reminders.orEmpty().map { it.key } + intakeKeys
        attempt { scheduler.cancel(planned.id, keys.toSet()) }
        attempt { _live.value = null }
        attempt { effects.syncService(null) }
    }

    override suspend fun pause() = pause(expectedSessionId = null)

    override suspend fun resume() = resume(expectedSessionId = null)

    /**
     * Pause ; [expectedSessionId] non nul (action « Pause » d'une notification, M4) : sans effet si ce n'est pas la
     * séance active (notification d'une séance terminée restée affichée).
     */
    suspend fun pause(expectedSessionId: Long?): Unit = mutex.withLock {
        val snapshot = activeSnapshot() ?: return
        if (expectedSessionId != null && snapshot.session.id != expectedSessionId) return
        val session = snapshot.session
        if (session.status != SessionStatus.RUNNING) return
        scheduler.cancel(session.id, snapshot.reminders.map { it.key })
        val paused = session.copy(status = SessionStatus.PAUSED, pausedAt = clock())
        sessions.update(paused)
        publish(snapshot.copy(session = paused))
    }

    /** Reprise ; [expectedSessionId] : comme pour [pause]. */
    suspend fun resume(expectedSessionId: Long?): Unit = mutex.withLock {
        val snapshot = activeSnapshot() ?: return
        if (expectedSessionId != null && snapshot.session.id != expectedSessionId) return
        val session = snapshot.session
        if (session.status != SessionStatus.PAUSED) return
        val pauseStart = session.pausedAt ?: clock()
        val pauseMs = (clock() - pauseStart).coerceAtLeast(0)
        // La durée de pause décale tous les rappels restants (RAP-1 CA3).
        val resumed = session.copy(
            status = SessionStatus.RUNNING,
            pausedAt = null,
            pausedTotalMs = session.pausedTotalMs + pauseMs
        )
        // Ticket 085-e : les débuts de segment confirmés suivent la même convention que les heures prévues des prises
        // (`startedAt + pausedTotalMs + temps de séance`) ; décalés de la pause, leur temps de séance ne change pas.
        // Une seule transaction (défaut D2 de la QA) : un processus tué entre les deux écritures ne les désaccorde pas.
        val updated = if (snapshot.segments.isNotEmpty()) {
            sessions.resumeTriathlon(resumed, pauseMs)
            load(resumed) ?: snapshot.copy(session = resumed)
        } else {
            sessions.update(resumed)
            snapshot.copy(session = resumed)
        }
        scheduleUpcoming(updated)
        publish(updated)
    }

    /**
     * Triathlon (ticket 085-e, ADR 014 § 4 amendé par le porteur le 11/12/2026) : **un appui par sport**. Le bouton
     * nomme le prochain sport (« Je pars à vélo » pendant la natation ou T1, « Je pars courir » pendant le vélo ou T2,
     * [SegmentTimeline.next]) et pose son heure de début ([SegmentTimeline.startedAtFor] : l'heure réelle, ou le début
     * de la pause en cours) ; le sport précédent et la transition se terminent à cet instant. Les prises de ce sport et
     * des suivants sont décalées de l'écart réel / prévu ([SegmentTimeline]) et leurs alarmes reprogrammées ; celles du
     * sport terminé en avance tombées après l'appui ne sont plus rappelées. Les heures enregistrées des prises ne
     * changent pas. Sans effet pour une autre séance, une séance simple ou pendant la course.
     */
    override suspend fun startNextSegment(sessionId: Long): Boolean = mutex.withLock {
        val snapshot = activeSnapshot() ?: return false
        if (snapshot.session.id != sessionId) return false
        val session = snapshot.session
        val next = snapshot.timeline?.startable(ReminderPlan.elapsedMs(session, clock())) ?: return false
        if (!sessions.setSegmentStartedAt(session.id, next.position, SegmentTimeline.startedAtFor(session, clock()))) {
            return false
        }
        // Rappels recalculés : les heures changent, les rappels de boisson peuvent changer de nombre.
        scheduler.cancel(session.id, snapshot.reminders.map { it.key })
        var updated = load(session) ?: return false
        if (session.status == SessionStatus.RUNNING) {
            for (reminder in ReminderPlan.due(session, updated.reminders, updated.statuses, clock())) {
                updated = fireOrMiss(updated, reminder)
            }
            scheduleUpcoming(updated)
        }
        publish(updated)
        true
    }

    override suspend fun stop(): Long? = mutex.withLock {
        val session = sessions.activeSession() ?: return null
        val snapshot = load(session)
        snapshot?.let { scheduler.cancel(session.id, it.reminders.map { r -> r.key }) }
        finish(session, SessionStatus.DONE)
        session.id
    }

    /**
     * « Annuler la séance » (BUG-155, décision du porteur du 02/12/2026) : la séance active redevient `PLANNED` en une
     * transaction (`SessionRepository.cancelStart` : prises remises en attente, plan et horaires conservés), puis,
     * hors annulation de la coroutine, ses alarmes sont annulées (clés du plan et une par prise, comme
     * [stopAllAndRun]), le marqueur d'appareil effacé, les notifications de prise retirées et le service arrêté.
     * Base d'abord : une alarme arrivée après ne trouve plus de séance active et est ignorée.
     */
    override suspend fun cancel(): Long? = mutex.withLock {
        val session = sessions.activeSession() ?: return null
        val planned = runSuspendCatching { load(session)?.reminders }.getOrNull().orEmpty().map { it.key }
        val published = _live.value?.takeIf { it.session.id == session.id }?.reminders.orEmpty().map { it.key }
        val intakes = runSuspendCatching { sessions.intakes(session.id).first() }.getOrDefault(emptyList())
            .map { "i${it.id}" }
        if (!sessions.cancelStart(session.id)) return null
        withContext(NonCancellable) {
            scheduler.cancel(session.id, (planned + published + intakes).toSet())
            device.clear()
            effects.cancelReminders()
            _live.value = null
            effects.syncService(null)
        }
        session.id
    }

    /** Alarme reçue pour le rappel [key]. Les alarmes d'une autre séance, ou hors séance `RUNNING`, sont ignorées. */
    suspend fun onAlarm(sessionId: Long, key: String): Unit = mutex.withLock {
        val snapshot = activeSnapshot() ?: return
        if (snapshot.session.id != sessionId || snapshot.session.status != SessionStatus.RUNNING) return
        val reminder = snapshot.reminders.firstOrNull { it.key == key } ?: return
        val updated = fireOrMiss(snapshot, reminder)
        // Fenêtre glissante des ≈ 50 prochaines alarmes (note du ticket 007).
        scheduleUpcoming(updated)
        publish(updated)
    }

    /** Minuterie interne du service (mode dégradé, sans alarme exacte) : déclenche les prises échues. */
    suspend fun fireDue(): Unit = mutex.withLock {
        var snapshot = activeSnapshot() ?: return
        val due = ReminderPlan.due(snapshot.session, snapshot.reminders, snapshot.statuses, clock())
        if (due.isEmpty()) return
        for (reminder in due) snapshot = fireOrMiss(snapshot, reminder)
        publish(snapshot)
    }

    override suspend fun decide(sessionId: Long, intakeId: Long, status: IntakeStatus): IntakeStatus? = mutex.withLock {
        val snapshot = activeSnapshot() ?: return null
        // Action d'une ancienne notification (séance arrêtée ou autre séance) : ignorée.
        if (snapshot.session.id != sessionId) return null
        val intake = snapshot.intakes.firstOrNull { it.id == intakeId } ?: return null
        val reminderKey = "i$intakeId"
        effects.cancelReminder(reminderKey)
        if (intake.status == status || !sessions.setIntakeStatus(intakeId, status)) return null
        // Prise faite en avance : son alarme n'a plus lieu d'être.
        scheduler.cancel(sessionId, listOf(reminderKey))
        reload(snapshot)?.let { publish(it) }
        intake.status
    }

    override suspend fun undo(sessionId: Long, intakeId: Long, previous: IntakeStatus): Unit = mutex.withLock {
        val snapshot = activeSnapshot() ?: return
        if (snapshot.session.id != sessionId) return
        if (previous != IntakeStatus.PENDING && previous != IntakeStatus.FIRED) return
        sessions.setIntakeStatus(intakeId, previous, actedAt = null)
        var updated = reload(snapshot) ?: return
        // BUG-037 : « Annuler » arrivé après l'heure de la prise (moins de 5 s après une décision prise juste avant) :
        // la prise redevenue PENDING est déjà échue ; elle passe par la règle des 5 min (notifiée tout de suite, ou
        // MISSED si trop tard) au lieu de rester sans alarme.
        if (updated.session.status == SessionStatus.RUNNING) {
            for (reminder in ReminderPlan.due(updated.session, updated.reminders, updated.statuses, clock())) {
                updated = fireOrMiss(updated, reminder)
            }
        }
        // Remise à PENDING d'une prise future : son alarme est reprogrammée.
        scheduleUpcoming(updated)
        publish(updated)
    }

    /**
     * Redémarrage, mise à jour de l'appli, changement de l'autorisation « Alarmes et rappels » ou ouverture de l'appli
     * (filet après un arrêt forcé) : les prises échues depuis peu sont notifiées, les plus anciennes déclarées
     * manquées, les suivantes reprogrammées. Une séance restaurée d'un autre appareil est abandonnée.
     */
    suspend fun reschedule(): Unit = mutex.withLock {
        val session = sessions.activeSession()
        if (session == null) {
            _live.value = null
            effects.syncService(null)
            return
        }
        if (!device.owns(session.id)) {
            finish(session, SessionStatus.ABANDONED)
            return
        }
        var snapshot = load(session) ?: return
        if (session.status == SessionStatus.RUNNING) {
            for (reminder in ReminderPlan.due(session, snapshot.reminders, snapshot.statuses, clock())) {
                snapshot = fireOrMiss(snapshot, reminder)
            }
            scheduleUpcoming(snapshot)
        }
        publish(snapshot)
    }

    /**
     * « Supprimer toutes mes données » (ticket 017, ENF-4) : annule les alarmes et notifications de la séance en
     * cours, arrête le service, efface le marqueur `live_session`, puis exécute [wipe] **sous le même verrou** : une
     * alarme arrivée entre-temps attend, puis ne trouve plus de séance.
     */
    suspend fun <T> stopAllAndRun(wipe: suspend () -> T): T = mutex.withLock {
        sessions.activeSession()?.let { session ->
            // Revue 017 (mineur 6) : alarmes annulées même si le plan ne peut pas être reconstruit (`load` nul ou en
            // échec) : clés du plan s'il se charge, du dernier état publié, et une par prise de la séance.
            val planned = runSuspendCatching { load(session)?.reminders }.getOrNull().orEmpty().map { it.key }
            val published = _live.value?.takeIf { it.session.id == session.id }?.reminders.orEmpty().map { it.key }
            val intakes = runSuspendCatching { sessions.intakes(session.id).first() }.getOrDefault(emptyList())
                .map { "i${it.id}" }
            scheduler.cancel(session.id, (planned + published + intakes).toSet())
        }
        // Alarme de test « dans 1 min » (Rappels & batterie) : elle sonnerait après l'effacement.
        scheduler.cancelTest()
        // Ticket 126 (ADR 015 § 3.3) : alarme du rappel de départ, de la même manière ; sa notification et sa mémoire
        // sont effacées ensuite (`DepartureReminders.clearAll`, après l'effacement).
        scheduler.cancelDeparture()
        device.clear()
        effects.cancelReminders()
        _live.value = null
        effects.syncService(null)
        wipe()
    }

    /**
     * Import (ticket 017) : [block] n'est exécuté, sous le verrou, que si **aucune** séance n'est en cours ou en pause
     * (ses rappels tournent, l'import la remplacerait) ; `null` sinon.
     */
    suspend fun <T> runIfIdle(block: suspend () -> T): T? = mutex.withLock {
        if (sessions.activeSession() != null) null else block()
    }

    /** Programme l'alarme de test « dans 1 min » (écran Rappels & batterie). */
    fun scheduleTest(): Pair<Long, ReminderScheduler.Mechanism> {
        val at = clock() + TEST_DELAY_MS
        return at to scheduler.scheduleTest(at)
    }

    /**
     * Règle des 5 min (recette PO point 2, M2), appliquée partout (alarme, minuterie, reprogrammation) : un rappel
     * qui arrive trop tard n'est pas notifié ; la prise passe `MISSED` (« ne rattrape pas, reprends au rythme
     * prévu »), un rappel de boisson seul est ignoré. En mode dégradé, la fenêtre `setWindow` (≈ 10 min) est tolérée.
     */
    private suspend fun fireOrMiss(snapshot: LiveSnapshot, reminder: LiveReminder): LiveSnapshot {
        val late = clock() - ReminderPlan.plannedWallMs(snapshot.session, reminder.offsetSec)
        val limit = if (scheduler.canScheduleExact()) {
            ReminderPlan.CATCH_UP_LIMIT_MS
        } else {
            ReminderPlan.DEGRADED_CATCH_UP_LIMIT_MS
        }
        if (late <= limit) return fire(snapshot, reminder)
        val id = reminder.intakeId ?: return snapshot
        if (snapshot.statuses[id] != IntakeStatus.PENDING) return snapshot
        sessions.setIntakeStatus(id, IntakeStatus.MISSED, actedAt = null)
        return reload(snapshot) ?: snapshot
    }

    private suspend fun fire(snapshot: LiveSnapshot, reminder: LiveReminder): LiveSnapshot {
        val id = reminder.intakeId
        if (id != null) {
            // Déjà notifiée ou traitée (alarme répétée, rattrapage concurrent) : rien de plus.
            if (!sessions.markIntakeFired(id, elapsedClock(), clock())) return snapshot
        }
        effects.showReminder(snapshot.session.id, reminder)
        return if (id != null) reload(snapshot) ?: snapshot else snapshot
    }

    private suspend fun finish(session: SessionEntity, status: SessionStatus) {
        val now = clock()
        val finalPauseMs =
            if (session.status == SessionStatus.PAUSED) (now - (session.pausedAt ?: now)).coerceAtLeast(0) else 0
        val pausedTotal = session.pausedTotalMs + finalPauseMs
        val ended = session.copy(status = status, endedAt = now, pausedAt = null, pausedTotalMs = pausedTotal)
        if (session.format == SessionFormat.MULTISPORT) {
            // Ticket 085-e : en une transaction (défaut D2 de la QA) ; arrêtée en pause, la pause finale entre dans
            // `pausedTotalMs` et les débuts de segment confirmés en sont décalés, comme à la reprise (revue) ; seules
            // les prises encore prescrites des segments avec rappels (vélo, course) passent « Non confirmé » (défaut D3,
            // comme BUG-208 : rien en natation ni en transition).
            sessions.finishTriathlon(ended, finalPauseMs, triathlonIntakesToClose(session))
        } else {
            // BUG-208 : un sport sans rappel pendant l'effort (natation) ne suit pas ses prises (l'appli prescrit, elle
            // ne contrôle pas) : ses arrêts restent prévus, jamais « Non confirmé ».
            if (session.sport.remindersDuringEffort) sessions.markMissed(session.id)
            sessions.update(ended)
        }
        device.clear()
        effects.cancelReminders()
        _live.value = null
        effects.syncService(null)
    }

    /**
     * Prises d'un triathlon à marquer « Non confirmé » à la fin (défaut D3 de la QA) : celles, encore prescrites
     * ([SegmentTimeline.prescribed]), des segments avec rappels pendant l'effort ; jamais une prise rangée en natation ou
     * en transition (BUG-208), ni une prise du vélo que « Je pars courir » a retirée.
     */
    private suspend fun triathlonIntakesToClose(session: SessionEntity): List<Long> {
        val details = sessions.getDetails(session.id) ?: return emptyList()
        val timeline = SegmentTimeline.of(session, sessions.segments(session.id)) ?: return emptyList()
        return timeline.prescribed(details.orderedIntakes())
            .filter { timeline.segmentOf(it).remindersDuringEffort }
            .map { it.id }
    }

    private fun scheduleUpcoming(snapshot: LiveSnapshot) {
        val session = snapshot.session
        for (reminder in ReminderPlan.upcoming(session, snapshot.reminders, snapshot.statuses, clock())) {
            lastMechanism = scheduler.schedule(
                session.id,
                reminder.key,
                ReminderPlan.plannedWallMs(session, reminder.offsetSec)
            )
        }
    }

    private fun publish(snapshot: LiveSnapshot?) {
        _live.value = snapshot
        effects.syncService(snapshot)
    }

    private suspend fun activeSnapshot(): LiveSnapshot? = sessions.activeSession()?.let { load(it) }

    private suspend fun reload(snapshot: LiveSnapshot): LiveSnapshot? =
        sessions.get(snapshot.session.id)?.let { load(it, snapshot.reminders) }

    private suspend fun load(session: SessionEntity, reminders: List<LiveReminder>? = null): LiveSnapshot? {
        val details = sessions.getDetails(session.id) ?: return null
        val profile = runSuspendCatching { profiles.current() }.getOrDefault(UserProfile())
        val formats = ReminderFormats.of(context.resources)
        if (session.format == SessionFormat.MULTISPORT) {
            // Ticket 085-e : rappels par segment, prises à leur heure effective (écart réel / prévu de leur segment).
            val segments = sessions.segments(session.id)
            val plan = reminders ?: LiveReminders.buildTriathlon(
                details,
                segments,
                profile,
                { sport -> ReminderWording.of(context.resources, sport) },
                formats
            )
            val intakes = SegmentTimeline.of(session, segments)?.prescribed(details.orderedIntakes())
                ?: details.orderedIntakes()
            return LiveSnapshot(session, plan, intakes, segments)
        }
        val plan = reminders ?: LiveReminders.build(
            details,
            profile,
            ReminderWording.of(context.resources, session.sport),
            formats
        )
        return LiveSnapshot(session, plan, details.orderedIntakes())
    }

    companion object {
        const val TEST_DELAY_MS = 60_000L
    }
}

/** Effets réels : notifications « Prises » et service de premier plan « Séance en cours ». */
class AndroidLiveEffects(
    private val context: Context,
    private val scheduler: ReminderScheduler,
    private val clock: () -> Long
) : LiveEffects {
    override fun showReminder(sessionId: Long, reminder: LiveReminder) =
        ReminderNotifications.showReminder(context, sessionId, reminder)

    override fun cancelReminder(key: String) = ReminderNotifications.cancelReminder(context, key)

    override fun cancelReminders() = ReminderNotifications.cancelReminders(context)

    override fun syncService(snapshot: LiveSnapshot?) {
        // Ticket 084-g (CA5) : sans rappel pendant l'effort (natation), aucun service de premier plan.
        if (snapshot == null || !LiveSessionService.needed(snapshot)) {
            LiveSessionService.stop(context)
        } else {
            LiveSessionService.startOrUpdate(context, snapshot, !scheduler.canScheduleExact(), clock())
        }
    }
}

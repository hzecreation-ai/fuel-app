package app.fuel.feature.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.SessionCapabilities
import app.fuel.reminders.LiveReminders
import app.fuel.reminders.LiveSessionActions
import app.fuel.reminders.SegmentTimeline
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Dernière décision « Pris » / « Sauté » prise depuis l'écran, pour le message « Annuler » de 5 s (SEC-4).
 *
 * @property previous statut avant l'action (`PENDING` ou `FIRED`), rétabli par « Annuler ».
 */
data class LiveDecision(val intakeId: Long, val status: IntakeStatus, val previous: IntakeStatus, val label: String)

/**
 * Écran « Séance en cours » (RAP-1) : état lu en direct dans Room (séance, prises, produits), actions déléguées au
 * contrôleur des rappels ([actions]), qui garde alarmes, notifications et service cohérents.
 *
 * @param backgroundErrors gestionnaire commun des erreurs de fond (`AppContainer.backgroundErrors`, ADR 007).
 * @param degraded vrai si les rappels risquent d'être en retard (autorisation d'alarme exacte ou notifications
 * refusées) ; relu à chaque chargement.
 * @param clock heure murale (ms) : celle de l'écran (`AppContainer.clock`), pour la prise courante d'un triathlon.
 */
class LiveSessionViewModel(
    private val sessionId: Long,
    sessionRepository: SessionRepository,
    profileRepository: ProfileRepository,
    private val actions: LiveSessionActions,
    private val backgroundErrors: CoroutineExceptionHandler,
    private val degraded: () -> Boolean = { false },
    private val clock: () -> Long
) : ViewModel() {
    val state: StateFlow<LiveSessionUi> = combine(
        sessionRepository.details(sessionId),
        profileRepository.profile,
        // Ticket 085-e : segments d'un triathlon (heure de début posée par le bouton) ; vide pour une séance simple.
        sessionRepository.observeSegments(sessionId)
    ) { details, profile, segments -> uiOf(details, profile, segments) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LiveSessionUi())

    private val _decision = MutableStateFlow<LiveDecision?>(null)

    /** Message « Prise notée — Annuler » à afficher, puis consommé par [onDecisionShown]. */
    val decision: StateFlow<LiveDecision?> = _decision.asStateFlow()

    private fun uiOf(
        details: SessionDetails?,
        profile: UserProfile,
        segments: List<SessionSegmentEntity>
    ): LiveSessionUi {
        // Ticket 085-d1 : séance qui ne se démarre pas (triathlon à la saisie illisible, ticket 085-e) : introuvable.
        if (details == null || !SessionCapabilities.canStart(details.session)) {
            return LiveSessionUi(loading = false, notFound = true)
        }
        val products = details.items.mapNotNull { item ->
            runCatching { item.id to ProductSnapshot.fromJson(item.productSnapshotJson) }.getOrNull()
        }.toMap()
        val timeline = SegmentTimeline.of(details.session, segments)
        if (timeline != null) {
            // Ticket 085-e : triathlon ; prises à leur heure effective, pas de piste « boire en continu » de séance (une
            // par segment, dans les rappels), intervalle du vélo (segment principal) pour la tolérance de la carte.
            return LiveSessionUi(
                loading = false,
                session = details.session,
                intakes = timeline.prescribed(details.orderedIntakes()),
                products = products,
                degraded = degraded(),
                intervalMin = segments.firstOrNull { it.sport == details.session.sport }?.intakeIntervalMin
                    ?: LiveReminders.intervalOf(details.session, profile),
                timeline = timeline
            )
        }
        return LiveSessionUi(
            loading = false,
            session = details.session,
            intakes = details.orderedIntakes(),
            products = products,
            hydration = LiveReminders.hydrationOf(details, profile),
            intervalMin = LiveReminders.intervalOf(details.session, profile),
            degraded = degraded(),
            // Ticket 084-g : arrêts d'une séance sans rappel (contenu par mode : boisson, gels, autres).
            stops = if (details.session.sport.remindersDuringEffort) emptyList() else CompanionPlanModel.stops(details)
        )
    }

    fun taken() = decide(IntakeStatus.TAKEN)

    fun skipped() = decide(IntakeStatus.SKIPPED)

    private fun decide(status: IntakeStatus) {
        // BUG-221 : prise courante à l'heure de l'appui (triathlon : jamais une prise d'un sport dépassé).
        val intake = state.value.currentAt(clock()) ?: return
        viewModelScope.launch(action("live-decide")) {
            val previous = actions.decide(sessionId, intake.id, status) ?: return@launch
            _decision.value = LiveDecision(intake.id, status, previous, intake.label)
        }
    }

    /** « Annuler » du message de 5 s : la prise retrouve son statut précédent. */
    fun undo(decision: LiveDecision) {
        viewModelScope.launch(action("live-undo")) { actions.undo(sessionId, decision.intakeId, decision.previous) }
    }

    fun onDecisionShown() {
        _decision.value = null
    }

    fun pause() {
        viewModelScope.launch(action("live-pause")) { actions.pause() }
    }

    /**
     * Triathlon (ticket 085-e) : bouton qui nomme le sport qu'il démarre (« Je pars à vélo », « Je pars courir ») ; le
     * contrôleur démarre le sport suivant celui en cours et recale les rappels restants. Aucune confirmation demandée.
     */
    fun startNextSegment() {
        viewModelScope.launch(action("live-next-segment")) { actions.startNextSegment(sessionId) }
    }

    fun resume() {
        viewModelScope.launch(action("live-resume")) { actions.resume() }
    }

    /** « Terminer » (appui long 1 s) : séance `DONE`, puis [onFinished] avec son identifiant. */
    fun finish(onFinished: (Long) -> Unit) {
        viewModelScope.launch(action("live-stop")) { actions.stop()?.let(onFinished) }
    }

    /**
     * « Annuler la séance » confirmé (BUG-155) : la séance redevient prévue (rappels, notifications et service
     * arrêtés par le contrôleur), puis [onCancelled] (retour à l'accueil). Rien n'est fait sans séance active.
     */
    fun cancel(onCancelled: () -> Unit) {
        viewModelScope.launch(action("live-cancel")) { actions.cancel()?.let { onCancelled() } }
    }

    /**
     * Ticket 044, décision P2 du porteur : les 5 actions (Pris / Sauté, Annuler, Pause, Reprendre, Terminer)
     * s'exécutent pendant l'effort ; une erreur imprévue y est signalée par le gestionnaire commun, sans plantage.
     */
    private fun action(name: String): CoroutineContext = CoroutineName(name) + backgroundErrors

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

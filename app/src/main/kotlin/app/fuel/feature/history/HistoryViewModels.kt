package app.fuel.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.Symptom
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SavedSessionIntakes
import app.fuel.engine.Sport
import app.fuel.reminders.LiveReminders
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val STOP_TIMEOUT_MS = 5_000L

/**
 * Fiche calculée d'une séance, avec la piste hydratation de son plan (rythme de la séance, sinon du profil). Triathlon
 * (BUG-216) : piste de chaque segment, comme les rappels de la séance en cours (`LiveReminders.triathlonHydrationOf`),
 * jamais celle du sport de la séance.
 */
internal fun recordOf(details: SessionDetails, profile: UserProfile): SessionRecord =
    if (details.session.format == SessionFormat.MULTISPORT) {
        HistoryModel.triathlonRecordOf(
            details,
            LiveReminders.triathlonHydrationOf(details, details.segments, profile)
        )
    } else {
        HistoryModel.recordOf(details, LiveReminders.hydrationOf(details, profile))
    }

/**
 * Fiche d'une séance (écran de la fiche seulement, pas la liste) : [recordOf] et « rien pendant » d'après le calcul
 * refait de la séance (ticket 084-f, CA6, `SavedSessionIntakes.outlook`), avec ses conseils « Après » (BUG-208).
 */
internal fun recordWithTargetsOf(details: SessionDetails, profile: UserProfile): SessionRecord {
    val outlook = SavedSessionIntakes.outlook(details.session)
    return recordOf(details, profile).copy(
        nothingDuring = outlook.nothingDuring,
        afterAdvice = outlook.advice.after,
        recovery = outlook.recovery
    )
}

/** État de la liste de l'historique. */
data class HistoryUi(
    val loading: Boolean = true,
    val filters: HistoryFilters = HistoryFilters(),
    val records: List<SessionRecord> = emptyList(),
    /** Option « Triathlon » du filtre (ticket 085-f) : au moins un triathlon enregistré, ou filtre déjà choisi. */
    val showTriathlonFilter: Boolean = false
)

/**
 * Onglet « Historique » (HIS-3 CA1) : liste chronologique (plus récentes d'abord), filtrable par sport et par période.
 * Filtres conservés si le système tue le processus.
 *
 * « Maintenant » (début de la période et séances prévues dont la fin est passée) est lu **au changement de filtre ou au
 * réabonnement** (retour au premier plan après plus de 5 s, `WhileSubscribed`), pas en continu : une séance prévue
 * dont la fin passe pendant que la liste reste affichée n'y apparaît qu'au prochain de ces événements. Pas de
 * minuterie permanente (batterie, et inactivité nécessaire aux tests Compose).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(
    private val sessionRepository: SessionRepository,
    profileRepository: ProfileRepository,
    private val savedState: SavedStateHandle,
    private val clock: Clock
) : ViewModel() {
    private val filters = MutableStateFlow(
        HistoryFilters(
            sport = savedState.get<String>(KEY_SPORT)?.let { name -> Sport.entries.firstOrNull { it.name == name } },
            period = savedState.get<String>(KEY_PERIOD)
                ?.let { name -> HistoryPeriod.entries.firstOrNull { it.name == name } }
                ?: HistoryPeriod.ALL,
            triathlon = savedState.get<Boolean>(KEY_TRIATHLON) ?: false
        )
    )

    val state: StateFlow<HistoryUi> = filters
        .flatMapLatest { current ->
            // Période et « maintenant » relus à chaque changement de filtre ou abonnement (retour au premier plan).
            combine(
                sessionRepository.history(
                    current.querySport,
                    current.period.fromMs(clock),
                    clock.millis(),
                    current.queryFormat
                ),
                profileRepository.profile,
                sessionRepository.hasMultisport()
            ) { list, profile, hasTriathlon ->
                HistoryUi(false, current, list.map { recordOf(it, profile) }, hasTriathlon || current.triathlon)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HistoryUi(filters = filters.value))

    fun selectSport(sport: Sport?) = update(filters.value.copy(sport = sport, triathlon = false))

    /** Ticket 085-f : les seuls triathlons. */
    fun selectTriathlon() = update(filters.value.copy(sport = null, triathlon = true))

    fun selectPeriod(period: HistoryPeriod) = update(filters.value.copy(period = period))

    private fun update(value: HistoryFilters) {
        savedState[KEY_SPORT] = value.sport?.name
        savedState[KEY_TRIATHLON] = value.triathlon
        savedState[KEY_PERIOD] = value.period.name
        filters.value = value
    }

    private companion object {
        const val KEY_SPORT = "history.sport"
        const val KEY_PERIOD = "history.period"
        const val KEY_TRIATHLON = "history.triathlon"
    }
}

/** État de la fiche d'une séance. */
data class SessionRecordUi(val loading: Boolean = true, val record: SessionRecord? = null) {
    val notFound: Boolean get() = !loading && record == null
}

/**
 * Fiche d'une séance (HIS-3 CA2) : prévu vs réalisé, ressenti, origine ; corrections des prises (« Pris » après coup,
 * recette PO du 015), enregistrement a posteriori d'une séance prévue (HIS-1 CA1), suppression (HIS-1 CA3).
 */
class SessionRecordViewModel(
    private val sessionId: Long,
    private val sessionRepository: SessionRepository,
    private val profileRepository: ProfileRepository
) : ViewModel() {
    val state: StateFlow<SessionRecordUi> = combine(
        sessionRepository.details(sessionId),
        profileRepository.profile
    ) { details, profile ->
        SessionRecordUi(loading = false, record = details?.let { recordWithTargetsOf(it, profile) })
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SessionRecordUi())

    /** Prise marquée « Pris » ([taken]) ou « Non prise » ; sans effet pendant la séance (vérifié par la base). */
    fun setTaken(intakeId: Long, taken: Boolean) {
        viewModelScope.launch { sessionRepository.correctIntake(sessionId, intakeId, taken) }
    }

    fun markAllTaken() {
        viewModelScope.launch { sessionRepository.markAllTaken(sessionId) }
    }

    /**
     * « Enregistrer comme faite » : séance prévue passée `DONE`, prises à confirmer ; réglages des rappels figés avec
     * ceux du profil courant (comme au démarrage, ticket 015).
     */
    fun recordAsDone() {
        viewModelScope.launch { sessionRepository.recordAsDone(sessionId, profileRepository.profile.first()) }
    }

    /**
     * Suppression confirmée par l'écran (HIS-1 CA3) : séance, prises et ressenti. Refusée en base pour une séance en
     * cours ou en pause (BUG-039). [onResult] reçoit `true` seulement si la séance a été supprimée.
     */
    fun delete(onResult: (deleted: Boolean) -> Unit) {
        viewModelScope.launch { onResult(sessionRepository.deleteIfNotActive(sessionId)) }
    }

    /**
     * Ticket 106 (CA8) : suppression du ressenti depuis la fiche, confirmée par l'écran ; même chemin que le
     * formulaire ([SessionRepository.deleteFeedback]). La séance reste ; la fiche repasse d'elle-même à « sans
     * ressenti » (flux Room), sans message.
     */
    fun deleteFeedback() {
        viewModelScope.launch { sessionRepository.deleteFeedback(sessionId) }
    }
}

/** État du formulaire de ressenti : fiche de la séance (résumé) et saisie. */
data class FeedbackUi(
    val loading: Boolean = true,
    val record: SessionRecord? = null,
    val form: FeedbackForm = FeedbackForm(),
    val saving: Boolean = false,
    /** Suppression du ressenti en cours d'écriture (ticket 106). */
    val deleting: Boolean = false
) {
    val notFound: Boolean get() = !loading && record == null

    /** Un ressenti existe déjà : l'écran le modifie. */
    val editing: Boolean get() = record?.feedback != null

    /** Enregistrement ou suppression en cours : les deux actions sont bloquées (ticket 106). */
    val busy: Boolean get() = saving || deleting

    /** Saisie différente du ressenti enregistré (confirmation avant de changer d'onglet, BUG-029). */
    val hasUnsavedChanges: Boolean get() = !loading && record != null && form != FeedbackForm.of(record.feedback)
}

/**
 * Formulaire de ressenti (HIS-2), à la fin du mode « Séance en cours » (ignorable : « Plus tard ») ou depuis la fiche
 * (saisie ou modification après coup). Saisie conservée si le système tue le processus.
 */
class FeedbackViewModel(
    private val sessionId: Long,
    private val sessionRepository: SessionRepository,
    profileRepository: ProfileRepository,
    private val savedState: SavedStateHandle,
    private val clock: Clock
) : ViewModel() {
    private val form = MutableStateFlow(restoredForm())
    private val saving = MutableStateFlow(false)
    private val deleting = MutableStateFlow(false)

    val state: StateFlow<FeedbackUi> = combine(
        sessionRepository.details(sessionId),
        profileRepository.profile,
        form,
        saving,
        deleting
    ) { details, profile, current, isSaving, isDeleting ->
        FeedbackUi(
            loading = false,
            record = details?.let { recordOf(it, profile) },
            form = current,
            saving = isSaving,
            deleting = isDeleting
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), FeedbackUi(form = form.value))

    init {
        // Modification : formulaire pré-rempli une seule fois avec le ressenti enregistré (pas après une restauration).
        if (savedState.get<Boolean>(KEY_LOADED) != true) {
            viewModelScope.launch {
                val existing = sessionRepository.getDetails(sessionId)?.feedback
                if (savedState.get<Boolean>(KEY_LOADED) != true) {
                    savedState[KEY_LOADED] = true
                    if (existing != null) edit { FeedbackForm.of(existing) }
                }
            }
        }
    }

    /**
     * Réponse [value] à la question [scale] (effort, forme ou digestion, ticket 034) ; toucher la réponse déjà choisie
     * la retire (ticket 104).
     */
    fun select(scale: FeedbackScale, value: Int) = edit { it.choose(scale, value) }

    fun toggle(symptom: Symptom) = edit { it.toggle(symptom) }

    fun setComment(value: String) = edit { it.copy(comment = value.take(FeedbackForm.COMMENT_MAX_LENGTH)) }

    /**
     * Enregistre le ressenti (date de première saisie conservée), puis [onSaved]. Incomplet : rien n'est fait. Séance
     * supprimée pendant la saisie (mineur 6 de la revue) : rien à enregistrer, [onSaved] est appelé quand même pour
     * quitter l'écran au lieu d'un échec silencieux.
     */
    fun save(onSaved: () -> Unit) {
        if (saving.value || deleting.value) return
        val current = form.value
        if (!current.canSave) return
        saving.value = true
        viewModelScope.launch {
            try {
                val details = sessionRepository.getDetails(sessionId)
                val entity = current.toEntity(sessionId, details?.feedback?.createdAt ?: clock.millis())
                if (details != null && entity != null) {
                    // Séance supprimée entre-temps : le dépôt répond NOT_FOUND, même issue que ci-dessus.
                    sessionRepository.saveFeedback(entity)
                }
                onSaved()
            } finally {
                saving.value = false
            }
        }
    }

    /**
     * Supprime le ressenti enregistré (ticket 106, confirmation demandée par l'écran) : réponses, symptômes, note et
     * ancien confort digestif ; la séance reste. La saisie est vidée (plus rien « non enregistré » : la sortie ne
     * redemande pas confirmation), puis [onDeleted] pour quitter l'écran. Sans ressenti en base (déjà supprimé, séance
     * supprimée entre-temps), rien n'est écrit et [onDeleted] est appelé quand même.
     */
    fun deleteFeedback(onDeleted: () -> Unit) {
        if (saving.value || deleting.value) return
        deleting.value = true
        viewModelScope.launch {
            try {
                sessionRepository.deleteFeedback(sessionId)
                edit { FeedbackForm() }
                onDeleted()
            } finally {
                deleting.value = false
            }
        }
    }

    private fun edit(change: (FeedbackForm) -> FeedbackForm) {
        val next = change(form.value)
        // Une saisie de l'utilisateur n'est jamais écrasée par le pré-remplissage encore en cours.
        savedState[KEY_LOADED] = true
        savedState[KEY_EFFORT] = next.effort
        savedState[KEY_FORM] = next.form
        savedState[KEY_DIGESTION] = next.digestion
        savedState[KEY_LEGACY_COMFORT] = next.legacyDigestiveComfort
        savedState[KEY_SYMPTOMS] = ArrayList(next.symptoms.map { it.name }.sorted())
        savedState[KEY_COMMENT] = next.comment
        form.value = next
    }

    private fun restoredForm(): FeedbackForm = FeedbackForm(
        effort = savedState.get<Int>(KEY_EFFORT),
        form = savedState.get<Int>(KEY_FORM),
        digestion = savedState.get<Int>(KEY_DIGESTION),
        legacyDigestiveComfort = savedState.get<Int>(KEY_LEGACY_COMFORT),
        symptoms = savedState.get<ArrayList<String>>(KEY_SYMPTOMS).orEmpty()
            .mapNotNull { name -> Symptom.entries.firstOrNull { it.name == name } }
            .toSet(),
        comment = savedState.get<String>(KEY_COMMENT).orEmpty()
    )

    private companion object {
        const val KEY_LOADED = "feedback.loaded"
        const val KEY_EFFORT = "feedback.effort"
        const val KEY_FORM = "feedback.form"
        const val KEY_DIGESTION = "feedback.digestion"
        const val KEY_LEGACY_COMFORT = "feedback.legacyComfort"
        const val KEY_SYMPTOMS = "feedback.symptoms"
        const val KEY_COMMENT = "feedback.comment"
    }
}

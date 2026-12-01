package app.fuel.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.fuel.data.repository.ProfileRepository
import app.fuel.feature.session.ReplanDay
import app.fuel.feature.session.ReplanForm
import app.fuel.feature.session.ReplanIssue
import app.fuel.feature.session.ReplanResult
import app.fuel.feature.session.ReplanWeather
import app.fuel.feature.session.SessionReplanner
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Replanification impossible (séance supprimée, démarrée, ou impossible à recalculer). */
enum class ReplanFailure { NOT_FOUND, NOT_EDITABLE, INVALID }

/** Séance replanifiée : l'écran quitte la fiche avec un message (nouveau départ, météo, horaires). */
data class ReplanDone(val startAtMillis: Long, val scheduleReset: Boolean, val weather: ReplanWeather)

/**
 * Choix du nouveau départ (ticket 053, CA2).
 *
 * @property form `null` : choix fermé.
 * @property showErrors erreur de saisie affichée (après un premier « Replanifier » refusé).
 * @property confirmScheduleReset la nouvelle météo change les besoins : confirmation avant d'effacer les horaires.
 */
data class ReplanUi(
    val form: ReplanForm? = null,
    val today: LocalDate = LocalDate.MIN,
    val issue: ReplanIssue? = null,
    val showErrors: Boolean = false,
    val working: Boolean = false,
    val confirmScheduleReset: Boolean = false,
    val failure: ReplanFailure? = null,
    val done: ReplanDone? = null
) {
    val open: Boolean get() = form != null

    /** Message d'erreur de saisie à afficher. */
    val shownIssue: ReplanIssue? get() = issue.takeIf { showErrors }
}

/**
 * « Replanifier » d'une séance « Pas démarrée » (ticket 053) depuis sa fiche : choix du jour (aujourd'hui, demain,
 * date du calendrier) et de l'heure, puis [SessionReplanner]. Seul un départ futur est accepté (CA2). Choix, erreurs,
 * confirmation et issue conservés à la rotation et à la mort du processus (CA7).
 */
class ReplanViewModel(
    private val sessionId: Long,
    private val replanner: SessionReplanner,
    private val profileRepository: ProfileRepository,
    private val savedState: SavedStateHandle,
    private val clock: Clock = Clock.systemDefaultZone()
) : ViewModel() {
    private val _state = MutableStateFlow(restored())
    val state: StateFlow<ReplanUi> = _state.asStateFlow()

    /** Ouvre le choix, proposé à l'heure d'origine ([plannedStartAt]) aujourd'hui si elle est à venir, sinon demain. */
    fun open(plannedStartAt: Long) {
        if (_state.value.open) return
        update { ReplanUi(form = ReplanForm.initial(plannedStartAt, clock.instant(), clock.zone)) }
    }

    fun selectDay(day: ReplanDay) = edit { it.copy(day = day) }

    /** Date du calendrier : « Autre date ». */
    fun pickDate(date: LocalDate) = edit { it.withDate(date) }

    fun setTime(text: String) = edit { it.copy(timeText = text) }

    /** « Annuler » : rien n'est modifié. */
    fun dismiss() {
        if (_state.value.working) return
        update { ReplanUi() }
    }

    /** « Replanifier » : départ futur ⇒ replanification ; sinon message sous le champ. */
    fun confirm() = submit(resetConfirmed = false)

    /** Confirmation des horaires à recalculer (règle du 023, CA3). */
    fun confirmScheduleReset() = submit(resetConfirmed = true)

    /** Refus : retour au choix du départ, rien n'est modifié. */
    fun dismissScheduleReset() = update { it.copy(confirmScheduleReset = false) }

    /** Message de fin affiché par l'écran. */
    fun consumeDone() = update { it.copy(done = null) }

    private fun submit(resetConfirmed: Boolean) {
        val current = _state.value
        val form = current.form ?: return
        if (current.working) return
        val now = clock.instant()
        val start = form.startAtMillis(now, clock.zone)
        if (form.issue(now, clock.zone) != null || start == null) {
            update { it.copy(showErrors = true, confirmScheduleReset = false) }
            return
        }
        update { it.copy(working = true, confirmScheduleReset = false, failure = null) }
        viewModelScope.launch {
            val profile = profileRepository.profile.first()
            val result = try {
                replanner.replan(sessionId, start, profile, resetConfirmed)
            } finally {
                _state.update { it.copy(working = false) }
            }
            update {
                when (result) {
                    is ReplanResult.Replanned ->
                        ReplanUi(done = ReplanDone(result.startAtMillis, result.scheduleReset, result.weather))

                    ReplanResult.ConfirmScheduleReset -> it.copy(confirmScheduleReset = true)

                    // L'heure est passée pendant la saisie ou la récupération de la météo.
                    ReplanResult.PastStart -> it.copy(showErrors = true)

                    ReplanResult.NotFound -> it.copy(failure = ReplanFailure.NOT_FOUND)

                    ReplanResult.NotEditable -> it.copy(failure = ReplanFailure.NOT_EDITABLE)

                    ReplanResult.Invalid -> it.copy(failure = ReplanFailure.INVALID)
                }
            }
        }
    }

    private fun edit(change: (ReplanForm) -> ReplanForm) {
        if (_state.value.working) return
        update { state -> state.form?.let { state.copy(form = change(it), failure = null) } ?: state }
    }

    /** Applique [change], recalcule l'erreur de saisie (jour courant de l'horloge) et sauvegarde. */
    private fun update(change: (ReplanUi) -> ReplanUi) {
        _state.update { state ->
            val next = change(state)
            val now = clock.instant()
            next.copy(today = now.atZone(clock.zone).toLocalDate(), issue = next.form?.issue(now, clock.zone))
        }
        persist()
    }

    private fun persist() {
        val state = _state.value
        savedState[KEY_DAY] = state.form?.day?.name
        savedState[KEY_DATE] = state.form?.dateIso
        savedState[KEY_TIME] = state.form?.timeText
        savedState[KEY_SHOW_ERRORS] = state.showErrors
        savedState[KEY_CONFIRM_RESET] = state.confirmScheduleReset
        savedState[KEY_FAILURE] = state.failure?.name
        savedState[KEY_DONE_START] = state.done?.startAtMillis
        savedState[KEY_DONE_RESET] = state.done?.scheduleReset
        savedState[KEY_DONE_WEATHER] = state.done?.weather?.name
    }

    private fun restored(): ReplanUi {
        val now = clock.instant()
        val form = savedState.get<String>(KEY_DAY)
            ?.let { name -> ReplanDay.entries.firstOrNull { it.name == name } }
            ?.let { day ->
                ReplanForm(day, savedState.get<String>(KEY_DATE), savedState.get<String>(KEY_TIME).orEmpty())
            }
        val done = savedState.get<Long>(KEY_DONE_START)?.let { start ->
            ReplanDone(
                start,
                savedState.get<Boolean>(KEY_DONE_RESET) == true,
                savedState.get<String>(KEY_DONE_WEATHER)
                    ?.let { name -> ReplanWeather.entries.firstOrNull { it.name == name } }
                    ?: ReplanWeather.NOT_AUTO
            )
        }
        return ReplanUi(
            form = form,
            today = now.atZone(clock.zone).toLocalDate(),
            issue = form?.issue(now, clock.zone),
            showErrors = savedState.get<Boolean>(KEY_SHOW_ERRORS) == true,
            // Confirmation affichée au moment de la mort du processus : affichée de nouveau.
            confirmScheduleReset = form != null && savedState.get<Boolean>(KEY_CONFIRM_RESET) == true,
            failure = savedState.get<String>(KEY_FAILURE)?.let { name ->
                ReplanFailure.entries.firstOrNull { it.name == name }
            },
            done = done
        )
    }

    private companion object {
        const val KEY_DAY = "replan.day"
        const val KEY_DATE = "replan.date"
        const val KEY_TIME = "replan.time"
        const val KEY_SHOW_ERRORS = "replan.showErrors"
        const val KEY_CONFIRM_RESET = "replan.confirmReset"
        const val KEY_FAILURE = "replan.failure"
        const val KEY_DONE_START = "replan.doneStart"
        const val KEY_DONE_RESET = "replan.doneReset"
        const val KEY_DONE_WEATHER = "replan.doneWeather"
    }
}

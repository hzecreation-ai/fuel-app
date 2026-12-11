package app.fuel.feature.session

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.FieldIssue
import app.fuel.domain.MultisportCalculator
import app.fuel.domain.MultisportOutcome
import app.fuel.domain.MultisportRequest
import app.fuel.domain.SaveMultisportCalculation
import app.fuel.domain.SavedTriathlonRecord
import app.fuel.domain.SessionEditing
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.formatDecimal
import app.fuel.domain.TriathlonErrorLocation
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonLegForm
import app.fuel.domain.TriathlonLegs
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.distancesByLeg
import app.fuel.engine.Sport
import app.fuel.engine.multisport.MultisportLeg
import java.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Saisie, calcul et enregistrement d'un triathlon dans le parcours « Nouvelle séance » (ticket 085-d1), extrait de
 * [NewSessionViewModel] comme [SessionWeatherController]. Agit sur [NewSessionUiState.triathlon] ; départ et météo
 * restent dans [NewSessionUiState.form] (saisis une fois), dont la durée suit le total du triathlon (fenêtre de la
 * prévision : départ → fin du dernier segment, maquette § 1.5).
 *
 * Nouvelle saisie par la tuile « Triathlon » du groupe Sport ([enter], ticket 085-d4) ; une séance `MULTISPORT`
 * enregistrée s'ouvre par [formsOf] (modification, « Voir les conseils »).
 */
internal class TriathlonController(
    private val state: MutableStateFlow<NewSessionUiState>,
    sessionRepository: SessionRepository,
    private val clock: Clock,
    private val persist: () -> Unit
) {
    private val calculator = MultisportCalculator()
    private val save = SaveMultisportCalculation(sessionRepository)

    private val hasFtp: Boolean get() = state.value.hasFtp

    /**
     * Passe le parcours en triathlon (tuile « Triathlon », ticket 085-d4) : aucun format choisi, rien de calculé.
     * Refusé en modification et pour une séance simple déjà enregistrée (on ne passe jamais d'une forme à l'autre,
     * maquette § 1.1, architecte § 7). Revenir sur « Triathlon » dans la même saisie restitue ce qui avait été saisi
     * (exigence du PO, point 5 du 085-d1) ; le résultat, lui, n'est pas gardé : il faut recalculer.
     */
    fun enter(): Boolean {
        val current = state.value
        if (current.triathlon != null) return true
        if (current.edit.editing || current.savedRecord != null || current.calculating) return false
        val parked = current.parkedTriathlon
        state.update {
            it.copy(
                // Référence vierge : une saisie restituée compte comme modifiée (quitter l'écran la protège).
                triathlon = TriathlonUi(form = parked ?: TriathlonForm(), pristine = TriathlonForm()),
                parkedTriathlon = null,
                calculation = null,
                engineErrors = emptyList(),
                showErrors = false,
                firstErrorField = null,
                // Formulaire commun : départ et météo de l'air (le vélo est le segment principal, ADR 014 § 1).
                form = it.form?.withSport(Sport.CYCLING, it.hasFtp)
                    ?.withDuration(parked?.let { tri -> tri.legs.totalMinutes.takeIf { tri.formatChosen } })
            )
        }
        persist()
        return true
    }

    /**
     * Revient à une séance simple (choix d'un sport) : seulement pour un triathlon jamais enregistré. La saisie est mise
     * de côté pour [enter] ; aucun résultat de triathlon ne reste affiché ni enregistrable (085-d4).
     */
    fun leave(): Boolean {
        val current = state.value
        val tri = current.triathlon ?: return true
        if (current.edit.editing || tri.savedRecord != null || current.calculating) return false
        state.update {
            it.copy(
                triathlon = null,
                parkedTriathlon = tri.form.copy(expanded = null),
                step = SessionStep.FORM,
                // La durée suivait le total du triathlon : la séance simple repart d'une durée à saisir.
                form = it.form?.withDuration(null)
            )
        }
        persist()
        return true
    }

    /**
     * Choix d'un format : remplace la saisie, sauf si elle a été modifiée (confirmation, [confirmReplace]). « Libre »
     * ne remplace rien ; reprendre le format affiché ne change rien.
     */
    fun chooseFormat(target: TriathlonPreset?) {
        val tri = state.value.triathlon ?: return
        if (tri.form.formatChosen && target == tri.form.preset) return
        if (tri.form.needsReplaceConfirmation(target)) {
            updateUi { it.copy(replaceTarget = target) }
            return
        }
        edit { it.withFormat(target, hasFtp) }
    }

    fun confirmReplace() {
        val target = state.value.triathlon?.replaceTarget ?: return
        updateUi { it.copy(replaceTarget = null) }
        edit { it.withFormat(target, hasFtp) }
    }

    fun dismissReplace() = updateUi { it.copy(replaceTarget = null) }

    fun toggleLeg(leg: MultisportLeg) = edit { it.toggle(leg) }

    fun editLeg(leg: MultisportLeg, transform: (TriathlonLegForm) -> TriathlonLegForm) = edit {
        it.editLeg(leg, transform)
    }

    fun setTransition(leg: MultisportLeg, minutes: Int) = edit { it.withTransition(leg, minutes) }

    /** Profil modifié pendant la saisie : modes d'intensité gardés disponibles (FTP retirée, R13). */
    fun onProfile(hasFtp: Boolean) {
        if (state.value.triathlon == null) return
        updateUi { it.copy(form = it.form.withProfile(hasFtp)) }
    }

    /** Modifie la saisie ; la durée du formulaire commun suit le total (fenêtre de la météo). */
    private fun edit(transform: (TriathlonForm) -> TriathlonForm) {
        if (state.value.calculating) return
        state.update { s ->
            val tri = s.triathlon ?: return@update s
            val form = transform(tri.form)
            s.copy(
                triathlon = tri.copy(form = form, errors = TriathlonErrorLocation.NONE, formatMissing = false),
                engineErrors = emptyList(),
                form = s.form?.withDuration(form.legs.totalMinutes.takeIf { form.formatChosen })
            )
        }
        persist()
    }

    private fun updateUi(transform: (TriathlonUi) -> TriathlonUi) {
        state.update { s -> s.triathlon?.let { s.copy(triathlon = transform(it)) } ?: s }
        persist()
    }

    /**
     * « Calculer » : saisie complète ⇒ `MultisportEngine` et résultat ; sinon erreurs situées (format non choisi, champ
     * de segment, départ ou météo, erreurs du moteur rendues par un segment ou communes). Le premier segment en erreur
     * s'ouvre et son premier champ fautif reçoit le focus ; la saisie n'est jamais effacée. [silent] : restauration,
     * aucune erreur affichée.
     */
    fun calculate(silent: Boolean, onSuccess: () -> Unit) {
        val s = state.value
        val tri = s.triathlon ?: return
        val host = s.form ?: return
        val request = tri.form.toRequest(host, s.profile)
        if (request == null) {
            if (!silent) showFormErrors(tri, host)
            return
        }
        when (val outcome = calculator.calculate(request)) {
            is MultisportOutcome.Invalid -> if (!silent) showEngineErrors(outcome.located)

            is MultisportOutcome.Success -> {
                val start = host.startAtMillis(clock.instant(), clock.zone) ?: clock.millis()
                state.update {
                    it.copy(
                        calculating = false,
                        showErrors = false,
                        engineErrors = emptyList(),
                        firstErrorField = null,
                        calculationStartAtMillis = start,
                        step = if (silent) it.step else SessionStep.RESULT,
                        triathlon = it.triathlon?.copy(
                            calculation = outcome.calculation,
                            errors = TriathlonErrorLocation.NONE,
                            formatMissing = false,
                            focus = null
                        )
                    )
                }
                onSuccess()
                persist()
            }
        }
    }

    private fun showFormErrors(tri: TriathlonUi, host: SessionForm) {
        val form = tri.form
        val leg = form.legsWithIssues().firstOrNull()
        val focus = leg?.let { TriathlonFocus(it, firstField(form, it)) }
        val hostField = TriathlonForm.hostIssues(host).keys.minByOrNull { it.ordinal }
        state.update {
            it.copy(
                calculating = false,
                showErrors = true,
                engineErrors = emptyList(),
                // Départ d'abord (en haut de l'écran), puis le premier segment.
                firstErrorField = hostField?.takeIf { field -> field == SessionField.START_TIME || leg == null },
                errorFocusRequest = it.errorFocusRequest + 1,
                triathlon = tri.copy(
                    form = if (leg != null && form.formatChosen) form.copy(expanded = leg) else form,
                    formatMissing = !form.formatChosen,
                    errors = TriathlonErrorLocation.NONE,
                    focus = focus.takeIf { form.formatChosen }
                )
            )
        }
        persist()
    }

    private fun showEngineErrors(located: TriathlonErrorLocation) {
        val tri = state.value.triathlon ?: return
        val leg = located.legs.firstOrNull { l -> located.byLeg[l].orEmpty().any { SessionForm.fieldOf(it) != null } }
        val field = leg?.let { l ->
            located.byLeg[l].orEmpty().mapNotNull(SessionForm::fieldOf).minByOrNull { it.ordinal }
        }
        state.update {
            it.copy(
                calculating = false,
                showErrors = true,
                // Erreurs communes (température, humidité) : sous les champs de la météo, saisis une fois.
                engineErrors = located.shared,
                firstErrorField = located.shared.mapNotNull(SessionForm::fieldOf).minByOrNull { f -> f.ordinal }
                    .takeIf { leg == null },
                errorFocusRequest = it.errorFocusRequest + 1,
                triathlon = tri.copy(
                    form = if (leg != null) tri.form.copy(expanded = leg) else tri.form,
                    errors = located,
                    focus = if (leg != null && field != null) TriathlonFocus(leg, field) else null
                )
            )
        }
        persist()
    }

    private fun firstField(form: TriathlonForm, leg: MultisportLeg): SessionField {
        val fields = form.fieldIssues(leg).keys + form.triathlonIssues(leg).keys +
            listOfNotNull(SessionField.DISTANCE.takeIf { form.distanceUnreadable(leg) })
        return fields.minByOrNull { it.ordinal } ?: SessionField.DURATION
    }

    /**
     * Enregistre le triathlon calculé ([SaveMultisportCalculation]) ; [confirmed] : effacement des horaires accepté.
     * Rien à faire si le résultat affiché est déjà enregistré.
     */
    suspend fun save(confirmed: Boolean) {
        val s = state.value
        val tri = s.triathlon ?: return
        val calculation = tri.calculation ?: return
        val host = s.form ?: return
        val start = s.calculationStartAtMillis ?: return
        if (s.saving || s.saveStatus == SaveStatus.SAVED) return
        state.update { it.copy(saving = true) }
        val outcome = save(
            calculation,
            tri.form.distances(),
            start,
            host.weatherSource,
            existing = tri.savedRecord,
            editing = s.edit.editing,
            resetConfirmed = confirmed
        )
        state.update {
            when (outcome) {
                is SaveMultisportCalculation.Outcome.Saved -> it.copy(
                    saving = false,
                    pristineForm = host,
                    triathlon = it.triathlon?.copy(savedRecord = outcome.record, pristine = tri.form),
                    edit = it.edit.copy(scheduleReset = it.edit.scheduleReset || outcome.scheduleReset)
                )

                SaveMultisportCalculation.Outcome.ScheduleResetToConfirm ->
                    it.copy(saving = false, edit = it.edit.copy(confirmScheduleReset = true))

                is SaveMultisportCalculation.Outcome.Unavailable ->
                    it.copy(saving = false, edit = it.edit.copy(unavailable = outcome.reason))
            }
        }
        persist()
    }

    companion object {
        /**
         * Formulaires d'un triathlon enregistré (réouverture, modification ; architecte § 4 et § 6) : la saisie
         * (`inputsJson`) et les distances lues dans `session_segment` ; départ, et météo lue dans les conditions
         * communes enregistrées (heure la plus chaude comprise), pour retrouver exactement la même saisie du moteur.
         */
        fun formsOf(
            session: SessionEntity,
            request: MultisportRequest,
            segments: List<SessionSegmentEntity>,
            hasFtp: Boolean,
            clock: Clock
        ): Pair<SessionForm, TriathlonForm> {
            val triathlon = TriathlonForm.of(request, segments.distancesByLeg(), hasFtp)
            val conditions = request.conditions
            val base = SessionEditing.formOf(session, hasFtp, clock.instant(), clock.zone)
                .withDuration(triathlon.legs.totalMinutes)
                .copy(
                    temperatureText = conditions.temperatureCelsius?.let(::formatDecimal).orEmpty(),
                    humidityText = conditions.relativeHumidityPercent?.let(::formatDecimal).orEmpty(),
                    forecastPeakTemperature = conditions.peakTemperatureCelsius,
                    forecastPeakHumidity = conditions.peakRelativeHumidityPercent
                )
            // Prévision liée au départ et à la durée totale enregistrés (BUG-019) : « AUTO » tant qu'ils ne changent pas.
            val host = base.copy(forecastDeparture = base.weatherWindowKey.takeIf { base.weatherFromForecast })
            return host to triathlon
        }

        /** Saisie relue : référence de « Séance enregistrée » ([SavedTriathlonRecord]). */
        fun recordOf(session: SessionEntity, request: MultisportRequest, triathlon: TriathlonForm) =
            SavedTriathlonRecord(
                session.id,
                request,
                SavedTriathlonRecord.distancesOf(triathlon.distances()),
                session.plannedStartAt
            )

        /** Champs de la durée du formulaire commun : total du triathlon (`null` : vide, aucun format choisi). */
        fun SessionForm.withDuration(minutes: Int?): SessionForm {
            val (hours, mins) = TriathlonLegForm.ofMinutes(minutes)
            return copy(durationHoursText = hours, durationMinutesText = mins)
        }

        /** Problèmes de format d'un champ de segment, ou `null`. */
        fun TriathlonForm.issue(leg: MultisportLeg, field: SessionField): FieldIssue? = fieldIssues(leg)[field]

        /** Segments sportifs dans l'ordre (raccourci des écrans). */
        val SPORT_LEGS: List<MultisportLeg> get() = TriathlonLegs.SPORT_LEGS
    }
}

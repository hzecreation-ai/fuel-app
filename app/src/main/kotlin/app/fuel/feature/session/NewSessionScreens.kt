package app.fuel.feature.session

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.FieldIssue
import app.fuel.domain.SessionField
import app.fuel.domain.SessionForm
import app.fuel.domain.StartDay
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.home.UpcomingTarget
import app.fuel.feature.home.target
import app.fuel.feature.profile.SPORTS
import app.fuel.runSuspendCatching
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.ActionPairSecondary
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceGroupLayout
import app.fuel.ui.components.ChoiceGroupVariant
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelNumberField
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SubScreen
import app.fuel.ui.iconRes
import app.fuel.ui.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import kotlin.math.roundToInt

/**
 * Parcours « Nouvelle séance » relié à son ViewModel ; [onExit] quitte le parcours. [onCompose] (ticket 013) :
 * une fois la séance enregistrée, le bouton du résultat devient « Composer le ravito » (identifiant de la séance).
 * Liste Intervals.icu (ticket 036) : [onOpenSaved] ouvre une séance déjà enregistrée, [onOpenRecord] la fiche d'une
 * séance terminée (ticket 045), [onConnect] Réglages › Intervals.icu (« Connecter Intervals.icu », « Vérifier la clé »).
 *
 * BUG-112 : quitter le parcours (flèche ou retour système, là où [NewSessionViewModel.back] renvoie `false`) avec une
 * saisie non enregistrée demande confirmation ; les retours internes (résultat → saisie, détail → résultat, liste
 * Intervals.icu fermée) restent directs. La boîte survit à la rotation et à la mort du processus.
 */
@Composable
fun NewSessionRoute(
    viewModel: NewSessionViewModel,
    onExit: () -> Unit,
    onCompose: ((Long) -> Unit)? = null,
    onDeleted: () -> Unit = onExit,
    onOpenSaved: (Long) -> Unit = {},
    onOpenRecord: (Long) -> Unit = onOpenSaved,
    onConnect: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val upcoming by viewModel.upcoming.collectAsStateWithLifecycle()
    val edit = state.edit
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    val protectLeave = SessionFormLayout.confirmsLeave(state)
    val onBack = {
        if (!viewModel.back()) {
            if (SessionFormLayout.confirmsLeave(viewModel.state.value)) confirmLeave = true else onExit()
        }
    }
    // Pendant le calcul (BUG-054), le retour système passe aussi par le ViewModel : calcul annulé, puis sortie (avec
    // confirmation s'il y a une saisie, BUG-112). Saisie non enregistrée : le retour système passe par la boîte.
    BackHandler(
        enabled = edit.unavailable == null && !state.autoCalculating &&
            (state.step != SessionStep.FORM || state.intervals.listOpen || state.calculating || protectLeave)
    ) { onBack() }
    if (confirmLeave && protectLeave) {
        LeaveSessionDialog(
            editing = edit.editing,
            onLeave = {
                confirmLeave = false
                onExit()
            },
            onStay = { confirmLeave = false }
        )
    }
    // Position de défilement de la saisie gardée au retour du résultat (R14).
    val formScroll = rememberScrollState()
    val calculation = state.calculation
    val triathlonCalculation = state.triathlon?.calculation
    // Ticket 023, CA6 : séance supprimée ⇒ on quitte le parcours.
    LaunchedEffect(edit.deleted) { if (edit.deleted) onDeleted() }
    SessionEditDialogs(
        edit = edit,
        onConfirmReset = viewModel::confirmScheduleReset,
        onDismissReset = viewModel::dismissScheduleReset,
        onConfirmDelete = viewModel::confirmDelete,
        onDismissDelete = viewModel::dismissDelete
    )
    when {
        // Ticket 023 : séance à modifier introuvable, démarrée ou terminée (CA4), ou en cours de lecture.
        edit.unavailable != null -> EditUnavailableContent(edit.unavailable, onBack = onExit)

        edit.loading -> EditLoadingContent(onBack = onExit)

        edit.deleted -> Unit

        // Ticket 022 : séance de l'accueil, météo puis calcul (pas de formulaire affiché entre-temps).
        state.autoCalculating -> CalculatingContent(onBack = onExit)

        // Ticket 018, présentée comme sur l'accueil (ticket 036) : séances planifiées Intervals.icu.
        state.intervals.listOpen -> IntervalsListContent(
            upcoming = upcoming,
            today = viewModel.today,
            // CA2 : une séance déjà enregistrée s'ouvre telle quelle (pas de doublon), une séance terminée sur sa fiche
            // (ticket 045, CA3) ; sinon formulaire pré-rempli.
            onPick = { item ->
                when (val target = item.target()) {
                    is UpcomingTarget.Record -> onOpenRecord(target.sessionId)
                    is UpcomingTarget.Saved -> onOpenSaved(target.sessionId)
                    is UpcomingTarget.Calculate -> viewModel.pickWorkout(item.workout)
                }
            },
            onRetry = viewModel::refreshIntervals,
            onConnect = onConnect,
            onBack = viewModel::closeIntervals
        )

        // Ticket 085-d1 : triathlon (résultat, détail), saisie dans le formulaire commun.
        state.step == SessionStep.RESULT && triathlonCalculation != null -> TriathlonResultContent(
            calculation = triathlonCalculation,
            saveStatus = state.saveStatus,
            saving = state.saving,
            onBack = onBack,
            onDetail = viewModel::showDetail,
            onSave = viewModel::save,
            onEditParameters = viewModel::editParameters,
            startAtMillis = state.calculationStartAtMillis,
            scheduleReset = edit.scheduleReset,
            // Ticket 085-d2 : ravito par segment, une fois le triathlon enregistré.
            onCompose = state.savedSessionId?.let { id -> onCompose?.let { compose -> { compose(id) } } }
        )

        state.step == SessionStep.DETAIL && triathlonCalculation != null ->
            TriathlonDetailContent(triathlonCalculation, onBack = onBack)

        state.triathlon == null && state.step == SessionStep.RESULT && calculation != null -> ResultContent(
            calculation = calculation,
            saveStatus = state.saveStatus,
            saving = state.saving,
            onBack = onBack,
            onDetail = viewModel::showDetail,
            onSave = viewModel::save,
            onCompose = state.savedRecord?.id?.let { id -> onCompose?.let { compose -> { compose(id) } } },
            // Ticket 022 : bandeaux « Depuis Intervals.icu » et météo, « Modifier les paramètres ».
            source = state.form?.let { form ->
                ResultSource.of(form, state.calculationStartAtMillis)
            },
            onEditParameters = viewModel::editParameters,
            scheduleReset = edit.scheduleReset,
            // Ticket 100 : « Aujourd'hui » / « Demain » du départ, selon l'horloge commune.
            today = viewModel.today
        )

        state.triathlon == null && state.step == SessionStep.DETAIL && calculation != null ->
            DetailContent(calculation, onBack = onBack)

        else -> SessionFormContent(
            state = state,
            onEdit = viewModel::edit,
            onSport = viewModel::selectSport,
            onCalculate = viewModel::calculate,
            onBack = onBack,
            scrollState = formScroll,
            weatherActions = WeatherActions(
                attributionUrl = viewModel.weatherAttributionUrl,
                onFetch = viewModel::fetchWeather,
                onPermissionDenied = viewModel::onLocationPermissionDenied,
                onDismiss = viewModel::dismissWeatherMessage
            ),
            intervalsActions = IntervalsActions(
                onOpen = viewModel::openIntervals,
                onUseFtp = viewModel::useIntervalsFtp
            ),
            // Ticket 023, CA6 : séance enregistrée ⇒ « Supprimer la séance » (avec confirmation).
            onDelete = viewModel::requestDelete.takeIf { state.savedSessionId != null && !state.saving },
            triathlonActions = TriathlonActions(
                onSelect = { viewModel.selectTriathlon() },
                onFormat = viewModel::chooseTriathlonFormat,
                onToggle = viewModel::toggleTriathlonLeg,
                onLeg = viewModel::editTriathlonLeg,
                onTransition = viewModel::setTriathlonTransition,
                onConfirmReplace = viewModel::confirmTriathlonReplace,
                onDismissReplace = viewModel::dismissTriathlonReplace
            )
        )
    }
}

/**
 * Boîte de BUG-112 : deux choix de même poids (boutons texte), « Quitter » n'est pas mis en avant. « Annuler » ferme la
 * boîte et laisse l'écran tel quel (saisie, étape, défilement).
 */
@Composable
private fun LeaveSessionDialog(editing: Boolean, onLeave: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = {
            Text(stringResource(if (editing) R.string.session_leave_edit_title else R.string.session_leave_new_title))
        },
        text = {
            Text(stringResource(if (editing) R.string.session_leave_edit_text else R.string.session_leave_new_text))
        },
        confirmButton = {
            DialogButtons(
                confirmText = stringResource(R.string.session_leave_quit),
                onConfirm = onLeave,
                dismissText = stringResource(R.string.session_leave_stay),
                onDismiss = onStay
            )
        }
    )
}

// ---------------------------------------------------------------------------------------------------------
// Saisie
// ---------------------------------------------------------------------------------------------------------

/** Demandes de focus / défilement de chaque champ (BUG-016). */
private class FieldTargets {
    val focus: Map<SessionField, FocusRequester> = SessionField.entries.associateWith { FocusRequester() }
    val errorCard = BringIntoViewRequester()
}

/** Choix du jour de départ : aujourd'hui, demain, ou la date précise d'une séance Intervals.icu (ticket 018). */
private enum class DayChoice { TODAY, TOMORROW, DATE }

/**
 * Formulaire de J (ticket 075, spécifications §3.3) : raccourci Intervals.icu en première ligne, sport, jour et mode
 * d'intensité en choix groupés, champs du kit (erreur = contour + icône + phrase sous le champ), météo en bloc
 * connecté, « Calculer » en bouton géant flottant. Modification (ticket 023) : même formulaire pré-rempli, paire
 * « Supprimer la séance » (`Danger`) + « Recalculer ».
 */
@Composable
fun SessionFormContent(
    state: NewSessionUiState,
    onEdit: ((SessionForm) -> SessionForm) -> Unit,
    onSport: (Sport) -> Unit,
    onCalculate: () -> Unit,
    onBack: () -> Unit,
    scrollState: ScrollState = rememberScrollState(),
    weatherActions: WeatherActions = WeatherActions(),
    intervalsActions: IntervalsActions = IntervalsActions(),
    onDelete: (() -> Unit)? = null,
    triathlonActions: TriathlonActions = TriathlonActions()
) {
    val targets = remember { FieldTargets() }
    // Ticket 085-d1 : format demandé sur une saisie modifiée, confirmation avant de la remplacer.
    state.triathlon?.replaceTarget?.let { TriathlonReplaceDialog(it, triathlonActions) }
    // BUG-054 : écran bloqué pendant le calcul (champs, choix, météo, Intervals.icu, suppression) ; le retour reste.
    val enabled = !state.calculating
    // « Calculer » refusé : défiler jusqu'au premier champ en erreur et lui donner le focus ; à défaut (erreur
    // sans champ, ex. FTP du profil), jusqu'au bloc « À corriger » (BUG-016).
    LaunchedEffect(state.errorFocusRequest) {
        if (state.errorFocusRequest == 0) return@LaunchedEffect
        val field = state.firstErrorField
        if (field != null) {
            runCatching { targets.focus.getValue(field).requestFocus() }
        } else {
            runSuspendCatching { targets.errorCard.bringIntoView() }
        }
    }
    SubScreen(
        titleRes = if (state.edit.editing) R.string.session_edit_title else R.string.session_title,
        onBack = onBack,
        scrollState = scrollState,
        floatingAction = {
            FormAction(
                editing = state.edit.editing,
                ready = state.form != null,
                busy = state.calculating,
                onCalculate = onCalculate,
                onDelete = onDelete
            )
        }
    ) {
        val form = state.form ?: return@SubScreen
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier.padding(top = FuelDimens.gridUnit, bottom = FuelDimens.blockGap)
        ) {
            FormFields(
                state,
                form,
                targets,
                enabled,
                onEdit,
                onSport,
                weatherActions,
                intervalsActions,
                triathlonActions
            )
        }
    }
}

/** Erreurs à afficher : format (champ obligatoire, illisible) d'abord, puis bornes du moteur, sous le champ. */
private class FieldErrors(private val state: NewSessionUiState, form: SessionForm) {
    private val issues = if (state.showErrors) form.fieldIssues() else emptyMap()

    fun has(field: SessionField): Boolean =
        issues.containsKey(field) || SessionFormLayout.fieldError(state.engineErrors, field) != null

    @Composable
    fun of(field: SessionField): String? {
        val issue = when (issues[field]) {
            FieldIssue.REQUIRED -> R.string.field_required

            FieldIssue.INVALID ->
                if (field == SessionField.START_TIME) R.string.field_time_invalid else R.string.field_invalid

            null -> null
        }
        if (issue != null) return stringResource(issue)
        return SessionFormLayout.fieldError(state.engineErrors, field)?.text(LocalResources.current)
    }
}

@Composable
private fun FormFields(
    state: NewSessionUiState,
    form: SessionForm,
    targets: FieldTargets,
    enabled: Boolean,
    onEdit: ((SessionForm) -> SessionForm) -> Unit,
    onSport: (Sport) -> Unit,
    weatherActions: WeatherActions,
    intervalsActions: IntervalsActions,
    triathlonActions: TriathlonActions
) {
    val errors = FieldErrors(state, form)
    // Ticket 085-d1 : triathlon, format et enchaînement à la place du sport, de la durée et de l'intensité.
    val tri = state.triathlon

    @Composable
    fun field(
        field: SessionField,
        value: String,
        onValueChange: (String) -> Unit,
        @StringRes labelRes: Int,
        modifier: Modifier = Modifier,
        keyboardType: KeyboardType = KeyboardType.Decimal,
        imeAction: ImeAction = ImeAction.Next,
        help: String? = null,
        @StringRes unitRes: Int? = null
    ) = FormField(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(labelRes),
        error = errors.of(field),
        help = help,
        unit = unitRes?.let { stringResource(it) },
        enabled = enabled,
        keyboardType = keyboardType,
        imeAction = imeAction,
        modifier = modifier.focusRequester(targets.focus.getValue(field))
    )

    // Choisir une autre séance Intervals.icu remplacerait la séance modifiée : pas proposé en modification (023).
    if (!state.edit.editing && tri == null) {
        IntervalsFormSection(state.intervals, state.profile, intervalsActions, enabled)
    }

    // Ticket 085-d4 : le groupe Sport porte la tuile « Triathlon » ; le format suit pour un triathlon.
    SportSection(state, form, enabled, onEdit, onSport, triathlonActions.onSelect)
    if (tri != null) TriathlonFormatSection(tri, enabled, triathlonActions)

    SectionHeader(stringResource(R.string.session_start))
    val date = form.startDate
    ChoiceGroup(
        options = buildList {
            add(ChoiceOption(DayChoice.TODAY, stringResource(R.string.session_today), enabled = enabled))
            add(ChoiceOption(DayChoice.TOMORROW, stringResource(R.string.session_tomorrow), enabled = enabled))
            // Date précise d'une séance Intervals.icu au-delà de demain (ticket 018).
            if (date != null) add(ChoiceOption(DayChoice.DATE, SessionFormat.day(date), enabled = enabled))
        },
        selected = when {
            date != null -> DayChoice.DATE
            form.startDay == StartDay.TODAY -> DayChoice.TODAY
            else -> DayChoice.TOMORROW
        },
        onSelect = { choice ->
            when (choice) {
                DayChoice.TODAY -> onEdit { it.copy(startDay = StartDay.TODAY, startDateIso = null) }
                DayChoice.TOMORROW -> onEdit { it.copy(startDay = StartDay.TOMORROW, startDateIso = null) }
                DayChoice.DATE -> Unit
            }
        }
    )
    field(
        SessionField.START_TIME,
        form.startTimeText,
        { text -> onEdit { it.copy(startTimeText = text) } },
        R.string.session_start_time,
        modifier = Modifier.fillMaxWidth(),
        keyboardType = KeyboardType.Text,
        // Séance Intervals.icu sans heure : départ par défaut affiché (BUG-033 CA1).
        help = stringResource(
            if (form.startTimeAsked) R.string.session_start_time_asked else R.string.session_start_time_defaulted
        ).takeIf { form.startTimeDefaulted }
    )

    if (tri != null) {
        if (tri.form.formatChosen) TriathlonChainSection(state, tri, enabled, triathlonActions)
    } else {
        SingleSessionFields(state, form, errors, enabled, onEdit) {
                f,
                value,
                change,
                label,
                modifier,
                keyboard,
                ime,
                help,
                unit
            ->
            field(f, value, change, label, modifier, keyboard, ime, help, unit)
        }
    }

    if (form.usesAirWeather) {
        // Ticket 085-d1 : triathlon, météo saisie une fois pour toute la séance.
        SectionHeader(stringResource(if (tri != null) R.string.session_tri_weather else R.string.session_weather))
        WeatherBlock(
            weather = state.weather,
            fetchAvailable = state.weatherAvailable,
            actions = weatherActions,
            enabled = enabled,
            fields = {
                FieldPair(
                    first = { modifier ->
                        field(
                            SessionField.TEMPERATURE,
                            form.temperatureText,
                            { text -> onEdit { it.withManualTemperature(text) } },
                            R.string.session_temperature,
                            modifier = modifier,
                            keyboardType = KeyboardType.Text
                        )
                    },
                    second = { modifier ->
                        field(
                            SessionField.HUMIDITY,
                            form.humidityText,
                            { text -> onEdit { it.withManualHumidity(text) } },
                            R.string.session_humidity,
                            modifier = modifier,
                            imeAction = ImeAction.Done
                        )
                    }
                )
            },
            source = {
                val hydration = EngineParameters.DEFAULT.hydration
                when {
                    // Valeurs venues du service : attribution ; départ modifié depuis ⇒ plus « AUTO » (BUG-019).
                    form.weatherFromForecast && form.weatherSource != WeatherSource.NONE -> WeatherAttribution(
                        weatherActions.attributionUrl,
                        outdated = form.forecastOutdated,
                        durationOnly = form.forecastDurationOnlyChanged,
                        window = form.forecastWindow
                    )

                    // Source de la météo toujours indiquée (BUG-033 CA3).
                    form.weatherSource == WeatherSource.MANUAL ->
                        HelpText(stringResource(R.string.weather_source_manual))

                    else -> HelpText(
                        stringResource(
                            R.string.session_weather_help,
                            SessionFormat.number(hydration.defaultTemperatureCelsius, 1),
                            SessionFormat.number(hydration.defaultRelativeHumidityPercent)
                        )
                    )
                }
            }
        )
    } else {
        // Sport d'eau (ticket 084-e) : ni météo de l'air ni position, réglage facultatif de l'eau.
        WaterConditionsSection(form, enabled, errors.has(SessionField.WATER_TEMPERATURE), onEdit) { modifier ->
            field(
                SessionField.WATER_TEMPERATURE,
                form.waterTemperatureText,
                { text -> onEdit { it.copy(waterTemperatureText = text) } },
                R.string.session_water_temperature,
                modifier = modifier,
                imeAction = ImeAction.Done,
                help = waterTemperatureHelp(),
                unitRes = R.string.session_water_temperature_unit
            )
        }
    }

    if (tri != null) TriathlonProfileLine(state)

    // Erreurs sans champ affiché (ex. FTP du profil) : bloc « À corriger », annoncé à son apparition (BUG-016).
    // Triathlon (ticket 085-d1) : erreur d'un segment préfixée du segment, erreur commune une seule fois.
    val resources = LocalResources.current
    val banner = if (tri != null) {
        TriathlonFormLayout.bannerErrors(tri.form, tri.errors).map { (leg, error) ->
            leg?.let {
                resources.getString(
                    R.string.session_tri_error_prefix,
                    resources.getString(it.titleRes()),
                    error.text(resources)
                )
            }
                ?: error.text(resources)
        }
    } else {
        SessionFormLayout.bannerErrors(state.engineErrors, form).map { it.text(resources) }
    }
    if (banner.isNotEmpty()) {
        InfoBlock(
            variant = InfoBlockVariant.Safety,
            title = stringResource(R.string.session_errors_title),
            text = banner.joinToString("\n"),
            modifier = Modifier
                .bringIntoViewRequester(targets.errorCard)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

/** Choix du groupe Sport : un sport simple, ou la tuile « Triathlon » (ticket 085-d4). */
private sealed interface SportTile {
    data class Single(val sport: Sport) : SportTile

    data object Triathlon : SportTile
}

/**
 * Sport (4 tuiles inchangées, puis « Triathlon » en pleine largeur, ticket 085-d4, maquette 085-triathlon § 1.1) et lieu
 * de nage d'une séance simple. On ne passe jamais d'une forme à l'autre en modification ni une fois la séance
 * enregistrée (mêmes règles que [TriathlonController.enter] et [TriathlonController.leave]) : les tuiles de l'autre
 * forme sont désactivées, avec une aide sous le groupe.
 */
@Composable
private fun SportSection(
    state: NewSessionUiState,
    form: SessionForm,
    enabled: Boolean,
    onEdit: ((SessionForm) -> SessionForm) -> Unit,
    onSport: (Sport) -> Unit,
    onTriathlon: () -> Unit
) {
    val tri = state.triathlon
    val lockedToTriathlon = tri != null && (state.edit.editing || tri.savedRecord != null)
    val lockedToSingle = tri == null && (state.edit.editing || state.savedRecord != null)
    SectionHeader(stringResource(R.string.session_sport))
    ChoiceGroup(
        options = SPORTS.map { sport ->
            ChoiceOption<SportTile>(
                SportTile.Single(sport),
                stringResource(sport.labelRes()),
                icon = sport.iconRes(),
                enabled = enabled && !lockedToTriathlon
            )
        },
        selected = if (tri != null) SportTile.Triathlon else SportTile.Single(form.sport),
        onSelect = { tile ->
            when (tile) {
                is SportTile.Single -> onSport(tile.sport)
                SportTile.Triathlon -> onTriathlon()
            }
        },
        variant = ChoiceGroupVariant.Prominent,
        // Maquette 084-a § 1 : 4 tuiles sur une rangée (« Course à pied » sur 2 lignes), 2 rangées de 2 à 200 %.
        layout = ChoiceGroupLayout.Tiles,
        wide = ChoiceOption(
            SportTile.Triathlon,
            stringResource(R.string.sport_triathlon),
            icon = R.drawable.ic_sport_triathlon,
            enabled = enabled && !lockedToSingle
        ),
        wideSubtitle = stringResource(R.string.session_triathlon_subtitle)
    )
    when {
        lockedToTriathlon -> HelpText(stringResource(R.string.session_triathlon_locked_to_single))
        lockedToSingle -> HelpText(stringResource(R.string.session_triathlon_locked_to_multi))
    }

    // Sport d'eau (ticket 084-e) : lieu de nage et ravitaillement prévu ; aucun pour un triathlon.
    if (tri == null) WaterVenueSection(form, enabled, onEdit)
}

/** Durée, parcours et intensité d'une séance simple (inchangés ; un triathlon a ses segments, ticket 085-d1). */
@Composable
private fun SingleSessionFields(
    state: NewSessionUiState,
    form: SessionForm,
    errors: FieldErrors,
    enabled: Boolean,
    onEdit: ((SessionForm) -> SessionForm) -> Unit,
    render: @Composable (
        SessionField,
        String,
        (String) -> Unit,
        Int,
        Modifier,
        KeyboardType,
        ImeAction,
        String?,
        Int?
    ) -> Unit
) {
    @Composable
    fun field(
        f: SessionField,
        value: String,
        onValueChange: (String) -> Unit,
        @StringRes labelRes: Int,
        modifier: Modifier = Modifier,
        keyboardType: KeyboardType = KeyboardType.Decimal,
        imeAction: ImeAction = ImeAction.Next,
        help: String? = null,
        @StringRes unitRes: Int? = null
    ) = render(f, value, onValueChange, labelRes, modifier, keyboardType, imeAction, help, unitRes)

    SectionHeader(stringResource(R.string.session_duration))
    FieldPair(
        first = { modifier ->
            field(
                SessionField.DURATION,
                form.durationHoursText,
                { text -> onEdit { it.copy(durationHoursText = text) } },
                R.string.session_duration_hours,
                modifier = modifier,
                keyboardType = KeyboardType.Number,
                unitRes = R.string.session_form_unit_hours
            )
        },
        second = { modifier ->
            // La phrase d'erreur de la durée est sous « Heures » ; « Minutes » reçoit le contour (même donnée).
            FormField(
                value = form.durationMinutesText,
                onValueChange = { text -> onEdit { it.copy(durationMinutesText = text) } },
                label = stringResource(R.string.session_duration_minutes),
                unit = stringResource(R.string.session_form_unit_minutes),
                errorOutline = errors.has(SessionField.DURATION),
                enabled = enabled,
                keyboardType = KeyboardType.Number,
                modifier = modifier
            )
        }
    )
    if (form.sport.supportsCourseEstimate) {
        HelpText(stringResource(R.string.session_duration_trail_help))
        SectionHeader(stringResource(R.string.session_course))
        FieldPair(
            first = { modifier ->
                field(
                    SessionField.DISTANCE,
                    form.distanceText,
                    { text -> onEdit { it.copy(distanceText = text) } },
                    R.string.session_distance,
                    modifier = modifier
                )
            },
            second = { modifier ->
                field(
                    SessionField.ELEVATION,
                    form.elevationText,
                    { text -> onEdit { it.copy(elevationText = text) } },
                    R.string.session_elevation,
                    modifier = modifier,
                    help = stringResource(R.string.session_elevation_needs_distance).takeIf { form.elevationIgnored }
                )
            }
        )
    }

    IntensitySection(state, form, onEdit, enabled) { f, value, change, label, help ->
        field(f, value, change, label, modifier = Modifier.fillMaxWidth(), help = help)
    }
}

@Composable
internal fun IntensitySection(
    state: NewSessionUiState,
    form: SessionForm,
    onEdit: ((SessionForm) -> SessionForm) -> Unit,
    enabled: Boolean,
    field: @Composable (SessionField, String, (String) -> Unit, Int, String?) -> Unit
) {
    SectionHeader(stringResource(R.string.session_intensity))
    val modes = SessionForm.availableModes(form.sport, state.hasFtp)
    ChoiceGroup(
        options = modes.map { mode -> ChoiceOption(mode, stringResource(mode.labelRes()), enabled = enabled) },
        selected = form.intensityMode,
        onSelect = { mode -> onEdit { it.copy(intensityMode = mode) } }
    )
    if (form.sport.supportsPower && !state.hasFtp) HelpText(stringResource(R.string.session_no_ftp_hint))
    // Aide sous le champ de puissance : « FTP du profil : 210 W » (spécifications §3.3).
    val ftpHelp = state.profile.ftpW?.let { stringResource(R.string.session_ftp_used, it) }
    when (form.intensityMode) {
        IntensityMode.IF -> {
            field(
                SessionField.INTENSITY_FACTOR,
                form.intensityFactorText,
                { text -> onEdit { it.copy(intensityFactorText = text) } },
                R.string.session_if,
                ftpHelp
            )
            field(
                SessionField.VARIABILITY_INDEX,
                form.variabilityIndexText,
                { text -> onEdit { it.copy(variabilityIndexText = text) } },
                R.string.session_vi,
                null
            )
        }

        IntensityMode.POWER_VI -> {
            field(
                SessionField.AVERAGE_POWER,
                form.averagePowerText,
                { text -> onEdit { it.copy(averagePowerText = text) } },
                R.string.session_average_power,
                ftpHelp
            )
            field(
                SessionField.VARIABILITY_INDEX,
                form.variabilityIndexText,
                { text -> onEdit { it.copy(variabilityIndexText = text) } },
                R.string.session_vi,
                null
            )
        }

        IntensityMode.RPE -> {
            val label = stringResource(R.string.session_rpe_value, form.rpe)
            Text(label, style = MaterialTheme.typography.titleSmall)
            Slider(
                value = form.rpe.toFloat(),
                onValueChange = { value -> onEdit { it.copy(rpe = value.roundToInt().coerceIn(1, 10)) } },
                valueRange = 1f..10f,
                steps = 8,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = FuelDimens.minTouchTarget)
                    .semantics { stateDescription = label }
            )
        }

        IntensityMode.LEVEL -> {
            ChoiceGroup(
                options = IntensityLevel.entries.map { level ->
                    ChoiceOption(level, stringResource(level.textRes().first), enabled = enabled)
                },
                selected = form.level,
                onSelect = { level -> onEdit { it.copy(level = level) } }
            )
            HelpText(stringResource(form.level.textRes().second))
        }
    }
}

/** Deux champs côte à côte (largeurs égales) ; empilés au-delà de 130 % de police (CA4), aucun libellé coupé. */
@Composable
internal fun FieldPair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (SessionFormLayout.stacksFields(LocalDensity.current.fontScale)) {
        Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap), verticalAlignment = Alignment.Top) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

/** Texte d'aide d'une section (couleur secondaire). */
@Composable
internal fun HelpText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant,
        modifier = modifier
    )
}

@StringRes
internal fun IntensityMode.labelRes(): Int = when (this) {
    IntensityMode.IF -> R.string.session_mode_if
    IntensityMode.POWER_VI -> R.string.session_mode_power
    IntensityMode.RPE -> R.string.session_mode_rpe
    IntensityMode.LEVEL -> R.string.session_mode_level
}

internal fun IntensityLevel.textRes(): Pair<Int, Int> = when (this) {
    IntensityLevel.VERY_EASY -> R.string.level_very_easy to R.string.level_very_easy_help
    IntensityLevel.EASY -> R.string.level_easy to R.string.level_easy_help
    IntensityLevel.TEMPO -> R.string.level_tempo to R.string.level_tempo_help
    IntensityLevel.THRESHOLD -> R.string.level_threshold to R.string.level_threshold_help
    IntensityLevel.RACE -> R.string.level_race to R.string.level_race_help
}

/** Champ numérique du kit : « Suivant » passe au champ d'après, « OK » ferme le clavier. */
@Composable
internal fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    error: String? = null,
    help: String? = null,
    errorOutline: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Number,
    imeAction: ImeAction = ImeAction.Next
) {
    val focusManager = LocalFocusManager.current
    FuelNumberField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        unit = unit,
        supportingText = help,
        error = error,
        errorOutline = errorOutline,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier
    )
}

/**
 * Action flottante. Nouvelle séance : « Calculer » en bouton géant. Séance enregistrée : paire « Supprimer la séance »
 * (`Danger`) + « Recalculer » (« Calculer » pour une séance tout juste enregistrée depuis ce parcours). [busy]
 * (BUG-054) : indicateur de chargement à la place du libellé, même taille, inactif, lu « Calcul en cours ».
 */
@Composable
private fun FormAction(
    editing: Boolean,
    ready: Boolean,
    busy: Boolean,
    onCalculate: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val busyLabel = stringResource(R.string.session_calculating)
    val label = when {
        busy -> busyLabel
        editing -> stringResource(R.string.session_recalculate)
        else -> stringResource(R.string.session_calculate)
    }
    if (onDelete == null) {
        FuelButton(
            text = label,
            onClick = onCalculate,
            enabled = ready,
            loading = busy,
            size = FuelButtonSize.Giant,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (busy) Modifier.semantics { contentDescription = busyLabel } else Modifier)
        )
    } else {
        ActionPair(
            primaryText = label,
            onPrimary = onCalculate,
            primaryEnabled = ready,
            primaryLoading = busy,
            primaryDescription = busyLabel.takeIf { busy },
            secondaryText = stringResource(R.string.session_delete),
            onSecondary = onDelete,
            secondary = ActionPairSecondary.Danger,
            secondaryEnabled = !busy
        )
    }
}

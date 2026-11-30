package app.fuel.feature.session

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.engine.CalcStep
import app.fuel.engine.EngineParameters
import app.fuel.engine.IntensityLevel
import app.fuel.engine.SweatProfile
import app.fuel.feature.home.UpcomingTarget
import app.fuel.feature.home.target
import app.fuel.feature.profile.ChoiceRow
import app.fuel.feature.profile.SPORTS
import app.fuel.feature.profile.SectionTitle
import app.fuel.feature.profile.labelRes
import app.fuel.ui.components.SubScreen
import kotlin.math.roundToInt

/**
 * Parcours « Nouvelle séance » relié à son ViewModel ; [onExit] quitte le parcours. [onCompose] (ticket 013) :
 * une fois la séance enregistrée, le bouton du résultat devient « Composer le ravito » (identifiant de la séance).
 * Liste Intervals.icu (ticket 036) : [onOpenSaved] ouvre une séance déjà enregistrée, [onOpenRecord] la fiche d'une
 * séance terminée (ticket 045), [onConnect] Réglages › Intervals.icu (« Connecter Intervals.icu », « Vérifier la clé »).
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
    val onBack = { if (!viewModel.back()) onExit() }
    // Pendant le calcul (BUG-054), le retour système passe aussi par le ViewModel : calcul annulé, puis sortie.
    BackHandler(
        enabled = edit.unavailable == null &&
            (state.step != SessionStep.FORM || state.intervals.listOpen || state.calculating)
    ) { onBack() }
    // Position de défilement de la saisie gardée au retour du résultat (R14).
    val formScroll = rememberScrollState()
    val calculation = state.calculation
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

        state.step == SessionStep.RESULT && calculation != null -> ResultContent(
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
            scheduleReset = edit.scheduleReset
        )

        state.step == SessionStep.DETAIL && calculation != null -> DetailContent(calculation, onBack = onBack)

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
            onDelete = viewModel::requestDelete.takeIf { state.savedRecord != null && !state.saving }
        )
    }
}

// ---------------------------------------------------------------------------------------------------------
// Saisie
// ---------------------------------------------------------------------------------------------------------

/** Demandes de focus / défilement de chaque champ (BUG-016). */
private class FieldTargets {
    val focus: Map<SessionField, FocusRequester> = SessionField.entries.associateWith { FocusRequester() }
    val errorCard = BringIntoViewRequester()
}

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
    onDelete: (() -> Unit)? = null
) {
    val targets = remember { FieldTargets() }
    // BUG-054 : écran bloqué pendant le calcul (champs, choix, météo, Intervals.icu, suppression) ; le retour reste.
    val enabled = !state.calculating
    // « Calculer » refusé : défiler jusqu'au premier champ en erreur et lui donner le focus ; à défaut (erreur
    // sans champ, ex. FTP du profil), jusqu'à la carte « À corriger » (BUG-016).
    LaunchedEffect(state.errorFocusRequest) {
        if (state.errorFocusRequest == 0) return@LaunchedEffect
        val field = state.firstErrorField
        if (field != null) {
            runCatching { targets.focus.getValue(field).requestFocus() }
        } else {
            targets.errorCard.bringIntoView()
        }
    }
    SubScreen(
        titleRes = if (state.edit.editing) R.string.session_edit_title else R.string.session_title,
        onBack = onBack,
        scrollState = scrollState,
        bottomBar = {
            BottomAction(
                R.string.session_calculate,
                enabled = state.form != null,
                onClick = onCalculate,
                busy = state.calculating
            )
        }
    ) {
        val form = state.form ?: return@SubScreen
        val issues = if (state.showErrors) form.fieldIssues() else emptyMap()
        val engineFields = state.engineErrors.mapNotNull { SessionForm.fieldOf(it) }.toSet()
        fun issueOf(field: SessionField): Int? = when {
            issues[field] == FieldIssue.REQUIRED -> R.string.field_required

            issues[field] == FieldIssue.INVALID ->
                if (field == SessionField.START_TIME) R.string.field_time_invalid else R.string.field_invalid

            else -> null
        }

        @Composable
        fun field(
            field: SessionField,
            value: String,
            onValueChange: (String) -> Unit,
            @StringRes labelRes: Int,
            modifier: Modifier = Modifier,
            keyboardType: KeyboardType = KeyboardType.Decimal,
            imeAction: ImeAction = ImeAction.Next,
            @StringRes helpRes: Int? = null
        ) = SessionTextField(
            value = value,
            onValueChange = onValueChange,
            labelRes = labelRes,
            errorRes = issueOf(field),
            helpRes = helpRes,
            highlight = field in engineFields,
            enabled = enabled,
            keyboardType = keyboardType,
            imeAction = imeAction,
            modifier = modifier.focusRequester(targets.focus.getValue(field))
        )

        // Choisir une autre séance Intervals.icu remplacerait la séance modifiée : pas proposé en modification (023).
        if (!state.edit.editing) IntervalsFormSection(state.intervals, state.profile, intervalsActions, enabled)

        SectionTitle(R.string.session_sport)
        Column(Modifier.selectableGroup()) {
            SPORTS.forEach { sport ->
                ChoiceRow(
                    stringResource(sport.labelRes()),
                    selected = form.sport == sport,
                    onClick = { onSport(sport) },
                    enabled = enabled
                )
            }
        }

        SectionTitle(R.string.session_start)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StartDay.entries.forEach { day ->
                FilterChip(
                    selected = form.startDate == null && form.startDay == day,
                    onClick = { onEdit { it.copy(startDay = day, startDateIso = null) } },
                    enabled = enabled,
                    label = {
                        Text(
                            stringResource(
                                if (day ==
                                    StartDay.TODAY
                                ) {
                                    R.string.session_today
                                } else {
                                    R.string.session_tomorrow
                                }
                            )
                        )
                    }
                )
            }
            // Date précise d'une séance Intervals.icu au-delà de demain (ticket 018).
            form.startDate?.let { date ->
                FilterChip(selected = true, onClick = {}, enabled = enabled, label = { Text(SessionFormat.day(date)) })
            }
        }
        field(
            SessionField.START_TIME,
            form.startTimeText,
            { text -> onEdit { it.copy(startTimeText = text) } },
            R.string.session_start_time,
            keyboardType = KeyboardType.Text,
            // Séance Intervals.icu sans heure : départ par défaut affiché (BUG-033 CA1).
            helpRes = R.string.session_start_time_defaulted.takeIf { form.startTimeDefaulted }
        )

        SectionTitle(R.string.session_duration)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            field(
                SessionField.DURATION,
                form.durationHoursText,
                { text -> onEdit { it.copy(durationHoursText = text) } },
                R.string.session_duration_hours,
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number
            )
            SessionTextField(
                value = form.durationMinutesText,
                onValueChange = { text -> onEdit { it.copy(durationMinutesText = text) } },
                labelRes = R.string.session_duration_minutes,
                highlight = SessionField.DURATION in engineFields || issues.containsKey(SessionField.DURATION),
                enabled = enabled,
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f)
            )
        }
        if (form.sport == Sport.TRAIL) {
            Text(stringResource(R.string.session_duration_trail_help), style = MaterialTheme.typography.bodyMedium)
            SectionTitle(R.string.session_course)
            field(
                SessionField.DISTANCE,
                form.distanceText,
                { text -> onEdit { it.copy(distanceText = text) } },
                R.string.session_distance
            )
            field(
                SessionField.ELEVATION,
                form.elevationText,
                { text -> onEdit { it.copy(elevationText = text) } },
                R.string.session_elevation,
                helpRes = R.string.session_elevation_needs_distance.takeIf { form.elevationIgnored }
            )
        }

        IntensitySection(state, form, onEdit, enabled) { f, value, change, label ->
            field(f, value, change, label)
        }

        SectionTitle(R.string.session_weather)
        val hydration = EngineParameters.DEFAULT.hydration
        Text(
            stringResource(
                R.string.session_weather_help,
                SessionFormat.number(hydration.defaultTemperatureCelsius, 1),
                SessionFormat.number(hydration.defaultRelativeHumidityPercent)
            ),
            style = MaterialTheme.typography.bodyMedium
        )
        if (state.weatherAvailable) WeatherFetchSection(state.weather, weatherActions, enabled)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            field(
                SessionField.TEMPERATURE,
                form.temperatureText,
                { text -> onEdit { it.withManualTemperature(text) } },
                R.string.session_temperature,
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Text
            )
            field(
                SessionField.HUMIDITY,
                form.humidityText,
                { text -> onEdit { it.withManualHumidity(text) } },
                R.string.session_humidity,
                modifier = Modifier.weight(1f),
                imeAction = ImeAction.Done
            )
        }
        // Valeurs venues du service : attribution ; départ modifié depuis ⇒ plus « AUTO », message (BUG-019).
        if (form.weatherFromForecast && form.weatherSource != WeatherSource.NONE) {
            WeatherAttribution(
                weatherActions.attributionUrl,
                outdated = form.forecastOutdated,
                durationOnly = form.forecastDurationOnlyChanged,
                window = form.forecastWindow
            )
        } else if (form.weatherSource == WeatherSource.MANUAL) {
            // Source de la météo toujours indiquée (BUG-033 CA3).
            Text(stringResource(R.string.weather_source_manual), style = MaterialTheme.typography.bodyMedium)
        }

        if (state.engineErrors.isNotEmpty()) {
            val resources = LocalResources.current
            MessageCard(
                titleRes = R.string.session_errors_title,
                messages = state.engineErrors.map { it.text(resources) },
                error = true,
                modifier = Modifier
                    .bringIntoViewRequester(targets.errorCard)
                    // Annoncée par TalkBack quand elle apparaît (BUG-016).
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        onDelete?.let { DeleteSessionButton(it, enabled) }
        Column(Modifier.padding(bottom = 16.dp)) {}
    }
}

@Composable
private fun IntensitySection(
    state: NewSessionUiState,
    form: SessionForm,
    onEdit: ((SessionForm) -> SessionForm) -> Unit,
    enabled: Boolean,
    field: @Composable (SessionField, String, (String) -> Unit, Int) -> Unit
) {
    SectionTitle(R.string.session_intensity)
    val modes = SessionForm.availableModes(form.sport, state.hasFtp)
    Column(Modifier.selectableGroup()) {
        modes.forEach { mode ->
            ChoiceRow(
                label = stringResource(mode.labelRes()),
                selected = form.intensityMode == mode,
                onClick = { onEdit { it.copy(intensityMode = mode) } },
                enabled = enabled
            )
        }
    }
    if (form.sport == Sport.CYCLING && !state.hasFtp) {
        Text(stringResource(R.string.session_no_ftp_hint), style = MaterialTheme.typography.bodyMedium)
    }
    val ftp = state.profile.ftpW
    when (form.intensityMode) {
        IntensityMode.IF, IntensityMode.POWER_VI -> {
            if (ftp !=
                null
            ) {
                Text(stringResource(R.string.session_ftp_used, ftp), style = MaterialTheme.typography.bodyMedium)
            }
            if (form.intensityMode == IntensityMode.IF) {
                field(
                    SessionField.INTENSITY_FACTOR,
                    form.intensityFactorText,
                    { text -> onEdit { it.copy(intensityFactorText = text) } },
                    R.string.session_if
                )
            } else {
                field(
                    SessionField.AVERAGE_POWER,
                    form.averagePowerText,
                    { text -> onEdit { it.copy(averagePowerText = text) } },
                    R.string.session_average_power
                )
            }
            field(
                SessionField.VARIABILITY_INDEX,
                form.variabilityIndexText,
                { text -> onEdit { it.copy(variabilityIndexText = text) } },
                R.string.session_vi
            )
        }

        IntensityMode.RPE -> {
            val label = stringResource(R.string.session_rpe_value, form.rpe)
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            Slider(
                value = form.rpe.toFloat(),
                onValueChange = { value -> onEdit { it.copy(rpe = value.roundToInt().coerceIn(1, 10)) } },
                valueRange = 1f..10f,
                steps = 8,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { stateDescription = label }
            )
        }

        IntensityMode.LEVEL -> Column(Modifier.selectableGroup()) {
            IntensityLevel.entries.forEach { level ->
                val (labelRes, helpRes) = level.textRes()
                ChoiceRow(
                    label = stringResource(labelRes),
                    supporting = stringResource(helpRes),
                    selected = form.level == level,
                    onClick = { onEdit { it.copy(level = level) } },
                    enabled = enabled
                )
            }
        }
    }
}

@StringRes
private fun IntensityMode.labelRes(): Int = when (this) {
    IntensityMode.IF -> R.string.session_mode_if
    IntensityMode.POWER_VI -> R.string.session_mode_power
    IntensityMode.RPE -> R.string.session_mode_rpe
    IntensityMode.LEVEL -> R.string.session_mode_level
}

private fun IntensityLevel.textRes(): Pair<Int, Int> = when (this) {
    IntensityLevel.VERY_EASY -> R.string.level_very_easy to R.string.level_very_easy_help
    IntensityLevel.EASY -> R.string.level_easy to R.string.level_easy_help
    IntensityLevel.TEMPO -> R.string.level_tempo to R.string.level_tempo_help
    IntensityLevel.THRESHOLD -> R.string.level_threshold to R.string.level_threshold_help
    IntensityLevel.RACE -> R.string.level_race to R.string.level_race_help
}

@Composable
private fun SessionTextField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes labelRes: Int,
    modifier: Modifier = Modifier,
    @StringRes errorRes: Int? = null,
    @StringRes helpRes: Int? = null,
    highlight: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Number,
    imeAction: ImeAction = ImeAction.Next
) {
    val focusManager = LocalFocusManager.current
    val supporting = errorRes ?: helpRes
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = { Text(stringResource(labelRes)) },
        supportingText = supporting?.let { { Text(stringResource(it)) } },
        isError = errorRes != null || highlight,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    )
}

/**
 * Action principale en bas d'écran. [busy] (BUG-054) : le texte laisse place à un indicateur de chargement, dans le
 * même bouton (même taille), désactivé et libellé « Calcul en cours » ; un second appui est impossible.
 */
@Composable
private fun BottomAction(@StringRes textRes: Int, enabled: Boolean, onClick: () -> Unit, busy: Boolean = false) {
    val busyLabel = stringResource(R.string.session_calculating)
    Surface(tonalElevation = 3.dp) {
        Button(
            onClick = onClick,
            enabled = enabled && !busy,
            modifier = Modifier
                .fillMaxWidth()
                // Au-dessus du clavier (même correction que BUG-005 ; API ≤ 29 : adjustResize, BUG-015).
                .windowInsetsPadding(WindowInsets.ime)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .heightIn(min = 48.dp)
                .then(if (busy) Modifier.semantics { contentDescription = busyLabel } else Modifier)
        ) {
            if (busy) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                    // Anneau toujours visible, même au premier instant de l'animation (lecture en plein soleil).
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                    modifier = Modifier.size(24.dp)
                )
            } else {
                Text(stringResource(textRes))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------
// Résultat
// ---------------------------------------------------------------------------------------------------------

@Composable
fun ResultContent(
    calculation: SessionCalculation,
    saveStatus: SaveStatus,
    saving: Boolean,
    onBack: () -> Unit,
    onDetail: () -> Unit,
    onSave: () -> Unit,
    onCompose: (() -> Unit)? = null,
    source: ResultSource? = null,
    onEditParameters: () -> Unit = {},
    scheduleReset: Boolean = false
) {
    val resources = LocalResources.current
    val carbs = calculation.carbs.values
    val hydration = calculation.hydration
    val params = calculation.parameters
    // Ticket 013 : séance enregistrée à l'identique ⇒ le bouton mène à « Composer le ravito ».
    val compose = onCompose?.takeIf { saveStatus == SaveStatus.SAVED }
    // Ticket 023 : séance enregistrée ⇒ « Modifier la séance » (formulaire pré-rempli, mise à jour sur la même séance).
    val editLabel = if (saveStatus == SaveStatus.SAVED) R.string.session_edit else R.string.result_edit_parameters
    val snackbar = remember { SnackbarHostState() }
    if (source != null) SavedSnackbar(saveStatus, snackbar)
    SubScreen(
        titleRes = R.string.result_title,
        onBack = onBack,
        snackbar = snackbar.takeIf { source != null },
        bottomBar = {
            if (source != null || compose != null) {
                IntervalsResultActions(saveStatus, saving, onSave, compose, onEditParameters, editLabel)
            } else {
                BottomAction(
                    textRes = when (saveStatus) {
                        SaveStatus.NEW -> R.string.result_save
                        SaveStatus.SAVED -> R.string.result_saved
                        SaveStatus.CHANGED -> R.string.result_update
                    },
                    enabled = saveStatus != SaveStatus.SAVED && !saving,
                    onClick = onSave
                )
            }
        }
    ) {
        if (source != null) {
            ResultSourceBanners(source, calculation)
            // Avertissements de sécurité avant les chiffres (maquette 022).
            if (calculation.warnings.isNotEmpty()) {
                MessageCard(
                    R.string.result_warnings,
                    calculation.warnings.map { it.text(resources, params) },
                    error = true
                )
            }
        } else if (compose != null) {
            Text(
                stringResource(R.string.result_saved),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        // Ticket 023, CA3 : besoins modifiés, horaires des prises effacés ⇒ à recalculer.
        if (scheduleReset) {
            MessageCard(
                R.string.home_schedule_outdated,
                listOf(stringResource(R.string.session_schedule_to_recalculate)),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        ValueCard(
            titleRes = R.string.result_carbs,
            main = stringResource(R.string.result_per_hour_g, SessionFormat.number(carbs.targetGramsPerHour)),
            detail = stringResource(
                R.string.result_total_g,
                SessionFormat.number(carbs.totalGrams),
                SessionFormat.duration(resources, calculation.durationMinutes)
            )
        )
        ValueCard(
            titleRes = R.string.result_water,
            main = stringResource(R.string.result_per_hour_ml, SessionFormat.number(hydration.values.waterMlPerHour)),
            detail = stringResource(R.string.result_total_ml, SessionFormat.number(hydration.values.waterTotalMl))
        )
        ValueCard(
            titleRes = R.string.result_sodium,
            main = stringResource(R.string.result_per_hour_mg, SessionFormat.number(hydration.values.sodiumMgPerHour)),
            detail = stringResource(R.string.result_total_mg, SessionFormat.number(hydration.values.sodiumTotalMg))
        )
        // HYD-1 CA3 : conditions retenues, en clair.
        val conditions = hydration.conditions
        Text(
            stringResource(
                R.string.result_conditions,
                SessionFormat.number(conditions.temperatureCelsius, 1),
                SessionFormat.number(conditions.relativeHumidityPercent),
                stringResource(conditions.sweatProfile.lowerLabelRes())
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp)
        )
        if (source == null && calculation.warnings.isNotEmpty()) {
            MessageCard(R.string.result_warnings, calculation.warnings.map { it.text(resources, params) }, error = true)
        }
        val recovery = calculation.carbs.recovery
        MessageCard(
            R.string.result_recovery,
            listOf(
                stringResource(
                    R.string.result_recovery_text,
                    SessionFormat.number(recovery.minCarbGrams),
                    SessionFormat.number(recovery.maxCarbGrams),
                    SessionFormat.number(recovery.withinMinutes)
                )
            )
        )
        MessageCard(R.string.result_assumptions, calculation.assumptions.map { it.text(resources, params) })
        Text(
            stringResource(R.string.result_estimate_note),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 12.dp)
        )
        OutlinedButton(
            onClick = onDetail,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.result_how))
        }
    }
}

@StringRes
private fun SweatProfile.lowerLabelRes(): Int = when (this) {
    SweatProfile.LIGHT -> R.string.sweat_light_lower
    SweatProfile.MEDIUM -> R.string.sweat_medium_lower
    SweatProfile.HEAVY -> R.string.sweat_heavy_lower
}

@Composable
private fun ValueCard(@StringRes titleRes: Int, main: String, detail: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            Text(main, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun MessageCard(
    @StringRes titleRes: Int,
    messages: List<String>,
    modifier: Modifier = Modifier,
    error: Boolean = false
) {
    val colors = if (error) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        )
    } else {
        CardDefaults.cardColors()
    }
    Card(
        colors = colors,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            messages.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------
// Comment c'est calculé (CAL-1 CA4)
// ---------------------------------------------------------------------------------------------------------

@Composable
fun DetailContent(calculation: SessionCalculation, onBack: () -> Unit) {
    val resources = LocalResources.current
    SubScreen(titleRes = R.string.detail_title, onBack = onBack) {
        SectionTitle(R.string.detail_carbs)
        StepList(calculation.carbs.steps)
        SectionTitle(R.string.detail_hydration)
        StepList(calculation.hydration.steps)
        SectionTitle(R.string.detail_assumptions)
        calculation.assumptions.forEach {
            Text(
                "• " + it.text(resources, calculation.parameters),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 2.dp)
            )
        }
        SectionTitle(R.string.detail_method)
        val methods = if (calculation.request.usesPower) {
            listOf(R.string.method_power, R.string.method_hydration)
        } else {
            listOf(R.string.method_perceived, R.string.method_hydration)
        }
        (methods + R.string.method_disclaimer).forEach {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
        Text(
            stringResource(R.string.detail_engine_version, calculation.engineVersion),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
        )
    }
}

@Composable
private fun StepList(steps: List<CalcStep>) {
    val resources = LocalResources.current
    steps.forEachIndexed { index, step ->
        if (index > 0) HorizontalDivider()
        // Une ligne = un seul nœud TalkBack « libellé : valeur ».
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(vertical = 6.dp)
                .semantics(mergeDescendants = true) {}
        ) {
            Text(
                stringResource(step.id.labelRes()),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                SessionFormat.step(resources, step),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

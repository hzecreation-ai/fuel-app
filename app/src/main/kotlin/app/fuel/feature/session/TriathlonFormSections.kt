package app.fuel.feature.session

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.domain.FieldIssue
import app.fuel.domain.SessionField
import app.fuel.domain.TriathlonForm
import app.fuel.domain.TriathlonLegForm
import app.fuel.domain.TriathlonLegs
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.TriathlonPresetValues
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.QuantityStepper
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.formatLabelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

// ---------------------------------------------------------------------------------------------------------
// Saisie d'un triathlon (ticket 085-d1, maquette 085-triathlon.md § 1, textes corrigés du PO)
// ---------------------------------------------------------------------------------------------------------

/** Actions de la saisie d'un triathlon (vides : écran en lecture, aperçus). */
data class TriathlonActions(
    /** Tuile « Triathlon » du groupe Sport (ticket 085-d4). */
    val onSelect: () -> Unit = {},
    val onFormat: (TriathlonPreset?) -> Unit = {},
    val onToggle: (MultisportLeg) -> Unit = {},
    val onLeg: (MultisportLeg, (TriathlonLegForm) -> TriathlonLegForm) -> Unit = { _, _ -> },
    val onTransition: (MultisportLeg, Int) -> Unit = { _, _ -> },
    val onConfirmReplace: () -> Unit = {},
    val onDismissReplace: () -> Unit = {}
)

/** Option du groupe « Format » : un format prérempli, ou « Libre ». */
private enum class FormatChoice(val preset: TriathlonPreset?) {
    S(TriathlonPreset.SPRINT),
    M(TriathlonPreset.STANDARD),
    L(TriathlonPreset.HALF),
    XXL(TriathlonPreset.FULL),
    FREE(null)
}

private val SegmentRowMinHeight = 64.dp
private val LegBadgeSize = 40.dp
private val LegIconSize = 22.dp

/** Section « Format » : S, M, L, XXL, Libre (48 dp) ; résumé et aide, ou erreur si « Calculer » sans format. */
@Composable
internal fun TriathlonFormatSection(tri: TriathlonUi, enabled: Boolean, actions: TriathlonActions) {
    val resources = LocalResources.current
    val form = tri.form
    SectionHeader(stringResource(R.string.session_tri_format))
    ChoiceGroup(
        options = FormatChoice.entries.map { choice ->
            ChoiceOption(choice, stringResource(choice.preset.formatLabelRes()), enabled = enabled)
        },
        selected = if (form.formatChosen) FormatChoice.entries.first { it.preset == form.preset } else null,
        onSelect = { actions.onFormat(it.preset) }
    )
    val preset = form.preset
    when {
        !form.formatChosen && tri.formatMissing -> ErrorLine(stringResource(R.string.session_tri_format_required))

        !form.formatChosen -> HelpText(stringResource(R.string.session_tri_format_none_help))

        preset != null -> {
            Text(summary(resources, preset), style = MaterialTheme.typography.bodyMedium)
            HelpText(stringResource(R.string.session_tri_format_preset_help))
        }

        else -> HelpText(
            stringResource(
                R.string.session_tri_format_free_help,
                TriathlonPresetValues.FREE_T1_MINUTES.toString(),
                TriathlonPresetValues.FREE_T2_MINUTES.toString()
            )
        )
    }
}

/** « Sprint · 750 m · 20 km · 5 km · environ 1 h 30 » : « environ » calculé à partir des durées préremplies (PO § 4). */
internal fun summary(resources: Resources, preset: TriathlonPreset): String {
    val res = when (preset) {
        TriathlonPreset.SPRINT -> R.string.session_tri_format_s_summary
        TriathlonPreset.STANDARD -> R.string.session_tri_format_m_summary
        TriathlonPreset.HALF -> R.string.session_tri_format_l_summary
        TriathlonPreset.FULL -> R.string.session_tri_format_xxl_summary
    }
    val minutes = TriathlonPresetValues.of(preset).approximateMinutes.toDouble()
    return resources.getString(res, SessionFormat.duration(resources, minutes))
}

/** Erreur sous un groupe (contour corail du kit absent ici : icône + phrase en couleur d'erreur). */
@Composable
private fun ErrorLine(text: String) {
    val palette = LocalFuelPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)
    ) {
        Icon(
            painterResource(R.drawable.ic_kit_error),
            contentDescription = null,
            tint = palette.error,
            modifier = Modifier.size(FuelDimens.iconInBadge)
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, color = palette.error)
    }
}

/**
 * Section « Enchaînement » : total à droite du titre, cinq lignes dans l'ordre fixe (aucun moyen de les déplacer) ;
 * segments sportifs repliables (un seul ouvert), transitions à compteur de 1 à 30 min.
 */
@Composable
internal fun TriathlonChainSection(
    state: NewSessionUiState,
    tri: TriathlonUi,
    enabled: Boolean,
    actions: TriathlonActions
) {
    val resources = LocalResources.current
    val form = tri.form
    val focus =
        remember { TriathlonLegs.SPORT_LEGS.associateWith { SessionField.entries.associateWith { FocusRequester() } } }
    // « Calculer » refusé : le premier champ fautif du segment ouvert reçoit le focus (maquette § 1.7).
    LaunchedEffect(state.errorFocusRequest) {
        val target = tri.focus ?: return@LaunchedEffect
        withFrameNanos { }
        runCatching { focus.getValue(target.leg).getValue(target.field).requestFocus() }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionHeader(stringResource(R.string.session_tri_chain), Modifier.weight(1f))
        Text(
            stringResource(
                R.string.session_tri_total,
                SessionFormat.duration(resources, form.legs.totalMinutes.toDouble())
            ),
            style = MaterialTheme.typography.labelLarge,
            color = LocalFuelPalette.current.onSurfaceVariant,
            modifier = Modifier.padding(top = FuelDimens.sectionGap)
        )
    }
    val rows = buildList {
        MultisportLeg.entries.forEach { leg ->
            add(leg to false)
            if (leg == form.expanded) add(leg to true)
        }
    }
    SegmentedGroup {
        rows.forEachIndexed { index, (leg, fields) ->
            val position = SegmentPosition.of(index, rows.size)
            when {
                leg.sport == null -> TransitionRow(leg, form, enabled, position, actions)

                fields -> SegmentedBlock(position) {
                    LegFields(state, tri, leg, enabled, focus.getValue(leg), actions)
                }

                else -> LegRow(tri, state.showErrors, leg, enabled, position, actions)
            }
        }
    }
}

/** Ligne repliable d'un segment sportif (≥ 64 dp, ligne entière cliquable) : titre, résumé ou « À corriger ». */
@Composable
private fun LegRow(
    tri: TriathlonUi,
    showErrors: Boolean,
    leg: MultisportLeg,
    enabled: Boolean,
    position: SegmentPosition,
    actions: TriathlonActions
) {
    val resources = LocalResources.current
    val form = tri.form
    val inError = TriathlonFormLayout.legInError(form, tri.errors, showErrors, leg)
    val title = stringResource(leg.titleRes())
    val summary = if (inError) stringResource(R.string.session_tri_segment_error) else legSummary(resources, form, leg)
    val expanded = form.expanded == leg
    val stateText = stringResource(if (expanded) R.string.session_tri_expanded else R.string.session_tri_collapsed)
    SegmentedItem(
        title = title,
        subtitle = summary,
        position = position,
        enabled = enabled,
        onClick = { actions.onToggle(leg) },
        modifier = Modifier
            .heightIn(min = SegmentRowMinHeight)
            .semantics(mergeDescendants = true) {
                contentDescription =
                    resources.getString(R.string.session_tri_segment_description, title, summary, stateText)
                stateDescription = stateText
            },
        leading = { TonalBadge(leg.iconRes(), LegBadgeSize, LegIconSize) },
        trailing = {
            Icon(
                painterResource(
                    when {
                        inError -> R.drawable.ic_kit_error
                        expanded -> R.drawable.ic_kit_arrow_up
                        else -> R.drawable.ic_kit_arrow_down
                    }
                ),
                contentDescription = null,
                tint = if (inError) LocalFuelPalette.current.error else LocalFuelPalette.current.onSurfaceVariant,
                modifier = Modifier.size(FuelDimens.icon)
            )
        }
    )
}

/** « 32 min · 1,5 km · Compétition » ; sans distance « 52 min · Effort 8/10 » ; durée vide « Durée à saisir ». */
internal fun legSummary(resources: Resources, form: TriathlonForm, leg: MultisportLeg): String {
    val legForm = form.legs.leg(leg)
    val minutes = legForm.durationMinutes?.takeIf { it > 0 }
        ?: return resources.getString(R.string.session_tri_duration_missing)
    val duration = SessionFormat.duration(resources, minutes.toDouble())
    val intensity = when (legForm.intensityMode) {
        IntensityMode.LEVEL -> resources.getString(legForm.level.textRes().first)
        IntensityMode.RPE -> resources.getString(R.string.session_tri_intensity_rpe, legForm.rpe)
        IntensityMode.IF -> resources.getString(R.string.session_tri_intensity_if, legForm.intensityFactorText)
        IntensityMode.POWER_VI -> resources.getString(R.string.session_tri_intensity_power, legForm.averagePowerText)
    }
    val distance = legForm.distanceKm?.takeIf { it > 0.0 }
        ?: return resources.getString(R.string.session_tri_segment_summary_no_distance, duration, intensity)
    return resources.getString(
        R.string.session_tri_segment_summary,
        duration,
        resources.getString(R.string.session_tri_distance_value, SessionFormat.number(distance, 2)),
        intensity
    )
}

/** Champs d'un segment ouvert : durée, distance facultative, intensité (composant d'une séance du sport). */
@Composable
private fun LegFields(
    state: NewSessionUiState,
    tri: TriathlonUi,
    leg: MultisportLeg,
    enabled: Boolean,
    focus: Map<SessionField, FocusRequester>,
    actions: TriathlonActions
) {
    val resources = LocalResources.current
    val form = tri.form
    val legForm = form.legs.leg(leg)
    fun error(field: SessionField): String? =
        TriathlonFormLayout.fieldError(form, tri.errors, state.showErrors, leg, field)?.text(resources)
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        modifier = Modifier
            .fillMaxWidth()
            .padding(FuelDimens.blockPadding)
    ) {
        if (leg == MultisportLeg.SWIM) HelpText(stringResource(R.string.session_tri_swim_help))
        FieldPair(
            first = { modifier ->
                FormField(
                    value = legForm.durationHoursText,
                    onValueChange = { text -> actions.onLeg(leg) { it.copy(durationHoursText = text) } },
                    label = stringResource(R.string.session_duration_hours),
                    unit = stringResource(R.string.session_form_unit_hours),
                    error = error(SessionField.DURATION),
                    enabled = enabled,
                    keyboardType = KeyboardType.Number,
                    modifier = modifier.focusRequester(focus.getValue(SessionField.DURATION))
                )
            },
            second = { modifier ->
                FormField(
                    value = legForm.durationMinutesText,
                    onValueChange = { text -> actions.onLeg(leg) { it.copy(durationMinutesText = text) } },
                    label = stringResource(R.string.session_duration_minutes),
                    unit = stringResource(R.string.session_form_unit_minutes),
                    errorOutline = error(SessionField.DURATION) != null,
                    enabled = enabled,
                    keyboardType = KeyboardType.Number,
                    modifier = modifier
                )
            }
        )
        FormField(
            value = legForm.distanceText,
            onValueChange = { text -> actions.onLeg(leg) { it.copy(distanceText = text) } },
            label = stringResource(R.string.session_distance),
            help = stringResource(R.string.session_tri_distance_help),
            error = error(SessionField.DISTANCE),
            enabled = enabled,
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus.getValue(SessionField.DISTANCE))
        )
        IntensitySection(
            state = state,
            form = legForm.asSessionForm(leg),
            onEdit = { transform -> actions.onLeg(leg) { it.withIntensityOf(transform(it.asSessionForm(leg))) } },
            enabled = enabled
        ) { field, value, change, label, help ->
            FormField(
                value = value,
                onValueChange = change,
                label = stringResource(label),
                help = help,
                error = error(field),
                enabled = enabled,
                keyboardType = KeyboardType.Decimal,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus.getValue(field))
            )
        }
    }
}

/** Ligne de transition (64 dp) : « T1 », « Natation → vélo », compteur « − 4 min + » de 1 à 30 min. */
@Composable
private fun TransitionRow(
    leg: MultisportLeg,
    form: TriathlonForm,
    enabled: Boolean,
    position: SegmentPosition,
    actions: TriathlonActions
) {
    val title = stringResource(leg.titleRes())
    val minutes = form.legs.transitionMinutes(leg)
    val atBound = minutes <= TriathlonForm.MIN_TRANSITION_MINUTES || minutes >= TriathlonForm.MAX_TRANSITION_MINUTES
    val subtitle = stringResource(
        if (leg ==
            MultisportLeg.T1
        ) {
            R.string.session_tri_t1_subtitle
        } else {
            R.string.session_tri_t2_subtitle
        }
    )
    SegmentedItem(
        title = title,
        subtitle = if (atBound) {
            subtitle + "\n" + stringResource(
                R.string.session_tri_transition_bounds,
                TriathlonForm.MIN_TRANSITION_MINUTES,
                TriathlonForm.MAX_TRANSITION_MINUTES
            )
        } else {
            subtitle
        },
        position = position,
        modifier = Modifier.heightIn(min = SegmentRowMinHeight),
        leading = { TonalBadge(leg.iconRes(), LegBadgeSize, LegIconSize) },
        trailing = {
            QuantityStepper(
                countText = stringResource(R.string.session_tri_transition_count, minutes),
                canDecrement = enabled && minutes > TriathlonForm.MIN_TRANSITION_MINUTES,
                onDecrement = { actions.onTransition(leg, minutes - 1) },
                onIncrement = { actions.onTransition(leg, minutes + 1) },
                decrementDescription = stringResource(R.string.session_tri_transition_decrease, title),
                incrementDescription = stringResource(R.string.session_tri_transition_increase, title),
                incrementEnabled = enabled && minutes < TriathlonForm.MAX_TRANSITION_MINUTES
            )
        }
    )
}

/** Ligne « Ton profil » (non cliquable) : poids, sudation, intestin entraîné, pris dans le profil pour tous les segments. */
@Composable
internal fun TriathlonProfileLine(state: NewSessionUiState) {
    val profile = state.profile
    val weight =
        profile.weightKg?.let { stringResource(R.string.session_tri_profile_weight, SessionFormat.number(it, 1)) }
            ?: stringResource(R.string.session_tri_profile_no_weight)
    val sweat = stringResource(R.string.session_tri_profile_sweat, stringResource(profile.sweatProfile.lowerLabelRes()))
    val gut =
        stringResource(if (profile.trainedGut) R.string.session_tri_gut_trained else R.string.session_tri_gut_untrained)
    SegmentedGroup {
        SegmentedItem(
            title = stringResource(R.string.session_tri_profile_title),
            subtitle = stringResource(R.string.session_tri_profile_values, weight, sweat, gut),
            position = SegmentPosition.Single,
            modifier = Modifier.semantics(mergeDescendants = true) {}
        )
    }
    HelpText(stringResource(R.string.session_tri_profile_help))
}

/** Confirmation avant de remplacer une saisie modifiée par un autre format (texte corrigé du PO). */
@Composable
internal fun TriathlonReplaceDialog(target: TriathlonPreset, actions: TriathlonActions) {
    val label = stringResource(target.formatLabelRes())
    AlertDialog(
        onDismissRequest = actions.onDismissReplace,
        title = { Text(stringResource(R.string.session_tri_replace_title, label)) },
        text = { Text(stringResource(R.string.session_tri_replace_text, label)) },
        confirmButton = {
            DialogButtons(
                confirmText = stringResource(R.string.session_tri_replace_confirm),
                onConfirm = actions.onConfirmReplace,
                dismissText = stringResource(R.string.session_tri_replace_cancel),
                onDismiss = actions.onDismissReplace
            )
        }
    )
}

/** Texte d'une erreur de champ de segment (textes existants, bornes lues dans l'appli ou le moteur). */
fun TriathlonFieldError.text(resources: Resources): String = when (this) {
    is TriathlonFieldError.Format -> resources.getString(
        when (issue) {
            FieldIssue.REQUIRED -> R.string.field_required
            FieldIssue.INVALID -> R.string.field_invalid
        }
    )

    is TriathlonFieldError.DistanceOutOfRange ->
        resources.getString(R.string.session_tri_distance_out_of_range, SessionFormat.number(maxKm))

    is TriathlonFieldError.SwimTooLong -> resources.getString(
        R.string.engine_error_duration_too_long,
        maxHours.toString()
    )

    is TriathlonFieldError.Engine -> error.text(resources)
}

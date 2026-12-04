package app.fuel.feature.history

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.fuel.R
import app.fuel.domain.ReplanDay
import app.fuel.domain.ReplanIssue
import app.fuel.domain.ReplanWeather
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelTextField
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import java.time.LocalDate
import java.time.ZoneOffset

private const val MS_PER_DAY = 86_400_000L

/** Actions du choix du nouveau départ (ticket 053). */
data class ReplanActions(
    val onOpen: (plannedStartAt: Long) -> Unit = {},
    val onSelectDay: (ReplanDay) -> Unit = {},
    val onPickDate: (LocalDate) -> Unit = {},
    val onTime: (String) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onDismiss: () -> Unit = {},
    val onConfirmScheduleReset: () -> Unit = {},
    val onDismissScheduleReset: () -> Unit = {}
)

/**
 * Choix du nouveau départ d'une séance « Pas démarrée » (CA2), dans la fiche (pas de boîte de dialogue : le clavier de
 * l'heure y reste lisible) : Aujourd'hui, Demain ou une date du calendrier (sélecteur Material 3, jours passés non
 * sélectionnables), puis l'heure. [autoWeather] : la météo venait de la prévision, elle sera récupérée de nouveau
 * (CA4). [fromIntervals] : rien n'est écrit sur Intervals.icu (CA5).
 */
@Composable
internal fun ReplanPanel(ui: ReplanUi, autoWeather: Boolean, fromIntervals: Boolean, actions: ReplanActions) {
    val form = ui.form ?: return
    val palette = LocalFuelPalette.current
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    if (pickingDate) {
        ReplanDatePicker(
            today = ui.today,
            selected = form.date(ui.today)?.takeIf { form.day == ReplanDay.OTHER },
            onPick = {
                pickingDate = false
                actions.onPickDate(it)
            },
            onDismiss = { pickingDate = false }
        )
    }
    if (ui.confirmScheduleReset) ScheduleResetDialog(actions)
    val enabled = !ui.working
    val otherDate = form.date(ui.today)?.takeIf { form.day == ReplanDay.OTHER }
    val otherLabel = otherDate?.let { SessionFormat.day(it) } ?: stringResource(R.string.replan_other_date)
    val otherDescription = otherDate?.let { stringResource(R.string.replan_other_date_for, otherLabel) }
    val days = listOf(
        ChoiceOption(ReplanDay.TODAY, stringResource(R.string.replan_today), enabled = enabled),
        ChoiceOption(ReplanDay.TOMORROW, stringResource(R.string.replan_tomorrow), enabled = enabled),
        ChoiceOption(ReplanDay.OTHER, otherLabel, enabled = enabled, description = otherDescription)
    )
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
        Text(
            stringResource(R.string.replan_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        Text(stringResource(R.string.replan_text), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.replan_day), style = MaterialTheme.typography.labelLarge)
        ChoiceGroup(
            options = days,
            selected = form.day,
            // « Autre date » ouvre le calendrier, même déjà choisie (changer la date).
            onSelect = { day -> if (day == ReplanDay.OTHER) pickingDate = true else actions.onSelectDay(day) }
        )
        val issue = ui.shownIssue
        val focusManager = LocalFocusManager.current
        FuelTextField(
            value = form.timeText,
            onValueChange = actions.onTime,
            label = stringResource(R.string.replan_time),
            enabled = enabled,
            error = issue?.let { stringResource(it.messageRes()) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth()
        )
        if (autoWeather) {
            Text(
                stringResource(R.string.replan_weather_auto),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant
            )
        }
        if (fromIntervals) {
            Text(
                stringResource(R.string.replan_intervals),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant
            )
        }
        ui.failure?.let { failure ->
            Text(
                stringResource(failure.messageRes()),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.error
            )
        }
        ActionPair(
            primaryText = stringResource(if (ui.working) R.string.replan_working else R.string.replan_confirm),
            onPrimary = {
                focusManager.clearFocus()
                actions.onConfirm()
            },
            primaryEnabled = enabled && ui.failure != ReplanFailure.NOT_FOUND,
            secondaryText = stringResource(R.string.replan_cancel),
            onSecondary = actions.onDismiss,
            secondaryEnabled = enabled,
            size = FuelButtonSize.Large
        )
    }
}

/**
 * Les besoins changent (nouvelle météo, ou profil modifié depuis l'enregistrement : BUG-095) alors que des horaires
 * sont enregistrés : règle du 023 (CA3).
 */
@Composable
private fun ScheduleResetDialog(actions: ReplanActions) {
    AlertDialog(
        onDismissRequest = actions.onDismissScheduleReset,
        title = { Text(stringResource(R.string.replan_reset_title)) },
        text = { Text(stringResource(R.string.replan_reset_text)) },
        confirmButton = {
            DialogButtons(
                confirmText = stringResource(R.string.replan_reset_confirm),
                onConfirm = actions.onConfirmScheduleReset,
                dismissText = stringResource(R.string.replan_reset_cancel),
                onDismiss = actions.onDismissScheduleReset,
                // BUG-163 : les horaires retouchés à la main sont remplacés sans retour.
                destructive = true
            )
        }
    )
}

/** Calendrier Material 3 : jours passés grisés (non sélectionnables, CA2). Dates en UTC (convention du composant). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReplanDatePicker(
    today: LocalDate,
    selected: LocalDate?,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = (selected ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                !LocalDate.ofEpochDay(Math.floorDiv(utcTimeMillis, MS_PER_DAY)).isBefore(today)

            override fun isSelectableYear(year: Int): Boolean = year >= today.year
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            DialogButtons(
                confirmText = stringResource(R.string.replan_date_ok),
                onConfirm = {
                    state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(Math.floorDiv(it, MS_PER_DAY))) }
                        ?: onDismiss()
                },
                dismissText = stringResource(R.string.replan_date_cancel),
                onDismiss = onDismiss
            )
        }
    ) { DatePicker(state = state) }
}

/** Texte du départ refusé (ticket 053, CA2) : `domain/` renvoie le code, l'écran choisit le message (ADR 011). */
private fun ReplanIssue.messageRes(): Int = when (this) {
    ReplanIssue.DATE_NEEDED -> R.string.replan_error_date
    ReplanIssue.TIME_INVALID -> R.string.replan_error_time
    ReplanIssue.PAST_START -> R.string.replan_error_past
}

private fun ReplanFailure.messageRes(): Int = when (this) {
    ReplanFailure.NOT_FOUND -> R.string.replan_failure_not_found
    ReplanFailure.NOT_EDITABLE -> R.string.replan_failure_not_editable
    ReplanFailure.INVALID -> R.string.replan_failure_invalid
}

/** Message après la replanification : nouveau départ, puis météo et horaires s'ils ont changé. */
internal fun replanDoneMessage(resources: Resources, done: ReplanDone): String = buildList {
    add(resources.getString(R.string.replan_done, formatWhen(done.startAtMillis)))
    when (done.weather) {
        ReplanWeather.REFRESHED -> add(resources.getString(R.string.replan_done_weather_refreshed))
        ReplanWeather.KEPT -> add(resources.getString(R.string.replan_done_weather_kept))
        ReplanWeather.NOT_AUTO -> Unit
    }
    if (done.scheduleReset) add(resources.getString(R.string.replan_done_schedule_reset))
}.joinToString(" ")

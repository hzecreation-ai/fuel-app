package app.fuel.feature.profile

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import java.util.Locale
import kotlin.math.roundToInt

// Champs du formulaire de profil, partagés par l'accueil (ticket 009) et l'écran Profil des Réglages.
// Accessibilité (ENF-10, ENF-11) : chaque ligne cliquable fait au moins 56 dp de haut et porte tout le libellé
// (le bouton radio / la case n'est pas cliquable seul : TalkBack lit « Vélo, bouton radio, sélectionné »).

/** Sports proposés au MVP (le triathlon arrive en V2). */
val SPORTS: List<Sport> = listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL)

@StringRes
fun Sport.labelRes(): Int = when (this) {
    Sport.CYCLING -> R.string.sport_cycling
    Sport.RUNNING -> R.string.sport_running
    Sport.TRAIL -> R.string.sport_trail
}

@Composable
fun SectionTitle(@StringRes textRes: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier
            .padding(top = 16.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

@Composable
fun MainSportSection(selected: Sport?, onSelect: (Sport) -> Unit) {
    SectionTitle(R.string.profile_main_sport)
    Column(Modifier.selectableGroup()) {
        SPORTS.forEach { sport ->
            ChoiceRow(label = stringResource(sport.labelRes()), selected = sport == selected, onClick = {
                onSelect(sport)
            })
        }
    }
}

@Composable
fun OtherSportsSection(form: ProfileForm, onToggle: (Sport) -> Unit) {
    SectionTitle(R.string.profile_other_sports)
    SPORTS.filter { it != form.mainSport }.forEach { sport ->
        CheckRow(
            label = stringResource(sport.labelRes()),
            checked = sport in form.otherSports,
            onCheckedChange = { onToggle(sport) }
        )
    }
}

@Composable
fun MeasurementsSection(form: ProfileForm, onFtpChange: (String) -> Unit, onWeightChange: (String) -> Unit) {
    NumberField(
        value = form.ftpText,
        onValueChange = onFtpChange,
        labelRes = R.string.profile_ftp_label,
        helpRes = R.string.profile_ftp_help,
        error = form.ftpError,
        rangeErrorRes = R.string.profile_ftp_error_range,
        notANumberRes = R.string.profile_error_integer,
        keyboardType = KeyboardType.Number,
        imeAction = ImeAction.Next
    )
    NumberField(
        value = form.weightText,
        onValueChange = onWeightChange,
        labelRes = R.string.profile_weight_label,
        helpRes = R.string.profile_weight_help,
        error = form.weightError,
        rangeErrorRes = R.string.profile_weight_error_range,
        notANumberRes = R.string.profile_error_number,
        keyboardType = KeyboardType.Decimal,
        imeAction = ImeAction.Done
    )
}

@Composable
fun SweatSection(selected: SweatProfile, onSelect: (SweatProfile) -> Unit) {
    SectionTitle(R.string.profile_sweat_title)
    Column(Modifier.selectableGroup()) {
        SweatProfile.entries.forEach { level ->
            val (label, help) = when (level) {
                SweatProfile.LIGHT -> R.string.sweat_light to R.string.sweat_light_help
                SweatProfile.MEDIUM -> R.string.sweat_medium to R.string.sweat_medium_help
                SweatProfile.HEAVY -> R.string.sweat_heavy to R.string.sweat_heavy_help
            }
            ChoiceRow(
                label = stringResource(label),
                supporting = stringResource(help),
                selected = level == selected,
                onClick = { onSelect(level) }
            )
        }
    }
}

@Composable
fun GelRatioSection(value: Double, onChange: (Double) -> Unit) {
    SectionTitle(R.string.profile_gel_ratio_title)
    Text(stringResource(R.string.profile_gel_ratio_help), style = MaterialTheme.typography.bodyMedium)
    val valueText = stringResource(R.string.profile_gel_ratio_value, formatRatio(value))
    Text(valueText, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
    val range = ProfileLimits.GEL_RATIO_FRUCTOSE
    val steps = ((range.endInclusive - range.start) / ProfileLimits.GEL_RATIO_STEP).roundToInt() - 1
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.toDouble()) },
        valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
        steps = steps,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { stateDescription = valueText }
    )
}

/** « 0,80 » : deux décimales, virgule française. */
fun formatRatio(value: Double): String = String.format(Locale.FRANCE, "%.2f", value)

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes labelRes: Int,
    @StringRes helpRes: Int,
    error: FieldError?,
    @StringRes rangeErrorRes: Int,
    @StringRes notANumberRes: Int,
    keyboardType: KeyboardType,
    imeAction: ImeAction
) {
    val supporting = when (error) {
        null -> helpRes
        FieldError.NOT_A_NUMBER -> notANumberRes
        FieldError.OUT_OF_RANGE -> rangeErrorRes
    }
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(labelRes)) },
        supportingText = { Text(stringResource(supporting)) },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        // « OK » sur le dernier champ ferme le clavier (BUG-005).
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    )
}

@Composable
fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit, supporting: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
    ) {
        RadioButton(selected = selected, onClick = null)
        LabelColumn(label, supporting)
    }
}

@Composable
fun CheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, supporting: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Checkbox)
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        LabelColumn(label, supporting)
    }
}

@Composable
private fun LabelColumn(label: String, supporting: String?) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (supporting != null) {
            Text(
                supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

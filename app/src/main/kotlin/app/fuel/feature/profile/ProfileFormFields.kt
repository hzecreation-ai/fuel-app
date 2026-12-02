package app.fuel.feature.profile

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import app.fuel.data.model.UserProfile
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceGroupVariant
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.DISABLED_CONTENT_ALPHA
import app.fuel.ui.components.FuelNumberField
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

// Champs du formulaire de profil, partagés par l'accueil (tickets 009, 077) et l'écran Profil des Réglages.
// Direction J (ticket 077) : sport, transpiration et rythme pour boire en `ChoiceGroup` (sémantique de boutons radio
// conservée), FTP et poids en `FuelNumberField` (erreur sous le champ : contour + icône + phrase). Cibles ≥ 48 dp
// (56 pour les tuiles à icône et les cases à cocher).

/** Sports proposés au MVP (le triathlon arrive en V2). */
val SPORTS: List<Sport> = listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL)

@StringRes
fun Sport.labelRes(): Int = when (this) {
    Sport.CYCLING -> R.string.sport_cycling
    Sport.RUNNING -> R.string.sport_running
    Sport.TRAIL -> R.string.sport_trail
}

/** Pictogramme du sport sur sa tuile (mêmes dessins que les vignettes de l'accueil, ticket 026). */
@DrawableRes
private fun Sport.tileIcon(): Int = when (this) {
    Sport.CYCLING -> R.drawable.ic_sport_cycling
    Sport.RUNNING -> R.drawable.ic_sport_running
    Sport.TRAIL -> R.drawable.ic_sport_trail
}

/** Titre de section de l'ancien style, gardé pour les écrans qui l'utilisent encore (nouvelle séance). */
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

/**
 * Sport principal en grandes tuiles (ticket 077, §3.1) : `ChoiceGroup` à icône, choix en couleur d'action pleine
 * (citron en sombre, encre en clair) **et** coche. Sémantique de boutons radio conservée (`assertIsSelected`).
 */
@Composable
fun MainSportSection(selected: Sport?, onSelect: (Sport) -> Unit) {
    SectionHeader(R.string.profile_main_sport)
    ChoiceGroup(
        options = SPORTS.map { ChoiceOption(it, stringResource(it.labelRes()), icon = it.tileIcon()) },
        selected = selected,
        onSelect = onSelect,
        variant = ChoiceGroupVariant.Prominent
    )
}

/** Autres sports pratiqués : choix multiple, une case par sport (le `ChoiceGroup` est à choix unique). */
@Composable
fun OtherSportsSection(form: ProfileForm, onToggle: (Sport) -> Unit) {
    SectionHeader(R.string.profile_other_sports)
    SPORTS.filter { it != form.mainSport }.forEach { sport ->
        CheckRow(
            label = stringResource(sport.labelRes()),
            checked = sport in form.otherSports,
            onCheckedChange = { onToggle(sport) }
        )
    }
}

/**
 * FTP et poids en champs de J (ticket 077) : libellé au-dessus, valeur en chiffres, aide dessous ; en erreur,
 * contour corail + icône + phrase sous le champ (CA5). Les deux restent facultatifs : un champ vide n'est jamais en
 * erreur. Les champs sont empilés (rien à replier à 200 %).
 */
@Composable
fun MeasurementsSection(form: ProfileForm, onFtpChange: (String) -> Unit, onWeightChange: (String) -> Unit) {
    val focusManager = LocalFocusManager.current
    Column(
        verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        modifier = Modifier.padding(top = FuelDimens.sectionGap)
    ) {
        FuelNumberField(
            value = form.ftpText,
            onValueChange = onFtpChange,
            label = stringResource(R.string.profile_ftp_label),
            supportingText = stringResource(R.string.profile_ftp_help),
            error = form.ftpError?.let {
                stringResource(it.messageRes(R.string.profile_error_integer, R.string.profile_ftp_error_range))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth()
        )
        FuelNumberField(
            value = form.weightText,
            onValueChange = onWeightChange,
            label = stringResource(R.string.profile_weight_label),
            supportingText = stringResource(R.string.profile_weight_help),
            error = form.weightError?.let {
                stringResource(it.messageRes(R.string.profile_error_number, R.string.profile_weight_error_range))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            // « OK » sur le dernier champ ferme le clavier (BUG-005).
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Phrase d'erreur d'un champ numérique : saisie illisible ou hors bornes. */
@StringRes
private fun FieldError.messageRes(@StringRes notANumber: Int, @StringRes outOfRange: Int): Int = when (this) {
    FieldError.NOT_A_NUMBER -> notANumber
    FieldError.OUT_OF_RANGE -> outOfRange
}

/**
 * Transpiration en `ChoiceGroup` (Légère, Moyenne, Forte) ; l'explication du niveau choisi est écrite dessous (les
 * tuiles ne portent que le mot).
 */
@Composable
fun SweatSection(selected: SweatProfile, onSelect: (SweatProfile) -> Unit) {
    SectionHeader(R.string.profile_sweat_title)
    ChoiceGroup(
        options = SweatProfile.entries.map { ChoiceOption(it, stringResource(it.labelRes())) },
        selected = selected,
        onSelect = onSelect
    )
    Text(
        stringResource(selected.helpRes()),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant,
        modifier = Modifier.padding(top = FuelDimens.targetGap)
    )
}

@StringRes
private fun SweatProfile.labelRes(): Int = when (this) {
    SweatProfile.LIGHT -> R.string.sweat_light
    SweatProfile.MEDIUM -> R.string.sweat_medium
    SweatProfile.HEAVY -> R.string.sweat_heavy
}

@StringRes
private fun SweatProfile.helpRes(): Int = when (this) {
    SweatProfile.LIGHT -> R.string.sweat_light_help
    SweatProfile.MEDIUM -> R.string.sweat_medium_help
    SweatProfile.HEAVY -> R.string.sweat_heavy_help
}

/** Choix exclusif ; [enabled] à `false` : grisé et inactif (écran bloqué pendant un calcul, BUG-054). */
@Composable
fun ChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    supporting: String? = null,
    enabled: Boolean = true
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = selected, enabled = enabled, onClick = onClick, role = Role.RadioButton)
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        LabelColumn(label, supporting, enabled)
    }
}

/** Case à cocher sur toute la ligne (≥ 56 dp, le libellé fait partie de la cible). */
@Composable
fun CheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    supporting: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Checkbox)
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        LabelColumn(label, supporting)
    }
}

@Composable
private fun LabelColumn(label: String, supporting: String?, enabled: Boolean = true) {
    // Inactif : opacité « désactivé » de Material 3 (38 %), comme le bouton radio.
    val alpha = if (enabled) 1f else DISABLED_CONTENT_ALPHA
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
        )
        if (supporting != null) {
            Text(
                supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
            )
        }
    }
}

/**
 * Hydratation (ticket 028, CA3–CA4) : rythme par défaut des séances et option « gorgées » des rappels. Rythme en
 * `ChoiceGroup` « Boire toutes les » 10 / 15 / 20 min (comme l'écran des horaires, ticket 069) ; chaque option garde
 * la phrase entière en description.
 */
@Composable
fun HydrationSection(form: ProfileForm, onRhythm: (Int) -> Unit, onSips: (Boolean) -> Unit) {
    SectionHeader(R.string.profile_hydration_title)
    Text(
        stringResource(R.string.profile_hydration_rhythm_label),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(bottom = FuelDimens.targetGap)
    )
    ChoiceGroup(
        options = UserProfile.HYDRATION_RHYTHM_CHOICES_MIN.map { minutes ->
            ChoiceOption(
                minutes,
                stringResource(R.string.profile_hydration_rhythm_choice, minutes),
                description = stringResource(R.string.profile_hydration_rhythm, minutes)
            )
        },
        selected = form.hydrationRhythmMin,
        onSelect = onRhythm
    )
    CheckRow(
        label = stringResource(R.string.profile_sip_reminders),
        supporting = stringResource(R.string.profile_sip_reminders_help),
        checked = form.sipRemindersEnabled,
        onCheckedChange = onSips,
        modifier = Modifier.padding(top = FuelDimens.targetGap)
    )
}

/**
 * Glucides pendant l'effort (ticket 097) : réglage « intestin entraîné », désactivé par défaut. L'aide cite les
 * plafonds lus dans le moteur ([TrainedGutFacts]) ; la case occupe toute la ligne (≥ 56 dp).
 */
@Composable
fun CarbToleranceSection(form: ProfileForm, onTrainedGut: (Boolean) -> Unit) {
    val facts = TrainedGutFacts.from()
    SectionHeader(R.string.profile_carbs_title)
    CheckRow(
        label = stringResource(R.string.profile_trained_gut),
        supporting = stringResource(
            R.string.profile_trained_gut_help,
            SessionFormat.number(facts.usualCapGramsPerHour),
            SessionFormat.number(facts.trainedCapGramsPerHour),
            (facts.fromMinutes / MINUTES_PER_HOUR).toString(),
            "%02d".format(facts.fromMinutes % MINUTES_PER_HOUR)
        ),
        checked = form.trainedGut,
        onCheckedChange = onTrainedGut
    )
}

private const val MINUTES_PER_HOUR = 60

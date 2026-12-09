package app.fuel.feature.profile

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.UserProfile
import app.fuel.domain.FieldError
import app.fuel.domain.ProfileForm
import app.fuel.domain.TrainedGutFacts
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceGroupLayout
import app.fuel.ui.components.ChoiceGroupVariant
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.FuelNumberField
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.iconRes
import app.fuel.ui.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

// Champs du formulaire de profil, partagés par l'accueil (tickets 009, 077) et l'écran Profil des Réglages.
// Direction J (ticket 077) : sport, transpiration et rythme pour boire en `ChoiceGroup` (sémantique de boutons radio
// conservée), FTP et poids en `FuelNumberField` (erreur sous le champ : contour + icône + phrase). Cibles ≥ 48 dp
// (56 pour les tuiles à icône et les cases à cocher).

/**
 * Sports proposés (onboarding, profil, saisie, filtre de l'historique) : tout le catalogue, dans son ordre (ticket 083) ;
 * la natation y est depuis le ticket 084-j (fin du masquage D6 du 084).
 */
val SPORTS: List<Sport> = Sport.entries

/**
 * Sport principal en grandes tuiles (ticket 077, §3.1) : `ChoiceGroup` à icône, choix en couleur d'action pleine
 * (citron en sombre, encre en clair) **et** coche. Sémantique de boutons radio conservée (`assertIsSelected`).
 */
@Composable
fun MainSportSection(selected: Sport?, onSelect: (Sport) -> Unit) {
    SectionHeader(R.string.profile_main_sport)
    ChoiceGroup(
        options = SPORTS.map { ChoiceOption(it, stringResource(it.labelRes()), icon = it.iconRes()) },
        selected = selected,
        onSelect = onSelect,
        variant = ChoiceGroupVariant.Prominent,
        layout = ChoiceGroupLayout.Tiles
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
        supporting = trainedGutHelp(LocalResources.current, facts),
        checked = form.trainedGut,
        onCheckedChange = onTrainedGut
    )
}

/**
 * Aide de « intestin entraîné » : plafonds du vélo et, si les règles de la natation en ont un, celui de l'eau libre
 * (ticket 084-j, relecture PO du 084-f, Q1) avec son plafond par arrêt (ticket 119), tous lus dans le moteur
 * ([TrainedGutFacts]).
 */
internal fun trainedGutHelp(resources: Resources, facts: TrainedGutFacts): String {
    // Arguments nommés un par un (pas d'étalement) : le lint vérifie leur nombre.
    val usual = SessionFormat.number(facts.usualCapGramsPerHour)
    val trained = SessionFormat.number(facts.trainedCapGramsPerHour)
    val hours = (facts.fromMinutes / MINUTES_PER_HOUR).toString()
    val minutes = "%02d".format(facts.fromMinutes % MINUTES_PER_HOUR)
    val swimmingCap = facts.swimmingTrainedCapGramsPerHour
    val swimmingAfter = facts.swimmingTrainedCapAfterMinutes
    val swimmingPerIntake = facts.swimmingMaxCarbsPerIntakeGrams
    return if (swimmingCap != null && swimmingAfter != null && swimmingPerIntake != null) {
        resources.getString(
            R.string.profile_trained_gut_help_swimming,
            usual,
            trained,
            hours,
            minutes,
            SessionFormat.number(swimmingCap),
            SessionFormat.duration(resources, swimmingAfter),
            SessionFormat.number(swimmingPerIntake)
        )
    } else {
        resources.getString(R.string.profile_trained_gut_help, usual, trained, hours, minutes)
    }
}

private const val MINUTES_PER_HOUR = 60

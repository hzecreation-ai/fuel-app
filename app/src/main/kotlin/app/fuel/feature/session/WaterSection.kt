package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import app.fuel.R
import app.fuel.domain.SessionForm
import app.fuel.engine.EngineParameters
import app.fuel.engine.WaterVenue
import app.fuel.ui.components.ChoiceGroup
import app.fuel.ui.components.ChoiceOption
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

/*
 * Saisie d'un sport d'eau (ticket 084-e, maquette 084-a § 1) : lieu de nage, ravitaillement prévu (là où le lieu le
 * permet) et réglage facultatif de l'eau, à la place de la météo de l'air. Tout est lu sur le catalogue
 * (`Sport.waterVenues`, `WaterVenue.feedSupportPossible`), jamais sur un sport nommé.
 */

/** Résumé du bloc « Conditions de l'eau » replié (maquette 084-a § 1). */
internal enum class WaterSummary {
    /** Rien de réglé : valeur par défaut du moteur. */
    DEFAULT,

    /** Température saisie, sans combinaison. */
    TEMPERATURE,

    /** Température saisie, avec combinaison. */
    TEMPERATURE_WETSUIT,

    /** Combinaison sans température. */
    WETSUIT;

    companion object {
        /**
         * Température résumée : seulement une saisie lisible et dans les bornes du moteur (« tiède » ou 45 ne sont
         * jamais recopiés dans le résumé ; l'erreur s'affiche sous le champ à « Calculer »). Sinon `null`.
         */
        fun temperatureOf(form: SessionForm): Double? {
            val water = EngineParameters.DEFAULT.hydration.waterSweat
            return SessionForm.parseDecimal(form.waterTemperatureText, signed = true)
                ?.takeIf { it in water.minTemperatureCelsius..water.maxTemperatureCelsius }
        }

        fun of(form: SessionForm): WaterSummary {
            val temperature = temperatureOf(form) != null
            return when {
                temperature && form.wetsuit -> TEMPERATURE_WETSUIT
                temperature -> TEMPERATURE
                form.wetsuit -> WETSUIT
                else -> DEFAULT
            }
        }
    }
}

@StringRes
internal fun WaterVenue.labelRes(): Int = when (this) {
    WaterVenue.POOL -> R.string.water_venue_pool
    WaterVenue.OPEN_WATER -> R.string.water_venue_open_water
}

/**
 * « Lieu » (choix des variantes du sport, piscine par défaut) puis, là où le lieu le permet, la ligne « Ravitaillement
 * prévu » (ligne entière cliquable, interrupteur à droite) et son aide.
 */
@Composable
internal fun WaterVenueSection(form: SessionForm, enabled: Boolean, onEdit: ((SessionForm) -> SessionForm) -> Unit) {
    val venue = form.venue ?: return
    SectionHeader(stringResource(R.string.session_water_venue))
    ChoiceGroup(
        options = WaterVenue.entries.filter { it in form.sport.waterVenues }.map {
            ChoiceOption(it, stringResource(it.labelRes()), enabled = enabled)
        },
        selected = venue,
        onSelect = { choice -> onEdit { it.withWaterVenue(choice) } }
    )
    if (!form.feedSupportOffered) {
        HelpText(stringResource(R.string.session_water_pool_help))
        return
    }
    SegmentedGroup {
        SwitchRow(
            title = stringResource(R.string.session_feed_support),
            subtitle = stringResource(R.string.session_feed_support_subtitle),
            checked = form.feedSupport,
            enabled = enabled,
            position = SegmentPosition.Single,
            onToggle = { onEdit { it.copy(feedSupport = !it.feedSupport) } }
        )
    }
    val minutes = EngineParameters.DEFAULT.rulesFor(form.sport).minDurationForIntakesMinutes
    HelpText(
        if (form.feedSupport) {
            stringResource(
                R.string.session_feed_support_on_help,
                SessionFormat.duration(LocalResources.current, minutes)
            )
        } else {
            stringResource(R.string.session_feed_support_off_help)
        }
    )
}

/**
 * « Conditions de l'eau » (facultatif) : replié par défaut sur une ligne qui résume la valeur utilisée ; déplié, le
 * champ de température ([temperatureField], fourni par le formulaire pour son focus et ses erreurs), la combinaison et
 * « Revenir à la valeur par défaut ». Une erreur sur la température ([waterError]) garde le bloc déplié.
 */
@Composable
internal fun WaterConditionsSection(
    form: SessionForm,
    enabled: Boolean,
    waterError: Boolean,
    onEdit: ((SessionForm) -> SessionForm) -> Unit,
    temperatureField: @Composable (Modifier) -> Unit
) {
    var requested by rememberSaveable { mutableStateOf(false) }
    // BUG-204 : l'ouverture forcée par une erreur est mémorisée ; la saisie efface l'erreur, le bloc reste déplié.
    LaunchedEffect(waterError) { if (waterError) requested = true }
    val expanded = SessionFormLayout.waterSettingsExpanded(requested, waterError)
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.session_water_conditions), modifier = Modifier.weight(1f))
        Text(
            stringResource(R.string.session_water_optional),
            style = MaterialTheme.typography.labelLarge,
            color = LocalFuelPalette.current.onSurfaceVariant,
            modifier = Modifier.padding(bottom = FuelDimens.gridUnit * 2)
        )
    }
    val stateText = stringResource(if (expanded) R.string.session_water_expanded else R.string.session_water_collapsed)
    val hint = if (form.waterSettingsCustom) R.string.session_water_custom_hint else R.string.session_water_default_hint
    SegmentedGroup {
        if (!expanded) {
            SegmentedItem(
                title = waterSummaryText(form),
                subtitle = stringResource(hint),
                position = SegmentPosition.Single,
                enabled = enabled,
                trailing = { Chevron(expanded = false) },
                onClick = { requested = true },
                modifier = Modifier
                    .heightIn(min = WATER_SUMMARY_MIN_HEIGHT)
                    .semantics { stateDescription = stateText }
            )
        } else {
            SegmentedItem(
                title = stringResource(R.string.session_water_settings_title),
                subtitle = stringResource(R.string.session_water_settings_subtitle),
                position = SegmentPosition.First,
                enabled = enabled,
                trailing = { Chevron(expanded = true) },
                // Replier ne vide rien ; impossible tant que la température est en erreur.
                onClick = { requested = false },
                modifier = Modifier.semantics { stateDescription = stateText }
            )
            SegmentedBlock(SegmentPosition.Middle) {
                Column(Modifier.padding(FuelDimens.blockPadding)) { temperatureField(Modifier.fillMaxWidth()) }
            }
            SwitchRow(
                title = stringResource(R.string.session_wetsuit),
                subtitle = stringResource(R.string.session_wetsuit_subtitle),
                checked = form.wetsuit,
                enabled = enabled,
                position = SegmentPosition.Middle,
                onToggle = { onEdit { it.copy(wetsuit = !it.wetsuit) } }
            )
            SegmentedBlock(SegmentPosition.Last) {
                FuelButton(
                    text = stringResource(R.string.session_water_reset),
                    onClick = { onEdit { it.withDefaultWater() } },
                    enabled = enabled && form.waterSettingsCustom,
                    variant = FuelButtonVariant.Text,
                    size = FuelButtonSize.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FuelDimens.gridUnit)
                )
            }
        }
    }
    HelpText(stringResource(R.string.session_water_no_air_weather))
}

/** Aide sous le champ de température de l'eau : bornes acceptées par le moteur (« De 0 à 40 °C. »). */
@Composable
internal fun waterTemperatureHelp(): String {
    val water = EngineParameters.DEFAULT.hydration.waterSweat
    return stringResource(
        R.string.session_water_temperature_help,
        SessionFormat.number(water.minTemperatureCelsius),
        SessionFormat.number(water.maxTemperatureCelsius)
    )
}

@Composable
private fun waterSummaryText(form: SessionForm): String {
    val temperature = WaterSummary.temperatureOf(form)?.let { SessionFormat.number(it, maxDecimals = 1) }.orEmpty()
    return when (WaterSummary.of(form)) {
        WaterSummary.DEFAULT -> stringResource(R.string.session_water_summary_default)

        WaterSummary.TEMPERATURE -> stringResource(R.string.session_water_summary_temperature, temperature)

        WaterSummary.TEMPERATURE_WETSUIT ->
            stringResource(R.string.session_water_summary_temperature_wetsuit, temperature)

        WaterSummary.WETSUIT -> stringResource(R.string.session_water_summary_wetsuit)
    }
}

/**
 * Ligne entière cliquable avec un interrupteur d'affichage seul (même forme que les Réglages) : une seule cible,
 * état lu « activé / désactivé » avec le titre.
 */
@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    position: SegmentPosition,
    onToggle: () -> Unit
) {
    SegmentedItem(
        title = title,
        subtitle = subtitle,
        position = position,
        enabled = enabled,
        trailing = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        onClick = onToggle,
        modifier = Modifier
            .heightIn(min = SWITCH_ROW_MIN_HEIGHT)
            .semantics { toggleableState = ToggleableState(checked) }
    )
}

/** Chevron du bloc repliable : vers le bas replié, vers le haut déplié (décoratif, l'état est sur la ligne). */
@Composable
private fun Chevron(expanded: Boolean) {
    Icon(
        painterResource(R.drawable.ic_kit_chevron_right),
        contentDescription = null,
        tint = LocalFuelPalette.current.onSurfaceVariant,
        modifier = Modifier
            .size(FuelDimens.icon)
            .rotate(if (expanded) CHEVRON_UP else CHEVRON_DOWN)
    )
}

private const val CHEVRON_DOWN = 90f
private const val CHEVRON_UP = -90f

/** Hauteurs de la maquette 084-a : ligne du ravitaillement 64 dp, ligne repliée 72 dp (≥ 48 dp). */
private val SWITCH_ROW_MIN_HEIGHT = FuelDimens.gridUnit * 16
private val WATER_SUMMARY_MIN_HEIGHT = FuelDimens.gridUnit * 18

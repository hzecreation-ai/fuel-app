package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionForm
import app.fuel.domain.ftpNeeded
import app.fuel.feature.home.IntervalsLogo
import app.fuel.ui.components.ActionPair
import app.fuel.ui.components.ActionPairPrimary
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.LoadingBlock
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Résultat d'une séance venue d'Intervals.icu (ticket 022) : nom, départ et source de la météo retenue.
 * `null` pour une séance saisie à la main (écran du 010 inchangé).
 */
data class ResultSource(val name: String?, val startAtMillis: Long?, val weatherSource: WeatherSource) {
    companion object {
        fun of(form: SessionForm, startAtMillis: Long?): ResultSource? =
            if (form.origin.origin == SessionOrigin.INTERVALS) {
                ResultSource(form.origin.name, startAtMillis, form.weatherSource)
            } else {
                null
            }
    }
}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.FRANCE)

/**
 * « Demain 9:30 », « Aujourd'hui 18:00 », « sam. 30 nov. 8:00 ». [today] : jour courant (horloge commune, ticket 100) ;
 * inconnu, la date est écrite en entier.
 */
@Composable
private fun startText(millis: Long, today: LocalDate?): String {
    val start = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val day = when (start.toLocalDate()) {
        today -> stringResource(R.string.upcoming_today)
        today?.plusDays(1) -> stringResource(R.string.upcoming_tomorrow)
        else -> SessionFormat.day(start.toLocalDate())
    }
    return "$day ${TIME_FORMAT.format(start)}"
}

/**
 * Bandeaux en tête du résultat (§3.5) : source Intervals.icu (logo, départ ; le nom est en titre, BUG-118), puis météo prévue ou valeurs par
 * défaut signalées (ticket 022, CA3), en bloc connecté sous le titre.
 */
@Composable
internal fun ResultSourceBanners(source: ResultSource, calculation: SessionCalculation, today: LocalDate?) {
    val palette = LocalFuelPalette.current
    val start = source.startAtMillis?.let { startText(it, today) } ?: stringResource(R.string.intervals_no_start)
    val conditions = calculation.hydration.conditions
    val temperature = SessionFormat.number(conditions.temperatureCelsius, 1)
    val humidity = SessionFormat.number(conditions.relativeHumidityPercent)
    // Ticket 084-f (note de la revue du 084-e) : sudation dans l'eau, l'air n'est ni lu ni à citer (ses valeurs ne sont
    // que les défauts des paramètres) ; seule la ligne de la source reste, l'eau retenue est dans le conseil.
    val weather = if (!ResultScreenModel.showsAirConditions(calculation)) {
        null
    } else {
        when (source.weatherSource) {
            WeatherSource.AUTO -> stringResource(R.string.result_weather_forecast, temperature, humidity)

            WeatherSource.NONE -> stringResource(R.string.result_weather_unknown, temperature, humidity)

            // Saisie à la main (après « Modifier ») : rien à signaler.
            WeatherSource.MANUAL -> null
        }
    }
    val count = if (weather != null) 2 else 1
    SegmentedGroup(Modifier.padding(top = FuelDimens.blockGap)) {
        SourceLine(SegmentPosition.of(0, count), stringResource(R.string.result_j_from_intervals, start)) {
            IntervalsLogo(Modifier.size(FuelDimens.iconInBadge))
        }
        weather?.let {
            SourceLine(SegmentPosition.of(1, count), it, palette.onSurfaceVariant) {
                Icon(
                    painterResource(R.drawable.ic_kit_info),
                    contentDescription = null,
                    tint = palette.accentText,
                    modifier = Modifier.size(FuelDimens.iconInBadge)
                )
            }
        }
    }
}

/** Ligne d'un bandeau de source : pictogramme décoratif et phrase, lus d'un bloc. */
@Composable
private fun SourceLine(
    position: SegmentPosition,
    text: String,
    color: Color = Color.Unspecified,
    icon: @Composable () -> Unit
) {
    SegmentedBlock(position, Modifier.semantics(mergeDescendants = true) {}) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = FuelDimens.blockPadding, vertical = FuelDimens.blockGap)
        ) {
            icon()
            Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

/**
 * Paire flottante du résultat (§3.5) : « Modifier » (formulaire pré-rempli, ticket 022 CA3b / ticket 023) à gauche ;
 * à droite « Enregistrer la séance » (« Mettre à jour la séance », « Séance enregistrée » désactivé), ou
 * « Composer le ravito » (ambre) une fois la séance enregistrée.
 */
@Composable
internal fun ResultActions(
    primary: ResultPrimaryAction,
    saveStatus: SaveStatus,
    saving: Boolean,
    onSave: () -> Unit,
    onCompose: () -> Unit,
    onEdit: () -> Unit
) {
    val edit = stringResource(R.string.result_j_edit)
    when (primary) {
        // Ticket 084-f : séance sans prise déjà enregistrée, « Modifier » seul (pilule tonale pleine largeur).
        ResultPrimaryAction.EditOnly -> FuelButton(
            text = edit,
            onClick = onEdit,
            variant = FuelButtonVariant.Tonal,
            size = FuelButtonSize.Giant,
            modifier = Modifier.fillMaxWidth()
        )

        ResultPrimaryAction.Compose -> ActionPair(
            primaryText = stringResource(R.string.home_compose),
            onPrimary = onCompose,
            primary = ActionPairPrimary.Ravito,
            secondaryText = edit,
            onSecondary = onEdit
        )

        ResultPrimaryAction.Save -> ActionPair(
            primaryText = stringResource(
                when (saveStatus) {
                    SaveStatus.NEW -> R.string.result_save
                    SaveStatus.SAVED -> R.string.result_saved
                    SaveStatus.CHANGED -> R.string.result_update
                }
            ),
            onPrimary = onSave,
            primaryEnabled = ResultScreenModel.saveEnabled(saveStatus, saving),
            primaryLoading = saving,
            secondaryText = edit,
            onSecondary = onEdit,
            secondaryEnabled = !saving
        )
    }
}

/** Snackbar « Séance enregistrée » au passage à l'état enregistré (pas à l'ouverture d'une séance déjà enregistrée). */
@Composable
internal fun SavedSnackbar(saveStatus: SaveStatus, snackbar: SnackbarHostState) {
    var previous by remember { mutableStateOf(saveStatus) }
    val message = stringResource(R.string.result_session_saved)
    LaunchedEffect(saveStatus) {
        val wasSaved = previous == SaveStatus.SAVED
        previous = saveStatus
        if (saveStatus == SaveStatus.SAVED && !wasSaved) snackbar.showSnackbar(message)
    }
}

/** Calcul direct en cours (météo, puis calcul) : phrase annoncée et blocs fantômes, pas de formulaire affiché. */
@Composable
internal fun CalculatingContent(onBack: () -> Unit) {
    SubScreen(titleRes = R.string.result_title, onBack = onBack) {
        Text(
            stringResource(R.string.result_calculating),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .padding(top = FuelDimens.targetGap)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
        LoadingBlock(Modifier.padding(top = FuelDimens.blockGap), rows = 3)
    }
}

/** Bandeau du formulaire quand la séance de l'accueil ne peut pas être calculée telle quelle (CA3c). */
@Composable
internal fun IntervalsIncompleteNotice(ftpNeeded: Boolean, unsupportedSport: String?) {
    val palette = LocalFuelPalette.current
    Surface(
        color = palette.belowContainer,
        contentColor = palette.below,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Column(Modifier.padding(12.dp)) {
            Text("✎ " + stringResource(R.string.intervals_incomplete), style = MaterialTheme.typography.bodyLarge)
            if (ftpNeeded) {
                Text(stringResource(R.string.intervals_incomplete_ftp), style = MaterialTheme.typography.bodyMedium)
            }
            unsupportedSport?.let {
                Text(
                    stringResource(R.string.intervals_incomplete_sport, it),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.WeatherSource
import app.fuel.feature.home.IntervalsLogo
import app.fuel.ui.components.SubScreen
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

/** « Demain 9:30 », « Aujourd'hui 18:00 », « sam. 30 nov. 8:00 ». */
@Composable
private fun startText(millis: Long): String {
    val start = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val today = LocalDate.now(start.zone)
    val day = when (start.toLocalDate()) {
        today -> stringResource(R.string.upcoming_today)
        today.plusDays(1) -> stringResource(R.string.upcoming_tomorrow)
        else -> SessionFormat.day(start.toLocalDate())
    }
    return "$day ${TIME_FORMAT.format(start)}"
}

/** Bandeaux en tête du résultat : source Intervals.icu, puis météo prévue ou valeurs par défaut signalées (CA3). */
@Composable
internal fun ResultSourceBanners(source: ResultSource, calculation: SessionCalculation) {
    val palette = LocalFuelPalette.current
    val name = source.name ?: stringResource(R.string.intervals_unnamed)
    val start = source.startAtMillis?.let { startText(it) } ?: stringResource(R.string.intervals_no_start)
    Surface(
        color = palette.skeleton,
        contentColor = palette.onSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
            IntervalsLogo(Modifier.size(20.dp))
            Text(
                stringResource(R.string.result_from_intervals, name, start),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
    val conditions = calculation.hydration.conditions
    val temperature = SessionFormat.number(conditions.temperatureCelsius, 1)
    val humidity = SessionFormat.number(conditions.relativeHumidityPercent)
    val weather = when (source.weatherSource) {
        WeatherSource.AUTO -> stringResource(R.string.result_weather_forecast, temperature, humidity)

        WeatherSource.NONE -> stringResource(R.string.result_weather_unknown, temperature, humidity)

        // Saisie à la main (après « Modifier les paramètres ») : rien à signaler.
        WeatherSource.MANUAL -> null
    }
    weather?.let {
        Text(
            "ⓘ $it",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

/**
 * Barre d'actions basse du résultat Intervals.icu (maquette 022) : « Enregistrer », puis « Composer le ravito »
 * (ambre « ravito ») une fois enregistrée ; « Modifier les paramètres » ouvre le formulaire pré-rempli (CA3b).
 */
@Composable
internal fun IntervalsResultActions(
    saveStatus: SaveStatus,
    saving: Boolean,
    onSave: () -> Unit,
    onCompose: (() -> Unit)?,
    onEditParameters: () -> Unit,
    @StringRes editLabelRes: Int = R.string.result_edit_parameters
) {
    val palette = LocalFuelPalette.current
    Surface(tonalElevation = 3.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.ime)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (onCompose != null) {
                Button(
                    onClick = onCompose,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.tertiary,
                        contentColor = palette.onTertiary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.home_compose)) }
            } else {
                Button(
                    onClick = onSave,
                    enabled = saveStatus != SaveStatus.SAVED && !saving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = palette.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        stringResource(
                            when (saveStatus) {
                                SaveStatus.NEW -> R.string.result_save
                                SaveStatus.SAVED -> R.string.result_saved
                                SaveStatus.CHANGED -> R.string.result_update
                            }
                        )
                    )
                }
            }
            TextButton(
                onClick = onEditParameters,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) { Text(stringResource(editLabelRes), color = palette.primary) }
        }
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

/** Calcul direct en cours (météo, puis calcul) : indicateur linéaire, pas de formulaire affiché. */
@Composable
internal fun CalculatingContent(onBack: () -> Unit) {
    SubScreen(titleRes = R.string.result_title, onBack = onBack) {
        LinearProgressIndicator(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )
        Text(
            stringResource(R.string.result_calculating),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .padding(top = 16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

/** Bandeau du formulaire quand la séance de l'accueil ne peut pas être calculée telle quelle (CA3c). */
@Composable
internal fun IntervalsIncompleteNotice(ftpNeeded: Boolean, unsupportedSport: String?) {
    val palette = LocalFuelPalette.current
    Surface(
        color = palette.belowTargetContainer,
        contentColor = palette.belowTarget,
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

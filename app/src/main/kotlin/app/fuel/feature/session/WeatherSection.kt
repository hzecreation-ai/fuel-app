package app.fuel.feature.session

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.fuel.R
import java.time.ZoneId

/** Actions météo de l'écran Nouvelle séance (ticket 011) ; vides par défaut (aperçus, tests de la saisie). */
data class WeatherActions(
    val attributionUrl: String? = null,
    val onFetch: () -> Unit = {},
    val onPermissionDenied: () -> Unit = {},
    val onDismiss: () -> Unit = {}
)

private const val LOCATION_PERMISSION = Manifest.permission.ACCESS_COARSE_LOCATION

private fun Context.hasCoarseLocation(): Boolean =
    ContextCompat.checkSelfPermission(this, LOCATION_PERMISSION) == PackageManager.PERMISSION_GRANTED

/**
 * Indicateur « permission déjà demandée » (sans donnée personnelle) : seul moyen de distinguer un premier appui d'un
 * refus définitif, `shouldShowRequestPermissionRationale` valant `false` dans les deux cas.
 */
private const val PERMISSION_PREFS = "weather_permission"
private const val KEY_LOCATION_ASKED = "location_asked"

private fun Context.wasLocationAsked(): Boolean =
    getSharedPreferences(PERMISSION_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_LOCATION_ASKED, false)

private fun Context.markLocationAsked() =
    getSharedPreferences(PERMISSION_PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_LOCATION_ASKED, true) }

/**
 * Bouton « Récupérer la météo » : au premier appui, explication puis demande de la permission **approximative**
 * (jamais la précise, jamais en arrière-plan). Échec ⇒ message non bloquant, la saisie manuelle reste possible.
 * [enabled] à `false` pendant le calcul (BUG-054) : bouton et actions du message inactifs.
 */
@Composable
internal fun WeatherFetchSection(weather: WeatherFetch, actions: WeatherActions, enabled: Boolean = true) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var showRationale by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        context.markLocationAsked()
        if (granted) actions.onFetch() else actions.onPermissionDenied()
    }
    val loading = weather == WeatherFetch.Loading
    OutlinedButton(
        onClick = {
            when {
                context.hasCoarseLocation() -> actions.onFetch()

                // Refus définitif (déjà demandée, plus de justification proposée par le système) : directement le
                // message avec « Autoriser dans les réglages », sans repasser par l'explication (R8).
                context.wasLocationAsked() &&
                    activity?.shouldShowRequestPermissionRationale(LOCATION_PERMISSION) == false ->
                    actions.onPermissionDenied()

                else -> showRationale = true
            }
        },
        enabled = enabled && !loading,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Text(stringResource(if (loading) R.string.weather_fetching else R.string.weather_fetch))
    }
    if (weather is WeatherFetch.Failed) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp)) {
                Text(stringResource(weather.failure.messageRes), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (weather.failure == WeatherFailure.PERMISSION_DENIED) {
                        TextButton(
                            onClick = { context.openAppSettings() },
                            enabled = enabled,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(stringResource(R.string.weather_open_settings))
                        }
                    }
                    TextButton(
                        onClick = actions.onDismiss,
                        enabled = enabled,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.weather_dismiss))
                    }
                }
            }
        }
    }
    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text(stringResource(R.string.weather_rationale_title)) },
            text = { Text(stringResource(R.string.weather_rationale_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showRationale = false
                    launcher.launch(LOCATION_PERMISSION)
                }) { Text(stringResource(R.string.weather_rationale_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { showRationale = false }) {
                    Text(stringResource(R.string.weather_rationale_cancel))
                }
            }
        )
    }
}

/** Attribution exigée par la licence CC BY 4.0 d'Open-Meteo, affichée quand les valeurs viennent du service. */
@Composable
internal fun WeatherAttribution(
    url: String?,
    outdated: Boolean = false,
    window: ForecastWindow? = null,
    durationOnly: Boolean = false
) {
    val label = stringResource(R.string.weather_attribution)
    val text = buildAnnotatedString {
        if (url == null) {
            append(label)
        } else {
            withLink(
                LinkAnnotation.Url(
                    url,
                    TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))
                )
            ) { append(label) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val summary = when {
            outdated && durationOnly -> stringResource(R.string.weather_duration_changed)

            outdated -> stringResource(R.string.weather_departure_changed)

            window != null -> window.summary(ZoneId.systemDefault()).let { s ->
                if (s.humidity == null) {
                    stringResource(R.string.weather_window_no_humidity, s.from, s.to, s.temperatures)
                } else {
                    stringResource(R.string.weather_window, s.from, s.to, s.temperatures, s.humidity)
                }
            } + " " + stringResource(R.string.weather_window_means)

            else -> stringResource(R.string.weather_forecast_filled)
        }
        Text(summary, style = MaterialTheme.typography.bodyMedium)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

private fun Context.openAppSettings() {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // Réglages introuvables (appareil atypique) : le message reste affiché, saisie manuelle possible.
    }
}

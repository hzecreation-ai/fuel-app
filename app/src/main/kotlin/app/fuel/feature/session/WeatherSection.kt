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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.fuel.R
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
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
 * Échec qui rend la prévision indisponible (hors ligne, service, position, horizon) : titre « Météo indisponible :
 * saisis-la » au-dessus de la cause (ticket 075). Les messages qui demandent une action sur la saisie (heure de départ
 * manquante, départ ou durée modifiés pendant la récupération) n'ont pas ce titre.
 */
internal fun WeatherFailure.makesWeatherUnavailable(): Boolean = when (this) {
    WeatherFailure.START_TIME_NEEDED,
    WeatherFailure.DEPARTURE_CHANGED,
    WeatherFailure.DURATION_CHANGED -> false

    WeatherFailure.PERMISSION_DENIED,
    WeatherFailure.NO_LOCATION,
    WeatherFailure.NO_NETWORK,
    WeatherFailure.TIMEOUT,
    WeatherFailure.OUT_OF_RANGE,
    WeatherFailure.PAST_START,
    WeatherFailure.NO_FORECAST,
    WeatherFailure.SERVICE -> true
}

/**
 * Météo de la saisie en bloc connecté (ticket 075, spécifications §3.3) : « Récupérer la météo » (si le service et la
 * position sont branchés, [fetchAvailable]) avec son état, puis les champs ([fields]) et la source des valeurs
 * ([source] : attribution Open-Meteo, saisie à la main ou valeurs par défaut).
 *
 * Chargement : seulement le bouton grisé « Récupération de la météo… », sans repère supplémentaire (BUG-158, décision
 * du porteur) ; les champs restent affichés dessous, rien ne bouge quand la météo arrive. Échec : bloc jaune « Météo
 * indisponible : saisis-la » + cause, non bloquant (la saisie manuelle reste possible). [enabled] à `false` pendant le
 * calcul (BUG-054).
 */
@Composable
internal fun WeatherBlock(
    weather: WeatherFetch,
    fetchAvailable: Boolean,
    actions: WeatherActions,
    enabled: Boolean,
    fields: @Composable () -> Unit,
    source: @Composable () -> Unit
) {
    SegmentedGroup {
        if (fetchAvailable) {
            SegmentedBlock(SegmentPosition.First) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                    modifier = Modifier.padding(FuelDimens.blockPadding)
                ) {
                    WeatherFetchState(weather, actions, enabled)
                }
            }
        }
        SegmentedBlock(if (fetchAvailable) SegmentPosition.Last else SegmentPosition.Single) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier.padding(FuelDimens.blockPadding)
            ) {
                fields()
                source()
            }
        }
    }
}

/**
 * Bouton « Récupérer la météo » : au premier appui, explication puis demande de la permission **approximative**
 * (jamais la précise, jamais en arrière-plan). Échec ⇒ message non bloquant, la saisie manuelle reste possible.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeatherFetchState(weather: WeatherFetch, actions: WeatherActions, enabled: Boolean) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var showRationale by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        context.markLocationAsked()
        if (granted) actions.onFetch() else actions.onPermissionDenied()
    }
    val loading = weather == WeatherFetch.Loading
    FuelButton(
        text = stringResource(if (loading) R.string.weather_fetching else R.string.weather_fetch),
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
        variant = FuelButtonVariant.Tonal,
        size = FuelButtonSize.Large,
        modifier = Modifier.fillMaxWidth()
    )
    if (weather is WeatherFetch.Failed) {
        val failure = weather.failure
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            InfoBlock(
                variant = InfoBlockVariant.Warning,
                title = stringResource(R.string.weather_unavailable_title).takeIf { failure.makesWeatherUnavailable() },
                text = stringResource(failure.messageRes)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
                if (failure == WeatherFailure.PERMISSION_DENIED) {
                    FuelButton(
                        text = stringResource(R.string.weather_open_settings),
                        onClick = { context.openAppSettings() },
                        enabled = enabled,
                        variant = FuelButtonVariant.Text,
                        size = FuelButtonSize.Medium
                    )
                }
                FuelButton(
                    text = stringResource(R.string.weather_dismiss),
                    onClick = actions.onDismiss,
                    enabled = enabled,
                    variant = FuelButtonVariant.Text,
                    size = FuelButtonSize.Medium
                )
            }
        }
    }
    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text(stringResource(R.string.weather_rationale_title)) },
            text = { Text(stringResource(R.string.weather_rationale_text)) },
            confirmButton = {
                DialogButtons(
                    confirmText = stringResource(R.string.weather_rationale_continue),
                    onConfirm = {
                        showRationale = false
                        launcher.launch(LOCATION_PERMISSION)
                    },
                    dismissText = stringResource(R.string.weather_rationale_cancel),
                    onDismiss = { showRationale = false }
                )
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
    val palette = LocalFuelPalette.current
    val text = buildAnnotatedString {
        if (url == null) {
            append(label)
        } else {
            withLink(
                LinkAnnotation.Url(
                    url,
                    TextLinkStyles(SpanStyle(color = palette.accentText, textDecoration = TextDecoration.Underline))
                )
            ) { append(label) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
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
        Text(text, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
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

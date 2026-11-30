package app.fuel.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.feature.profile.labelRes
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.shortLabelRes
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CARD_SHAPE = RoundedCornerShape(16.dp)
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.FRANCE)

/** Section « Séances à venir (Intervals.icu) » : états de la maquette 022, séances en bandeau de vignettes (026). */
@Composable
internal fun UpcomingSection(ui: UpcomingUi, actions: HomeActions, today: LocalDate) {
    val palette = LocalFuelPalette.current
    if (!ui.connected) {
        ConnectRow(actions.onConnect)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            SectionHeading(R.string.upcoming_title)
            Text(
                stringResource(R.string.upcoming_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
        UpcomingStates(ui, onConnect = actions.onConnect, onRetry = actions.onRefresh) {
            UpcomingStrip(ui.items, today, actions.onOpen, actions.onSeeAll)
        }
    }
}

/**
 * États d'une liste de séances à venir connectée, communs à l'accueil et à la liste « Choisir une séance
 * Intervals.icu » de Nouvelle séance (ticket 036, CA3) : bandeau d'erreur (hors ligne, clé refusée, service), vignettes
 * fantômes pendant le premier chargement, texte « aucune séance », sinon [content] (les séances). À placer dans une
 * colonne ; le cas « non connecté » est [ConnectRow].
 */
@Composable
internal fun UpcomingStates(
    ui: UpcomingUi,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    content: @Composable () -> Unit
) {
    ui.error?.let { ErrorBanner(it, ui, onConnect, onRetry) }
    when {
        !ui.loaded && ui.error == null -> LoadingSkeletons()
        ui.loaded && ui.items.isEmpty() && ui.error == null -> EmptyState()
        ui.items.isEmpty() -> Unit
        else -> content()
    }
}

/** « Connecter Intervals.icu » (accueil et liste de Nouvelle séance, ticket 036) : ouvre Réglages › Intervals.icu. */
@Composable
internal fun ConnectRow(onConnect: () -> Unit) {
    val palette = LocalFuelPalette.current
    val title = stringResource(R.string.upcoming_connect)
    val help = stringResource(R.string.upcoming_connect_help)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CARD_SHAPE)
            .clickable(role = Role.Button, onClick = onConnect)
            .clearAndSetSemantics {
                contentDescription = "$title $help"
                role = Role.Button
                onClick { onConnect().let { true } }
            }
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        IntervalsLogo(Modifier.size(20.dp))
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, color = palette.primary, fontWeight = FontWeight.Medium)
            Text(help, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        }
    }
}

@Composable
private fun ErrorBanner(error: UpcomingError, ui: UpcomingUi, onConnect: () -> Unit, onRetry: () -> Unit) {
    val palette = LocalFuelPalette.current
    val message = when (error) {
        UpcomingError.OFFLINE -> ui.lastUpdateMillis?.takeIf { ui.loaded }?.let { millis ->
            stringResource(
                R.string.upcoming_offline_cached,
                TIME_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
            )
        } ?: stringResource(R.string.upcoming_offline_empty)

        UpcomingError.UNAUTHORIZED -> stringResource(R.string.upcoming_unauthorized)

        UpcomingError.OTHER -> stringResource(R.string.upcoming_error)
    }
    Surface(
        color = palette.skeleton,
        contentColor = palette.onSurface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            if (error == UpcomingError.UNAUTHORIZED) {
                TextButton(onClick = onConnect, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.upcoming_check_key), color = palette.primary)
                }
            } else {
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.upcoming_retry), color = palette.primary)
                }
            }
        }
    }
}

@Composable
private fun LoadingSkeletons() {
    val palette = LocalFuelPalette.current
    val label = stringResource(R.string.upcoming_loading)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.clearAndSetSemantics { contentDescription = label }
    ) {
        repeat(MAX_STRIP_TILES) {
            Box(
                Modifier
                    .size(width = 112.dp, height = 88.dp)
                    .clip(CARD_SHAPE)
                    .background(palette.skeleton)
            )
        }
    }
}

@Composable
private fun EmptyState() {
    // Décision du porteur (30/11, ticket 038) : texte seul, sans lien « Nouvelle séance » (bouton en fin d'accueil).
    Text(stringResource(R.string.upcoming_empty), color = LocalFuelPalette.current.onSurface)
}

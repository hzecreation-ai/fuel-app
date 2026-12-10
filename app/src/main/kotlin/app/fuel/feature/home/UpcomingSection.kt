package app.fuel.feature.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.repository.UpcomingError
import app.fuel.ui.components.ErrorBanner
import app.fuel.ui.components.LoadingBlock
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.FRANCE)

/**
 * Modèles de ravito (RAV-2 CA3) en liste segmentée : l'appui sur un modèle ouvre « Nouvelle séance » pré-remplie,
 * comme l'ancien bouton « Nouvelle séance avec ce modèle » (même action, même libellé lu).
 */
@Composable
internal fun TemplatesSection(templates: List<PlanTemplateWithItems>, onNewSession: (PlanTemplateWithItems) -> Unit) {
    if (templates.isEmpty()) return
    SectionHeader(title = stringResource(R.string.home_templates_title))
    SegmentedGroup {
        templates.forEachIndexed { index, template ->
            val action = stringResource(R.string.home_template_new_session_for, template.template.name)
            val details = stringResource(template.template.sport.labelRes()) + " · " +
                durationText(template.template.durationMin)
            SegmentedItem(
                title = template.template.name,
                position = SegmentPosition.of(index, templates.size),
                subtitle = details,
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = "$action. $details"
                    role = Role.Button
                    onClick { onNewSession(template).let { true } }
                },
                trailing = { ChevronIcon() },
                onClick = { onNewSession(template) }
            )
        }
    }
}

/**
 * États d'une liste de séances à venir connectée, communs à l'accueil et à la liste « Choisir une séance
 * Intervals.icu » de Nouvelle séance (ticket 036, CA3) : bandeau d'erreur (hors ligne, clé refusée, service), lignes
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
    UpcomingErrorBanner(ui, onConnect, onRetry)
    when {
        !ui.loaded && ui.error == null -> UpcomingLoading()

        ui.loaded && ui.items.isEmpty() && ui.error == null -> Text(
            stringResource(R.string.upcoming_empty),
            style = MaterialTheme.typography.bodyLarge,
            color = LocalFuelPalette.current.onSurface
        )

        ui.items.isEmpty() -> Unit

        else -> content()
    }
}

/**
 * « Connecter Intervals.icu » (accueil et liste de Nouvelle séance, ticket 036) : ligne segmentée avec le logo, qui
 * ouvre Réglages › Intervals.icu. Lue d'un seul tenant.
 */
@Composable
internal fun ConnectRow(onConnect: () -> Unit) {
    val title = stringResource(R.string.upcoming_connect)
    val help = stringResource(R.string.upcoming_connect_help)
    SegmentedItem(
        title = title,
        position = SegmentPosition.Single,
        subtitle = help,
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = "$title $help"
            role = Role.Button
            onClick { onConnect().let { true } }
        },
        leading = { IntervalsLogo(Modifier.size(FuelDimens.icon)) },
        trailing = { ChevronIcon() },
        onClick = onConnect
    )
}

/**
 * Bandeau d'erreur d'Intervals.icu (§2 `ErrorBanner`) : hors ligne (avec l'heure de la liste gardée), clé refusée
 * (« Vérifier la clé » ouvre les réglages), connexion expirée (« Se reconnecter » ouvre les réglages, ticket 054),
 * service indisponible (« Réessayer »). Rien sans erreur.
 */
@Composable
internal fun UpcomingErrorBanner(ui: UpcomingUi, onConnect: () -> Unit, onRetry: () -> Unit) {
    val error = ui.error ?: return
    val message = when (error) {
        UpcomingError.OFFLINE -> ui.lastUpdateMillis?.takeIf { ui.loaded }?.let { millis ->
            stringResource(
                R.string.upcoming_offline_cached,
                TIME_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
            )
        } ?: stringResource(R.string.upcoming_offline_empty)

        UpcomingError.UNAUTHORIZED -> stringResource(R.string.upcoming_unauthorized)

        // Ticket 054, CA10 : jeton OAuth refusé, plus aucun appel automatique.
        UpcomingError.EXPIRED -> stringResource(R.string.upcoming_expired)

        UpcomingError.OTHER -> stringResource(R.string.upcoming_error)
    }
    if (error.isAccessRefused) {
        // BUG-146 : le bouton ouvre Réglages › Intervals.icu, il ne relance rien : engrenage des réglages.
        ErrorBanner(
            message,
            onRetry = onConnect,
            retryLabel = stringResource(
                if (error == UpcomingError.EXPIRED) R.string.upcoming_reconnect else R.string.upcoming_check_key
            ),
            actionIcon = error.actionIcon()
        )
    } else {
        ErrorBanner(
            message,
            onRetry = onRetry,
            retryLabel = stringResource(R.string.upcoming_retry),
            actionIcon = error.actionIcon()
        )
    }
}

/** Pictogramme du bouton : engrenage pour « Vérifier la clé » (ouvre les réglages, BUG-146), sinon flèche. */
internal fun UpcomingError.actionIcon(): Int =
    if (isAccessRefused) R.drawable.ic_tab_settings else R.drawable.ic_kit_retry

/** Lignes fantômes du premier chargement (§2 `LoadingBlock`), annoncées « Chargement des séances ». */
@Composable
internal fun UpcomingLoading() {
    val label = stringResource(R.string.upcoming_loading)
    Box(Modifier.clearAndSetSemantics { contentDescription = label }) { LoadingBlock() }
}

@Composable
internal fun ChevronIcon() {
    Icon(
        painterResource(R.drawable.ic_kit_chevron_right),
        // Décoratif : la ligne entière est le bouton.
        contentDescription = null,
        tint = LocalFuelPalette.current.onSurfaceVariant,
        modifier = Modifier.size(FuelDimens.icon)
    )
}

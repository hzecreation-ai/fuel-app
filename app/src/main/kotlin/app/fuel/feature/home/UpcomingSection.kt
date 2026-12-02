package app.fuel.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.feature.profile.labelRes
import app.fuel.ui.components.ErrorBanner
import app.fuel.ui.components.LoadingBlock
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.WeekStrip
import app.fuel.ui.components.WeekStripDay
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.FRANCE)

/**
 * Section « Cette semaine » de l'accueil (ticket 064, §3.2) : titre et « Tout voir » ([showSeeAll]), bande de la
 * semaine ([days], interactive : un appui sur un jour fait défiler jusqu'à ses séances, décision du porteur du
 * 01/12/2026), puis les séances à venir en liste segmentée qui commence par le jour ([rows]). États d'Intervals.icu :
 * « Connecter Intervals.icu » sans clé, lignes fantômes au premier chargement ; le bandeau d'erreur est sous le titre
 * de l'accueil ([UpcomingErrorBanner]). [onRowPlaced] donne la position de chaque ligne (cible du défilement).
 */
@Composable
internal fun HomeWeekSection(
    rows: List<WeekRow>,
    days: List<WeekStripDay>,
    showWeek: Boolean,
    ui: UpcomingUi,
    actions: HomeActions,
    appActions: AppRowActions,
    today: LocalDate,
    selected: LocalDate?,
    onDayClick: (LocalDate) -> Unit,
    onRowPlaced: (index: Int, coordinates: LayoutCoordinates) -> Unit
) {
    val connected = ui.available && ui.connected
    val firstLoading = connected && !ui.loaded && ui.error == null
    // BUG-137 : profil d'intensité d'une séance enregistrée depuis Intervals.icu, pris dans son événement.
    val steps = remember(ui.items) { stepsBySavedSession(ui.items) }
    if (showWeek || firstLoading) {
        SectionHeader(
            title = stringResource(R.string.home_week_title),
            actionLabel = stringResource(R.string.upcoming_see_all).takeIf { connected },
            actionDescription = stringResource(R.string.upcoming_see_all_description),
            onAction = actions.onSeeAll.takeIf { connected }
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
        if (showWeek) {
            WeekStrip(days = days, today = today, selected = selected, onDayClick = onDayClick)
        }
        if (rows.isNotEmpty()) {
            SegmentedGroup {
                rows.forEachIndexed { index, row ->
                    val position = SegmentPosition.of(index, rows.size)
                    val placed = Modifier.onGloballyPositioned { onRowPlaced(index, it) }
                    Box(placed) {
                        when (row) {
                            is WeekRow.App -> AppRow(
                                row,
                                position,
                                appActions,
                                today,
                                segments = steps[row.planned.session.id].orEmpty()
                            )

                            is WeekRow.Intervals -> IntervalsRow(
                                item = row.item,
                                position = position,
                                today = today,
                                time = row.time,
                                onClick = { actions.onOpen(row.item) }
                            )
                        }
                    }
                }
            }
        }
        if (firstLoading) UpcomingLoading()
        if (ui.available && !ui.connected) ConnectRow(actions.onConnect)
    }
}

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
 * (« Vérifier la clé » ouvre les réglages), service indisponible (« Réessayer »). Rien sans erreur.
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

        UpcomingError.OTHER -> stringResource(R.string.upcoming_error)
    }
    if (error == UpcomingError.UNAUTHORIZED) {
        ErrorBanner(message, onRetry = onConnect, retryLabel = stringResource(R.string.upcoming_check_key))
    } else {
        ErrorBanner(message, onRetry = onRetry, retryLabel = stringResource(R.string.upcoming_retry))
    }
}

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

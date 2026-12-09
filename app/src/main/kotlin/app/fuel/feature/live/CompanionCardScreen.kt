package app.fuel.feature.live

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.db.entity.SessionDetails
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.CompanionStop
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.EmptyState
import app.fuel.ui.components.KeepScreenOn
import app.fuel.ui.components.LoadingBlock
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SubScreen
import app.fuel.ui.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil

private val CARD_CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Hauteur minimale d'une ligne d'arrêt (maquette 084-a § 4 : 76 dp). */
private val STOP_ROW_MIN_HEIGHT = 76.dp

/** Carte accompagnateur (ticket 084-g) branchée sur son ViewModel. */
@Composable
fun CompanionCardRoute(viewModel: CompanionCardViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CompanionCardScreen(state, onBack)
}

/**
 * Carte accompagnateur (ticket 084-g, CA6 ; maquette 084-a § 4) : **toujours en thème clair** (lecture en plein
 * soleil, capture lisible partout), écran maintenu allumé. Titre, départ · arrêts · fin, légende des modes (boisson
 * tendue, gel dans la combinaison), une ligne par arrêt (heure d'horloge, temps de nage, quantités, glucides), totaux.
 * Aucune case ni bouton « pris » : l'appli prescrit.
 */
@Composable
fun CompanionCardScreen(state: CompanionCardUi, onBack: () -> Unit, zone: ZoneId = ZoneId.systemDefault()) {
    KeepScreenOn()
    FuelTheme(darkTheme = false) {
        SubScreen(titleRes = R.string.companion_title, onBack = onBack) {
            val details = state.details
            when {
                !state.loaded -> LoadingBlock()
                details == null -> EmptyState(stringResource(R.string.schedule_not_found))
                state.stops.isEmpty() -> EmptyState(stringResource(R.string.companion_empty))
                else -> CompanionCardContent(details, state.stops, zone)
            }
        }
    }
}

@Composable
private fun CompanionCardContent(details: SessionDetails, stops: List<CompanionStop>, zone: ZoneId) {
    val session = details.session
    val palette = LocalFuelPalette.current
    val clock = { ms: Long -> CARD_CLOCK.format(Instant.ofEpochMilli(ms).atZone(zone)) }
    val name = session.originName?.takeIf { it.isNotBlank() } ?: stringResource(session.sport.labelRes())
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)) {
        Column {
            Text(
                name,
                style = FuelTheme.textStyles.figureSmall,
                modifier = Modifier
                    .padding(top = FuelDimens.gridUnit)
                    .semantics { heading() }
            )
            Text(
                stringResource(
                    R.string.companion_subtitle,
                    clock(CompanionPlanModel.departureMs(session)),
                    pluralStringResource(R.plurals.companion_stops, stops.size, stops.size),
                    clock(CompanionPlanModel.endMs(session))
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onSurfaceVariant
            )
        }
        Legend(stops)
        // Glucides à une décimale (« 32,5 g ») : la colonne de droite s'élargit et la colonne du contenu coupait
        // « mL » ; toutes les lignes passent alors en disposition empilée, comme à grande police. BUG-210 : de même dès
        // qu'une boisson est tendue (« 250 mL » ne tient pas dans la colonne du milieu, même à glucides entiers).
        val stacked = NutrientKit.usesInlineLayout(LocalDensity.current.fontScale) ||
            CompanionPlanModel.hasDecimalCarbs(stops) || CompanionPlanModel.hasDrink(stops)
        SegmentedGroup {
            stops.forEachIndexed { index, stop ->
                StopRow(
                    stop,
                    clock(CompanionPlanModel.wallMs(session, stop.offsetSec)),
                    SegmentPosition.of(index, stops.size),
                    stacked
                )
            }
        }
        val resources = LocalResources.current
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
            modifier = Modifier.padding(bottom = FuelDimens.blockGap)
        ) {
            Text(
                CompanionTexts.total(resources, stops),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                if (CompanionPlanModel.realTimes(session)) {
                    stringResource(R.string.companion_real_times, clock(CompanionPlanModel.departureMs(session)))
                } else {
                    stringResource(R.string.companion_planned_times)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
            Text(
                stringResource(R.string.companion_screenshot),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
    }
}

/** Légende des modes, une fois en haut, seulement pour les modes présents dans le plan. */
@Composable
private fun Legend(stops: List<CompanionStop>) {
    val drink = stops.any { it.drinkMl > 0.0 }
    val gel = stops.any { it.gels > 0.0 }
    if (!drink && !gel) return
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        if (drink) LegendLine(R.drawable.ic_product_bottle, stringResource(R.string.companion_legend_drink))
        if (gel) LegendLine(R.drawable.ic_product_gel, stringResource(R.string.companion_legend_gel))
    }
}

@Composable
private fun LegendLine(@DrawableRes icon: Int, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
    ) {
        // Décoratif : le mot est écrit à côté.
        ModeIcon(icon, null)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ModeIcon(@DrawableRes icon: Int, description: String?) {
    Icon(
        painterResource(icon),
        contentDescription = description,
        tint = LocalFuelPalette.current.tertiary,
        modifier = Modifier.size(FuelDimens.icon)
    )
}

/** Une ligne d'arrêt : heure (36 sp) et temps de nage ; quantités (22 sp) ; glucides à droite. */
@Composable
private fun StopRow(stop: CompanionStop, time: String, position: SegmentPosition, stacked: Boolean) {
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    val timeBlock: @Composable () -> Unit = {
        Column {
            Text(time, style = FuelTheme.textStyles.figureMedium)
            Text(
                stringResource(
                    R.string.companion_after,
                    SessionFormat.duration(resources, stop.offsetSec / SECONDS_PER_MINUTE)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
    }
    val carbsBlock: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.End) {
            Text(
                CompanionTexts.carbs(LocalResources.current, stop.carbsG),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.End
            )
            Text(
                stringResource(R.string.companion_carbs_label),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
        }
    }
    val padding = Modifier
        .fillMaxWidth()
        .heightIn(min = STOP_ROW_MIN_HEIGHT)
        .padding(horizontal = FuelDimens.blockPadding, vertical = FuelDimens.targetGap)
    SegmentedBlock(position, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        if (stacked) {
            // Police agrandie, glucides décimaux ou boisson : heure et glucides sur une ligne, contenu dessous (aucun mot coupé).
            Column(padding, verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f)) { timeBlock() }
                    carbsBlock()
                }
                StopContents(stop)
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = padding
            ) {
                timeBlock()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
                    StopContents(stop)
                }
                carbsBlock()
            }
        }
    }
}

/** Contenu d'un arrêt : boisson, gels, autres produits par leur nom ; à défaut, le libellé de la prise. */
@Composable
internal fun StopContents(
    stop: CompanionStop,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleLarge
) {
    if (!stop.described) {
        Text(stop.label, style = style)
        return
    }
    if (stop.drinkMl > 0.0) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
        ) {
            ModeIcon(R.drawable.ic_product_bottle, stringResource(R.string.companion_legend_drink))
            Text(CompanionTexts.drink(LocalResources.current, stop.drinkMl), style = style)
        }
    }
    if (stop.gels > 0.0) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
        ) {
            ModeIcon(R.drawable.ic_product_gel, stringResource(R.string.companion_legend_gel))
            Text(
                pluralStringResource(
                    R.plurals.companion_gels,
                    ceil(stop.gels).toInt(),
                    SessionFormat.number(stop.gels, 1)
                ),
                style = style
            )
        }
    }
    stop.others.forEach { other ->
        Text(
            CompanionTexts.other(LocalResources.current, other),
            style = style
        )
    }
}

private const val SECONDS_PER_MINUTE = 60.0

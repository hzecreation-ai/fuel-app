package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.engine.multisport.MultisportLeg
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ChoiceGroupDefaults
import app.fuel.ui.components.EmptyState
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.StatusPillState
import app.fuel.ui.iconRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette
import app.fuel.ui.ui
import kotlin.math.roundToLong

/*
 * « Composer le ravito » d'un triathlon (ticket 085-d2, maquette 085 § 3, décision n° 4 du porteur) : sélecteur
 * Vélo · bidon / Course · flasque, phrase « Ce que tu emportes… » et segment sans glucides.
 */

/** Options du sélecteur : 64 dp au moins (maquette 085 § 3). */
private val SegmentOptionMinHeight = 64.dp

/** Nom court du segment dans le sélecteur : « Vélo », « Course ». */
@StringRes
internal fun MultisportLeg.fuelingLabelRes(): Int = when (this) {
    MultisportLeg.RUN -> R.string.fueling_tri_segment_run
    else -> R.string.fueling_tri_segment_bike
}

/** Pastille d'état d'un segment : couleur + icône + mot. */
internal fun SegmentStatus.pill(): Pair<StatusPillState, Int> = when (this) {
    SegmentStatus.IN_TARGET -> StatusPillState.InTarget to R.string.fueling_tri_in_target_pill

    SegmentStatus.TO_COMPOSE -> StatusPillState.ToCompose to R.string.fueling_tri_to_compose_pill

    // BUG-217 : plan composé hors de la cible : jaune « à surveiller » ; les jauges du segment disent laquelle.
    SegmentStatus.OFF_TARGET -> StatusPillState.Warning to R.string.fueling_tri_off_target_pill

    SegmentStatus.NO_CARBS -> StatusPillState.Neutral to R.string.fueling_tri_no_carbs_pill

    SegmentStatus.NOTHING -> StatusPillState.Neutral to R.string.fueling_tri_nothing_pill
}

/**
 * Sélecteur des segments (choix unique, sémantique de boutons radio) : par option, icône du sport, nom du segment, nom
 * du contenant lu dans le catalogue des sports (`Sport.container`, jamais écrit selon le nom du sport) et pastille de
 * l'état du plan. La natation n'y figure pas (ni prise ni contenant).
 */
@Composable
internal fun SegmentSelector(
    segments: List<SegmentFueling>,
    selected: MultisportLeg?,
    onSelect: (MultisportLeg) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.targetGap)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(FuelShapes.gapConnected)
    ) {
        segments.forEachIndexed { index, segment ->
            SegmentOption(
                segment = segment,
                selected = segment.leg == selected,
                shape = optionShape(index, segments.size, segment.leg == selected),
                onClick = { onSelect(segment.leg) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SegmentOption(
    segment: SegmentFueling,
    selected: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalFuelPalette.current
    val (container, content) = if (selected) {
        palette.primaryContainer to palette.onContainerAccent
    } else {
        palette.surfaceContainer to palette.onSurface
    }
    val label = stringResource(segment.leg.fuelingLabelRes())
    val containerName = segment.sport.ui.container?.let { stringResource(it.name) }
    val (pillState, pillText) = segment.status.pill()
    val status = stringResource(pillText)
    val description = stringResource(
        R.string.fueling_tri_segment_description,
        label,
        containerName.orEmpty(),
        status
    )
    Column(
        modifier = modifier
            .heightIn(min = SegmentOptionMinHeight)
            .clip(shape)
            .background(container)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = FuelDimens.gridUnit * 2, vertical = FuelDimens.gridUnit * 2),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)
        ) {
            // Décoratives : le nom du segment porte le sens ; la coche double la couleur de l'option choisie.
            Icon(
                painterResource(segment.sport.iconRes()),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(FuelDimens.icon)
            )
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = content)
                if (containerName != null) {
                    Text(containerName, style = MaterialTheme.typography.bodyMedium, color = content)
                }
            }
            if (selected) {
                Icon(
                    painterResource(R.drawable.ic_kit_check),
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier
                        .size(FuelDimens.iconInBadge)
                        .testTag(ChoiceGroupDefaults.CHECK_TAG)
                )
            }
        }
        StatusPill(pillState, status)
    }
}

/** Option choisie aux coins pleins ; sinon extrémités du groupe arrondies, coins intérieurs serrés (`ChoiceGroup`). */
private fun optionShape(index: Int, count: Int, selected: Boolean): RoundedCornerShape {
    if (selected) return RoundedCornerShape(FuelShapes.radiusOuter)
    val start = if (index == 0) FuelShapes.radiusOuter else FuelShapes.radiusInner
    val end = if (index == count - 1) FuelShapes.radiusOuter else FuelShapes.radiusInner
    return RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
}

/** « Ce que tu emportes sur le vélo · 1 h 15 » / « … pour la course · 52 min ». */
@Composable
internal fun CarryText(segment: SegmentFueling) {
    val resources = LocalResources.current
    val duration = SessionFormat.duration(resources, segment.durationMinutes)
    Text(
        stringResource(
            if (segment.leg == MultisportLeg.RUN) R.string.fueling_tri_carry_run else R.string.fueling_tri_carry_bike,
            duration
        ),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = FuelDimens.blockGap)
    )
}

/**
 * Segment sans glucides (course d'un triathlon court…), rien à composer (revue PO des points du 085-d1, point 1) : l'eau
 * du segment reste chiffrée, « selon ta soif » ; « Rien à emporter… » seulement si eau **et** sodium valent 0.
 */
@Composable
internal fun NothingToCompose(segment: SegmentFueling) {
    val run = segment.leg == MultisportLeg.RUN
    val message = if (segment.status == SegmentStatus.NO_CARBS) {
        stringResource(
            if (run) R.string.fueling_tri_run_nothing else R.string.fueling_tri_bike_nothing,
            SessionFormat.number(segment.waterTotalMl.roundToLong().toDouble())
        )
    } else {
        stringResource(if (run) R.string.fueling_tri_run_nothing_at_all else R.string.fueling_tri_bike_nothing_at_all)
    }
    EmptyState(message = message, modifier = Modifier.padding(top = FuelDimens.blockGap))
}

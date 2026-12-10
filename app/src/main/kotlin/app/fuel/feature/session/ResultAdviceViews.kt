package app.fuel.feature.session

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.domain.SessionCalculation
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.iconRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

// Résultat d'une séance sans prise pendant et conseils avant / après (ticket 084-f, maquette 084-a § 2). Tout ce qui
// est affiché vient du résultat du moteur, via ResultScreenModel et ResultAdviceTexts.kt.

private val DuringBadgeSize: Dp = 56.dp
private val DuringIconSize: Dp = 28.dp
private val AdviceBadgeSize: Dp = 36.dp
private val AdviceIconSize: Dp = 20.dp
private val AdviceRowMinHeight: Dp = 56.dp

/**
 * Bloc « Pendant » à la place du totem (maquette 084-a § 2) : pastille tonale avec l'icône du sport, « Pendant la
 * séance », « Rien à prendre », la raison et, en piscine, « 0 g glucides · 0 mL eau · 0 mg sodium ». Lu d'un bloc.
 */
@Composable
internal fun NothingDuringBlock(
    calculation: SessionCalculation,
    reason: NothingDuringReason,
    modifier: Modifier = Modifier
) {
    val palette = LocalFuelPalette.current
    val resources = LocalResources.current
    SegmentedGroup(modifier) {
        SegmentedBlock(SegmentPosition.Single, hero = true, modifier = Modifier.semantics(mergeDescendants = true) {}) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockPadding),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
            ) {
                TonalBadge(calculation.request.sport.iconRes(), DuringBadgeSize, DuringIconSize)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)) {
                    Text(
                        stringResource(R.string.result_during_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.result_nothing_during),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(reason.text(resources, calculation), style = MaterialTheme.typography.bodyLarge)
                    if (ResultScreenModel.showsZeroTargets(calculation)) {
                        Text(
                            zeroTargetsText(resources, calculation),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Listes « Avant » puis « Après » (CA2), seulement les lignes rendues par le moteur. */
@Composable
internal fun AdviceSections(calculation: SessionCalculation) {
    AdviceSection(R.string.result_advice_before, ResultScreenModel.beforeRows(calculation), calculation)
    AdviceSection(R.string.result_advice_after, ResultScreenModel.afterRows(calculation), calculation)
}

/**
 * Une liste (titre de section, lignes de 56 dp au moins : pastille tonale et icône, moment en gras, action dessous) ;
 * chaque ligne est lue d'un bloc, le moment avant l'action.
 */
@Composable
private fun AdviceSection(@StringRes title: Int, rows: List<AdviceRow>, calculation: SessionCalculation) {
    if (rows.isEmpty()) return
    val resources = LocalResources.current
    val palette = LocalFuelPalette.current
    SectionHeader(title)
    SegmentedGroup {
        rows.forEachIndexed { index, row ->
            SegmentedBlock(
                SegmentPosition.of(index, rows.size),
                modifier = Modifier.semantics(mergeDescendants = true) {}
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockPadding),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = AdviceRowMinHeight)
                        .padding(horizontal = FuelDimens.blockPadding, vertical = FuelDimens.targetGap)
                ) {
                    TonalBadge(row.iconRes(), AdviceBadgeSize, AdviceIconSize)
                    Column(Modifier.weight(1f)) {
                        Text(
                            row.moment(resources, calculation),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            row.action(resources, calculation),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Pastille tonale (citron, ambre réservé aux prises) avec une icône décorative. */
@Composable
internal fun TonalBadge(@DrawableRes icon: Int, size: Dp, iconSize: Dp) {
    val palette = LocalFuelPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.primaryContainer)
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = palette.onContainerAccent,
            modifier = Modifier.size(iconSize)
        )
    }
}

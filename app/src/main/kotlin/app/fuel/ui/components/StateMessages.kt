package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/**
 * État vide (§2) : grande forme tonale de 116 dp (pictogramme facultatif), phrase, action facultative. La forme est
 * décorative. Hypothèse : forme aux coins du bloc héros en attendant les formes de nutriment (ticket 059), qui
 * pourront la remplacer par [illustration].
 */
@Composable
fun EmptyState(
    message: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    illustration: (@Composable () -> Unit)? = null
) {
    val palette = LocalFuelPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
        modifier = modifier
            .fillMaxWidth()
            .padding(FuelDimens.blockPadding)
    ) {
        if (illustration != null) {
            illustration()
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(FuelDimens.nutrientBadgeXLarge)
                    .background(palette.primaryContainer, FuelShapes.hero)
            ) {
                if (icon != null) {
                    Icon(
                        painterResource(icon),
                        contentDescription = null,
                        tint = palette.onContainerAccent,
                        modifier = Modifier.size(FuelDimens.nutrientBadgeXSmall)
                    )
                }
            }
        }
        Text(message, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            FuelButton(text = actionLabel, onClick = onAction, variant = FuelButtonVariant.Tonal)
        }
    }
}

/**
 * Bandeau d'erreur (§2) : fond `errorContainer`, icône, phrase, « Réessayer » facultatif. Le reste de l'écran reste
 * utilisable. Annoncé à son apparition (zone dynamique polie). [actionIcon] : pictogramme du bouton, flèche
 * circulaire par défaut ; une action qui n'est pas un nouvel essai porte le sien ou aucun (BUG-146 : « Vérifier la
 * clé » ouvre les réglages, engrenage).
 */
@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    retryLabel: String = stringResource(R.string.kit_retry),
    @DrawableRes actionIcon: Int? = R.drawable.ic_kit_retry
) {
    val palette = LocalFuelPalette.current
    Surface(
        shape = FuelShapes.outer,
        color = palette.errorContainer,
        contentColor = palette.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(GapMedium),
            modifier = Modifier.padding(FuelDimens.blockPadding)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    painterResource(R.drawable.ic_kit_error),
                    contentDescription = null,
                    tint = palette.onErrorContainer,
                    modifier = Modifier.size(FuelDimens.icon)
                )
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = GapLarge)
                )
            }
            if (onRetry != null) {
                FuelButton(
                    text = retryLabel,
                    onClick = onRetry,
                    variant = FuelButtonVariant.Outline,
                    size = FuelButtonSize.Medium,
                    icon = actionIcon,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

/**
 * Chargement (§2) : blocs fantômes aux dimensions des lignes à venir ([rows] lignes connectées de 56 dp), pas de
 * sablier plein écran. Annoncé « Chargement en cours ».
 */
@Composable
fun LoadingBlock(modifier: Modifier = Modifier, rows: Int = DEFAULT_LOADING_ROWS) {
    val palette = LocalFuelPalette.current
    val label = stringResource(R.string.kit_loading)
    SegmentedGroup(
        modifier.semantics(mergeDescendants = true) {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        }
    ) {
        repeat(rows) { index ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(FuelDimens.listItemMin)
                    .background(
                        palette.surfaceContainerHighest,
                        SegmentLayout.shape(SegmentPosition.of(index, rows), hero = false)
                    )
            )
        }
    }
}

/** Nombre de lignes fantômes par défaut (§3.4 : « 3 lignes fantômes »). */
const val DEFAULT_LOADING_ROWS: Int = 3

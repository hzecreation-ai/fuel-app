package app.fuel.feature.history

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/** Taille des émoticônes du ressenti : lisibles à 32 dp en clair, en sombre et en plein soleil (ticket 034). */
internal val FEELING_ICON_SIZE: Dp = FuelDimens.gridUnit * 8

/**
 * Émoticône d'un niveau du ressenti, au trait, dans une seule couleur de la palette. Décorative : le libellé est
 * toujours écrit à côté, la couleur ne porte jamais seule l'information.
 */
@Composable
internal fun FeelingIcon(
    @DrawableRes res: Int,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = FEELING_ICON_SIZE
) {
    Icon(painterResource(res), contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** Libellé affiché pour une question d'un ressenti enregistré : niveau, ancienne échelle ou « Non noté ». */
@Composable
internal fun FeelingDisplay.valueText(): String = when (this) {
    is FeelingDisplay.Level -> stringResource(scale.labelRes(value) ?: R.string.feeling_not_rated)
    is FeelingDisplay.LegacyComfort -> stringResource(legacyComfortLabelRes(value) ?: R.string.feeling_not_rated)
    is FeelingDisplay.NotRated -> stringResource(R.string.feeling_not_rated)
}

/** Nom de la question, précisé « (ancienne échelle) » pour un ancien confort digestif. */
@Composable
internal fun FeelingDisplay.captionText(): String {
    val name = stringResource(scale.shortNameRes)
    return if (this is FeelingDisplay.LegacyComfort) stringResource(R.string.feeling_legacy_caption, name) else name
}

@DrawableRes
private fun FeelingDisplay.iconRes(): Int? = (this as? FeelingDisplay.Level)?.let { scale.iconRes(it.value) }

/**
 * Ressenti de la fiche (ticket 071, §3.12) : trois tuiles connectées « émoticône / Effort / Difficile », chacune lue
 * d'un seul tenant (« Effort : Difficile »), jamais de note chiffrée. Au-delà de 130 % de police, les tuiles
 * s'empilent (une par ligne) pour qu'aucun mot ne soit coupé.
 * Avec [onEdit] (ticket 099), chaque tuile ouvre la modification du ressenti.
 */
@Composable
internal fun FeelingTiles(feedback: FeedbackEntity, modifier: Modifier = Modifier, onEdit: (() -> Unit)? = null) {
    val items = FeelingDisplay.of(feedback)
    val stacked = NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)
    if (stacked) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FuelShapes.gapConnected)) {
            items.forEachIndexed { index, item ->
                FeelingTile(
                    item,
                    tileShape(index, items.size, vertical = true),
                    inline = true,
                    onEdit = onEdit,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        Row(
            modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(FuelShapes.gapConnected)
        ) {
            items.forEachIndexed { index, item ->
                FeelingTile(
                    item,
                    tileShape(index, items.size, vertical = false),
                    inline = false,
                    onEdit = onEdit,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

/** Coins d'une tuile : extrémités du groupe arrondies (24 dp), coins intérieurs serrés (8 dp). */
private fun tileShape(index: Int, count: Int, vertical: Boolean): RoundedCornerShape {
    val outer = FuelShapes.radiusOuter
    val inner = FuelShapes.radiusInner
    val first = if (index == 0) outer else inner
    val last = if (index == count - 1) outer else inner
    return if (vertical) {
        RoundedCornerShape(topStart = first, topEnd = first, bottomEnd = last, bottomStart = last)
    } else {
        RoundedCornerShape(topStart = first, bottomStart = first, topEnd = last, bottomEnd = last)
    }
}

/**
 * Une tuile du ressenti. Sans réponse (ticket 099) : contour de visage neutre et « — », lue « Effort : non
 * renseigné ». Avec [onEdit], la tuile entière est un bouton (cible ≥ 48 dp) qui ouvre la modification du ressenti,
 * action lue « Modifier le ressenti » ; ses textes restent lus d'un seul tenant.
 */
@Composable
private fun FeelingTile(
    item: FeelingDisplay,
    shape: RoundedCornerShape,
    inline: Boolean,
    onEdit: (() -> Unit)?,
    modifier: Modifier
) {
    val palette = LocalFuelPalette.current
    val caption = item.captionText()
    val notRated = item is FeelingDisplay.NotRated
    val value = if (notRated) stringResource(R.string.feeling_not_filled_value) else item.valueText()
    val spoken = if (notRated) stringResource(R.string.feeling_not_filled) else value
    val description = stringResource(R.string.feeling_value, caption, spoken)
    val editLabel = stringResource(R.string.record_feedback_edit)
    val align = if (inline) TextAlign.Start else TextAlign.Center
    val content: @Composable () -> Unit = {
        val icon: @Composable () -> Unit = {
            val res = if (notRated) R.drawable.ic_feeling_none else item.iconRes()
            when {
                res == null -> Spacer(Modifier.size(FEELING_ICON_SIZE))
                notRated -> FeelingIcon(res, palette.onSurfaceVariant)
                else -> FeelingIcon(res, palette.accentText)
            }
        }
        val texts: @Composable () -> Unit = {
            Text(
                caption,
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
                textAlign = align
            )
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (notRated) FontWeight.Normal else FontWeight.Bold,
                color = if (notRated) palette.onSurfaceVariant else palette.onSurface,
                textAlign = align
            )
        }
        // Les textes sont lus par la description de la tuile, pas une seconde fois.
        if (inline) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .padding(FuelDimens.blockGap)
            ) {
                icon()
                Column { texts() }
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit),
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .padding(vertical = FuelDimens.blockGap, horizontal = FuelDimens.targetGap)
            ) {
                icon()
                texts()
            }
        }
    }
    if (onEdit != null) {
        Surface(
            onClick = onEdit,
            shape = shape,
            color = palette.surfaceContainer,
            contentColor = palette.onSurface,
            // En tête de chaîne : remplace l'action du clic sans libellé posée par la surface.
            modifier = modifier.semantics {
                contentDescription = description
                role = Role.Button
                onClick(label = editLabel) {
                    onEdit()
                    true
                }
            },
            content = content
        )
    } else {
        Surface(
            shape = shape,
            color = palette.surfaceContainer,
            contentColor = palette.onSurface,
            modifier = modifier.clearAndSetSemantics { contentDescription = description },
            content = content
        )
    }
}

/**
 * Ressenti d'une ligne de l'historique (§3.11) : les trois réponses en mots (« Difficile · Forte · Gêne légère »),
 * chacune lue avec sa question (« Effort : Difficile »). Les mots passent à la ligne entre deux réponses. Une question
 * sans réponse affiche « — » (lue « non renseigné »), comme la fiche (ticket 099).
 */
@Composable
internal fun FeelingStrip(feedback: FeedbackEntity, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    val items = FeelingDisplay.of(feedback)
    FlowRow(modifier = modifier, itemVerticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { index, item ->
            val caption = stringResource(item.scale.shortNameRes)
            // Ticket 099 (revue) : même marque « — » que la fiche pour une question sans réponse, lue « non renseigné ».
            val value = when (item) {
                is FeelingDisplay.LegacyComfort -> stringResource(R.string.feeling_legacy_caption, item.valueText())
                is FeelingDisplay.NotRated -> stringResource(R.string.feeling_not_filled_value)
                else -> item.valueText()
            }
            val spoken = if (item is FeelingDisplay.NotRated) stringResource(R.string.feeling_not_filled) else value
            val description = stringResource(R.string.feeling_value, caption, spoken)
            val separator = if (index < items.lastIndex) SEPARATOR else ""
            Text(
                value + separator,
                style = MaterialTheme.typography.bodyMedium,
                color = if (item is FeelingDisplay.NotRated) palette.onSurfaceVariant else palette.onSurface,
                modifier = Modifier.clearAndSetSemantics { contentDescription = description }
            )
        }
    }
}

/** Séparateur entre deux réponses (espace insécable avant le point médian : il ne commence jamais une ligne). */
private const val SEPARATOR = " · "

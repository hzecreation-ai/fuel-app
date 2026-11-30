package app.fuel.feature.history

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.ui.theme.LocalFuelPalette

/** Taille des émoticônes du ressenti : lisibles à 32 dp en clair, en sombre et en plein soleil (ticket 034). */
internal val FEELING_ICON_SIZE: Dp = 32.dp

/**
 * Émoticône (ou pictogramme d'estomac) d'un niveau du ressenti, au trait, dans une seule couleur de la palette
 * validée (vert sapin, ou sa couleur « sur » quand la tuile est choisie). Décorative : le libellé est toujours écrit
 * à côté, la couleur ne porte jamais seule l'information.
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
 * Ressenti de la fiche de séance (ticket 034) : une ligne par question, émoticône + nom de la question + libellé
 * (jamais de note chiffrée), lue d'un seul tenant (« Effort : Difficile »).
 */
@Composable
internal fun FeelingRows(feedback: FeedbackEntity) {
    val palette = LocalFuelPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FeelingDisplay.of(feedback).forEach { item ->
            val caption = item.captionText()
            val value = item.valueText()
            val description = stringResource(R.string.feeling_value, caption, value)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = description }
            ) {
                val icon = item.iconRes()
                if (icon != null) FeelingIcon(icon, palette.primary) else Spacer(Modifier.size(FEELING_ICON_SIZE))
                Column {
                    Text(caption, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                    Text(
                        value,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (item is FeelingDisplay.NotRated) FontWeight.Normal else FontWeight.Medium,
                        color = if (item is FeelingDisplay.NotRated) palette.onSurfaceVariant else palette.onSurface
                    )
                }
            }
        }
    }
}

/**
 * Ressenti d'une ligne de l'historique (ticket 034) : trois colonnes égales « Effort / émoticône / Difficile », lues
 * « Effort : Difficile ». La digestion est toujours écrite en clair.
 */
@Composable
internal fun FeelingStrip(feedback: FeedbackEntity, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        FeelingDisplay.of(feedback).forEach { item ->
            // Colonnes alignées : nom court de la question ; « (ancienne échelle) » suit la valeur.
            val caption = stringResource(item.scale.shortNameRes)
            val value = if (item is FeelingDisplay.LegacyComfort) {
                stringResource(R.string.feeling_legacy_caption, item.valueText())
            } else {
                item.valueText()
            }
            val description = stringResource(R.string.feeling_value, caption, value)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .weight(1f)
                    .clearAndSetSemantics { contentDescription = description }
            ) {
                Text(
                    caption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                val icon = item.iconRes()
                if (icon != null) FeelingIcon(icon, palette.primary) else Spacer(Modifier.size(FEELING_ICON_SIZE))
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (item is FeelingDisplay.NotRated) FontWeight.Normal else FontWeight.Medium,
                    color = if (item is FeelingDisplay.NotRated) palette.onSurfaceVariant else palette.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

package app.fuel.ui.components

import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelMotion
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette

/**
 * Jauge en forme de nutriment (ticket 059, §2) : la forme se remplit par le bas, niveau = réalisé ÷ cible plafonné à
 * 100 % ([NutrientKit.level]). Dedans : le chiffre et « / cible », dessinés deux fois et découpés au niveau pour
 * rester lisibles sur la partie pleine comme sur la partie vide. En haut à droite : l'icône de l'état. Dessous : le
 * nom du nutriment et la phrase d'état. À l'état `Above`, la forme à 115 % déborde derrière (liseré).
 * Le niveau monte ou descend en 300 ms, sans animation si « Supprimer les animations » est actif. Au-delà de 130 %
 * de police : une ligne (jauge 56 sans texte, nom, « 1 000 / 1 500 mL », phrase d'état).
 *
 * @param value réalisé, mis en forme par l'appelant (ex. « 1 000 »).
 * @param targetValue cible, mise en forme par l'appelant (ex. « 1 500 »).
 * @param statusText phrase d'état fournie par l'appelant (« Manque 500 mL ») : le composant ne décide pas de la
 *   tolérance.
 */
@Composable
fun ShapeGauge(
    nutrient: Nutrient,
    realized: Double,
    target: Double,
    state: GaugeState,
    value: String,
    targetValue: String,
    unit: String,
    statusText: String,
    modifier: Modifier = Modifier
) {
    val visual = NutrientKit.gaugeVisual(realized, target, state)
    val level by animateFloatAsState(
        targetValue = visual.level,
        animationSpec = tween(FuelMotion.duration(FuelMotion.FILL_MS, rememberAnimatorScale())),
        label = "gaugeLevel"
    )
    val colors = gaugeColors(LocalFuelPalette.current, state)
    val statusColor = if (state == GaugeState.Empty) {
        LocalFuelPalette.current.onSurfaceVariant
    } else {
        stateColor(LocalFuelPalette.current, state)
    }
    val figure = NutrientKit.widenThousands(value)
    val targetFigure = NutrientKit.widenThousands(targetValue)
    val name = stringResource(nutrient.labelRes())

    if (NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.blockGap)
        ) {
            GaugeShape(nutrient, FuelDimens.nutrientBadgeMedium, level, visual.overflow, colors) {}
            Column(Modifier.weight(1f, fill = false)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = stringResource(R.string.gauge_inline_values, figure, targetFigure, unit),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FuelDimens.gridUnit)
                ) {
                    if (state != GaugeState.Empty) StateIcon(state, statusColor)
                    Text(statusText, style = MaterialTheme.typography.labelLarge, color = statusColor)
                }
            }
        }
        return
    }

    Column(modifier = modifier.width(FuelDimens.gauge), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            GaugeShape(nutrient, FuelDimens.gauge, level, visual.overflow, colors) { color ->
                GaugeFigures(figure, targetFigure, unit, color)
            }
            if (state != GaugeState.Empty) StateDot(state, Modifier.align(Alignment.TopEnd))
        }
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = FuelDimens.targetGap)
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelLarge,
            color = statusColor,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Forme de la jauge : forme débordante à 115 % derrière (état `Above`), piste, remplissage par le bas, puis le
 * contenu dessiné deux fois : couleur de la piste au-dessus du niveau, couleur du remplissage en dessous. Seule la
 * première copie est dans l'arbre d'accessibilité.
 */
@Composable
private fun GaugeShape(
    nutrient: Nutrient,
    size: Dp,
    level: Float,
    overflow: Boolean,
    colors: GaugeColors,
    content: @Composable (color: Color) -> Unit
) {
    val shape = NutrientShape.of(nutrient)
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .size(size)
            .drawBehind {
                if (overflow) {
                    val rimSize = this.size * FuelDimens.GAUGE_RIM_RATIO
                    val outline = shape.createOutline(rimSize, layoutDirection, density)
                    translate(
                        left = (this.size.width - rimSize.width) / 2f,
                        top = (this.size.height - rimSize.height) / 2f
                    ) { drawOutline(outline, colors.rim) }
                }
            }
            .clip(shape)
            .background(colors.track)
            .drawBehind {
                val top = this.size.height * (1f - level)
                drawRect(colors.fill, topLeft = Offset(0f, top), size = Size(this.size.width, this.size.height - top))
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(bottom = this.size.height * (1f - level)) { this@drawWithContent.drawContent() }
                }
        ) { content(colors.onTrack) }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clearAndSetSemantics {}
                .drawWithContent {
                    clipRect(top = this.size.height * (1f - level)) { this@drawWithContent.drawContent() }
                }
        ) { content(colors.onFill) }
    }
}

/** Chiffre du réalisé et « / cible unité » dessous. */
@Composable
private fun GaugeFigures(figure: String, targetFigure: String, unit: String, color: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = FuelDimens.targetGap)
    ) {
        FitFigure(figure, FuelTheme.textStyles.figureSmall, color)
        Text(
            text = stringResource(R.string.gauge_target, targetFigure, unit),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Échelle d'animation du système : 0 si « Supprimer les animations » est actif (§1.7). */
@Composable
private fun rememberAnimatorScale(): Float {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
}

package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette

/** Tailles du badge de nutriment (§1.5) : pictogramme en 36, 44, 56 ; chiffre et unité en 92, 116. */
enum class NutrientBadgeSize(val shapeSize: Dp, val showsFigure: Boolean) {
    XSmall(FuelDimens.nutrientBadgeXSmall, false),
    Small(FuelDimens.nutrientBadgeSmall, false),
    Medium(FuelDimens.nutrientBadgeMedium, false),
    Large(FuelDimens.nutrientBadgeLarge, true),
    XLarge(FuelDimens.nutrientBadgeXLarge, true)
}

/**
 * Badge de nutriment (ticket 059, §2) : la forme du nutriment et son contenu (chiffre + unité en 92 / 116 dp,
 * pictogramme en 36 / 44 / 56 dp), avec le **mot** du nutriment toujours dessous (ou à côté en présentation en ligne).
 * Au-delà de 130 % de police, la forme repasse à 36 dp avec son pictogramme et « Glucides — 75 g/h » s'écrit à côté.
 *
 * Le nom et la légende prennent la couleur de contenu du parent (`LocalContentColor`), qui garantit leur contraste.
 *
 * @param value chiffre déjà mis en forme par l'appelant (ex. « 1 500 ») ; ignoré pour un badge à pictogramme.
 * @param unit unité du chiffre (ex. « mL/h »).
 * @param state état de la variante [NutrientBadgeVariant.State] (couleur + icône + mot).
 * @param caption phrase sous le nom (ex. « au total ») ; pour un badge d'état, le mot de l'état par défaut.
 * @param showName `false` quand le mot du nutriment est déjà écrit juste à côté par l'appelant (titre de section du
 *   détail du calcul, ticket 065) : la forme reste seule, avec son chiffre s'il y en a un.
 * @param showStateWord `false` quand l'appelant écrit lui-même le mot de l'état à côté (cumuls de la séance en cours,
 *   ticket 068 : « OK », « En retard ») : l'icône d'état reste dans la forme, sans légende par défaut.
 */
@Composable
fun NutrientBadge(
    nutrient: Nutrient,
    modifier: Modifier = Modifier,
    variant: NutrientBadgeVariant = NutrientBadgeVariant.Tonal,
    size: NutrientBadgeSize = NutrientBadgeSize.Medium,
    value: String? = null,
    unit: String? = null,
    state: GaugeState? = null,
    caption: String? = null,
    showName: Boolean = true,
    showStateWord: Boolean = true
) {
    val colors = badgeColors(LocalFuelPalette.current, variant, state)
    val shownState = state.takeIf { variant.showsState && it != GaugeState.Empty }
    val name = stringResource(nutrient.labelRes())
    val legend = caption ?: shownState?.takeIf { showStateWord }?.let { stringResource(it.wordRes()) }
    val figure = value?.let(NutrientKit::widenThousands)
    if (NutrientKit.usesInlineLayout(LocalDensity.current.fontScale)) {
        val inlineUnit = unit?.let(NutrientKit::unbreakableUnit)
        val valueText = figure?.let {
            if (inlineUnit != null) stringResource(R.string.nutrient_value_unit, it, inlineUnit) else it
        }
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)
        ) {
            BadgeShape(nutrient, NutrientBadgeSize.XSmall.shapeSize, colors.container) {
                BadgePictogram(nutrient, shownState, colors.icon, NutrientBadgeSize.XSmall.shapeSize)
            }
            val label = when {
                !showName -> valueText
                valueText != null -> stringResource(R.string.nutrient_badge_inline, name, valueText)
                else -> name
            }
            if (label != null || legend != null) {
                Column(Modifier.weight(1f, fill = false)) {
                    if (label != null) Text(text = label, style = MaterialTheme.typography.titleSmall)
                    if (legend != null) Text(legend, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        return
    }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            BadgeShape(nutrient, size.shapeSize, colors.container) {
                if (size.showsFigure && figure != null) {
                    BadgeFigure(figure, unit, size, colors)
                } else {
                    BadgePictogram(nutrient, shownState, colors.icon, size.shapeSize)
                }
            }
            if (shownState != null && size.showsFigure && variant == NutrientBadgeVariant.State) {
                StateDot(shownState, Modifier.align(Alignment.TopEnd))
            }
        }
        if (showName) {
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = FuelDimens.gridUnit)
            )
        }
        if (legend != null) {
            Text(
                text = legend,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = size.shapeSize.coerceAtLeast(FuelDimens.gauge))
            )
        }
    }
}

/** Forme pleine d'un nutriment, contenu centré. */
@Composable
internal fun BadgeShape(nutrient: Nutrient, size: Dp, color: Color, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(NutrientShape.of(nutrient))
            .background(color)
    ) { content() }
}

/** Chiffre (réduit automatiquement jusqu'à `figureDay`, jamais tronqué) et unité plus petite dessous. */
@Composable
private fun BadgeFigure(figure: String, unit: String?, size: NutrientBadgeSize, colors: BadgeColors) {
    val styles = FuelTheme.textStyles
    val style = if (size == NutrientBadgeSize.XLarge) styles.figureLarge else styles.figureMedium
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = FuelDimens.targetGap)
    ) {
        FitFigure(figure, style, colors.figure)
        if (unit != null) {
            Text(
                text = unit,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.unit,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** Chiffre sur une ligne, réduit jusqu'au plus petit style de chiffre plutôt que coupé (§2 : aucune ellipse). */
@Composable
internal fun FitFigure(figure: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = figure,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        autoSize = TextAutoSize.StepBased(
            minFontSize = FuelTheme.textStyles.figureDay.fontSize,
            maxFontSize = style.fontSize
        ),
        modifier = modifier
    )
}

/** Pictogramme du nutriment, ou icône de l'état pour un badge d'état. Décoratif : le mot est écrit à côté. */
@Composable
private fun BadgePictogram(nutrient: Nutrient, state: GaugeState?, tint: Color, shapeSize: Dp) {
    Icon(
        painter = painterResource(state?.iconRes() ?: nutrient.iconRes()),
        contentDescription = state?.let { stringResource(it.wordRes()) },
        tint = tint,
        modifier = Modifier.size(shapeSize * PICTOGRAM_FRACTION)
    )
}

/** Pastille ronde d'un état (couleur + icône), décrite par le mot de l'état. */
@Composable
internal fun StateDot(state: GaugeState, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(FuelDimens.statusPillHeight)
            .clip(FuelShapes.full)
            .background(stateColor(palette, state))
    ) {
        StateIcon(state, palette.gaugeFillText)
    }
}

/** Icône d'un état, décrite par son mot. */
@Composable
internal fun StateIcon(state: GaugeState, tint: Color, modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(state.iconRes()),
        contentDescription = stringResource(state.wordRes()),
        tint = tint,
        modifier = modifier.size(FuelDimens.iconInPill)
    )
}

/** Mot d'un état (aussi description de son icône). `Empty` n'a ni icône ni mot propre : celui de « sous la cible ». */
@StringRes
fun GaugeState.wordRes(): Int = when (this) {
    GaugeState.InTarget -> R.string.gauge_state_in_target
    GaugeState.Below, GaugeState.Empty -> R.string.gauge_state_below
    GaugeState.Above -> R.string.gauge_state_above
}

@DrawableRes
internal fun GaugeState.iconRes(): Int = when (this) {
    GaugeState.InTarget -> R.drawable.ic_kit_check
    GaugeState.Below, GaugeState.Empty -> R.drawable.ic_kit_arrow_down
    GaugeState.Above -> R.drawable.ic_kit_arrow_up
}

/** Part de la forme occupée par le pictogramme. */
private const val PICTOGRAM_FRACTION = 0.5f

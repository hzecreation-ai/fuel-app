package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/** Place d'une surface dans un groupe connecté (§2 `SegmentedGroup`). */
enum class SegmentPosition {
    First,
    Middle,
    Last,
    Single;

    companion object {
        /** Position de l'élément [index] parmi [count]. */
        fun of(index: Int, count: Int): SegmentPosition {
            require(count > 0 && index in 0 until count) { "index $index hors de 0 until $count" }
            return when {
                count == 1 -> Single
                index == 0 -> First
                index == count - 1 -> Last
                else -> Middle
            }
        }
    }
}

/** Règles de forme et de mise en page des groupes connectés (§1.4, §2). Pures, testées en JVM. */
internal object SegmentLayout {
    /** Place minimale laissée au texte avant que l'élément de fin passe sous le titre (§2). */
    val MinTextWidth: Dp = 96.dp

    /** Coins (haut, bas) : extérieurs 24 (36 en héros), intérieurs 8 (10 en héros). */
    fun radii(position: SegmentPosition, hero: Boolean): Pair<Dp, Dp> {
        val outer = if (hero) FuelShapes.radiusHero else FuelShapes.radiusOuter
        val inner = if (hero) FuelShapes.radiusInnerLarge else FuelShapes.radiusInner
        return when (position) {
            SegmentPosition.First -> outer to inner
            SegmentPosition.Middle -> inner to inner
            SegmentPosition.Last -> inner to outer
            SegmentPosition.Single -> outer to outer
        }
    }

    fun shape(position: SegmentPosition, hero: Boolean): RoundedCornerShape {
        val (top, bottom) = radii(position, hero)
        return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
    }

    /** Vrai si l'élément de fin doit passer sous le titre : il ne resterait pas [MinTextWidth] au texte. */
    fun trailingBelow(rowWidth: Int, leadingWidth: Int, trailingWidth: Int, gap: Int, minText: Int): Boolean {
        if (trailingWidth == 0) return false
        val leadingSpace = if (leadingWidth > 0) leadingWidth + gap else 0
        return rowWidth - leadingSpace - trailingWidth - gap < minText
    }
}

/** Groupe connecté : colonne de surfaces séparées de 4 dp. Les éléments donnent leur [SegmentPosition]. */
@Composable
fun SegmentedGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(FuelShapes.gapConnected), content = content)
}

/**
 * Surface d'un groupe connecté (§2, §1.6) : carte, conteneur tonal si [selected], dégradé vertical en sombre pour un
 * [hero], ombre douce en clair. Cliquable si [onClick] est donné (voile à l'appui, rôle bouton).
 */
@Composable
internal fun SegmentSurface(
    position: SegmentPosition,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    container: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val palette = LocalFuelPalette.current
    val shape = SegmentLayout.shape(position, hero)
    val color = container ?: if (selected) palette.primaryContainer else palette.surfaceContainer
    val contentColor = if (selected) palette.onPrimaryContainer else palette.onSurface
    val elevation = if (palette.isDark()) NoSpace else FuelDimens.blockElevationLight
    val gradient = hero && !selected && container == null && palette.isDark()
    val inner: @Composable () -> Unit = {
        val fill = if (gradient) Modifier.background(heroGradient(palette)) else Modifier
        Box(fill.alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA)) { content() }
    }
    val semanticsModifier = if (selected) modifier.semantics { this.selected = true } else modifier
    if (onClick != null) {
        // Ligne cliquable : annoncée comme bouton (CA2), libellé = textes de la ligne fusionnés.
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            color = color,
            contentColor = contentColor,
            shadowElevation = elevation,
            modifier = semanticsModifier
                .semantics { role = Role.Button }
                .fillMaxWidth(),
            content = inner
        )
    } else {
        Surface(
            shape = shape,
            color = color,
            contentColor = contentColor,
            shadowElevation = elevation,
            modifier = semanticsModifier.fillMaxWidth(),
            content = inner
        )
    }
}

/**
 * Dégradé du bloc héros en sombre (§1.6, `#1F252A` → `#15191D`), approché par les surfaces du thème : barre flottante
 * en haut, carte en bas (hypothèse : pas de jeton dédié).
 */
private fun heroGradient(palette: FuelPalette): Brush =
    Brush.verticalGradient(listOf(palette.surfaceContainerHigh, palette.surfaceContainer))

/**
 * Ligne d'un groupe connecté (§2 `SegmentedItem`) : début facultatif (jour, badge), titre (2 à 3 lignes au besoin),
 * sous-titre, fin facultative (pastille, chevron, bascule). L'élément de fin passe sous le titre s'il ne reste pas
 * 96 dp au texte. Hauteur ≥ 56 dp, marge 16.
 */
@Composable
fun SegmentedItem(
    title: String,
    position: SegmentPosition,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    hero: Boolean = false
) {
    SegmentSurface(
        position = position,
        modifier = modifier,
        hero = hero,
        selected = selected,
        enabled = enabled,
        onClick = onClick
    ) {
        SegmentRow(
            leading = leading,
            trailing = trailing,
            modifier = Modifier
                .heightIn(min = FuelDimens.listItemMin)
                .padding(horizontal = FuelDimens.blockPadding, vertical = GapLarge)
        ) {
            Column {
                Text(
                    title,
                    style = if (hero) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) LocalContentColor.current else LocalFuelPalette.current.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Surface libre d'un groupe connecté (ticket 063) : mêmes coins, fond et profondeur qu'un [SegmentedItem], contenu au
 * choix de l'écran (bloc héros de l'accueil : en-tête, badges de nutriment, pastilles). [tone] `Ravito` : conteneur
 * ambre (bandeau de la séance en cours), contenu en `onTertiaryContainer`. Cliquable si [onClick] est donné (ticket
 * 071 : ligne de l'historique ; l'appelant garantit alors la hauteur ≥ 56 dp et la marge intérieure).
 */
@Composable
fun SegmentedBlock(
    position: SegmentPosition,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    tone: SegmentTone = SegmentTone.Card,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val palette = LocalFuelPalette.current
    val ravito = tone == SegmentTone.Ravito
    SegmentSurface(
        position = position,
        modifier = modifier,
        hero = hero,
        container = if (ravito) palette.tertiaryContainer else null,
        onClick = onClick
    ) {
        if (ravito) {
            CompositionLocalProvider(LocalContentColor provides palette.onTertiaryContainer, content = content)
        } else {
            content()
        }
    }
}

/** Sens du fond d'un [SegmentedBlock] : carte (défaut) ou ravito (ambre). */
enum class SegmentTone { Card, Ravito }

/**
 * Ligne d'un groupe connecté au contenu libre (ticket 073 : nom, type, valeurs par unité et stock d'un produit ;
 * ticket 066 : ligne du plan du ravito avec son compteur) : mêmes surface, marges, hauteur minimale et règle de
 * l'élément de fin que la ligne à titre et sous-titre. Seule variante « contenu libre » du kit (BUG-125) : ne pas en
 * écrire une autre.
 */
@Composable
fun SegmentedItem(
    position: SegmentPosition,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    SegmentSurface(
        position = position,
        modifier = modifier,
        selected = selected,
        enabled = enabled,
        onClick = onClick
    ) {
        SegmentRow(
            leading = leading,
            trailing = trailing,
            modifier = Modifier
                .heightIn(min = FuelDimens.listItemMin)
                .padding(horizontal = FuelDimens.blockPadding, vertical = GapLarge)
        ) {
            Column(content = content)
        }
    }
}

/**
 * Pied d'action tonal d'un groupe connecté (« Proposer un plan », §2) : dernière surface, libellé et icône centrés,
 * rôle bouton, hauteur ≥ 56 dp.
 */
@Composable
fun SegmentedFooterAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    position: SegmentPosition = SegmentPosition.Last,
    hero: Boolean = false
) {
    val palette = LocalFuelPalette.current
    SegmentSurface(
        position = position,
        modifier = modifier,
        hero = hero,
        enabled = enabled,
        container = palette.primaryContainer,
        onClick = onClick
    ) {
        CompositionLocalProvider(LocalContentColor provides palette.onContainerAccent) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = FuelDimens.listItemMin)
                    .padding(horizontal = FuelDimens.blockPadding, vertical = GapMedium)
            ) {
                if (icon != null) {
                    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(FuelDimens.icon))
                    Spacer(Modifier.width(GapMedium))
                }
                Text(text, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/**
 * Ligne début / texte / fin. L'élément de fin est mesuré une fois avec toute la largeur après le début ; s'il ne
 * laisse pas 96 dp au texte (ni la largeur de son mot le plus long), il passe sous le texte, aligné sur lui.
 */
@Composable
internal fun SegmentRow(
    leading: (@Composable () -> Unit)?,
    trailing: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    text: @Composable () -> Unit
) {
    Layout(
        contents = listOf({ if (leading != null) leading() }, text, { if (trailing != null) trailing() }),
        modifier = modifier
    ) { (leadingMeasurables, textMeasurables, trailingMeasurables), constraints ->
        val gap = GapLarge.roundToPx()
        val verticalGap = GapMedium.roundToPx()
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val leadingPlaceables = leadingMeasurables.map { it.measure(loose) }
        val leadingWidth = leadingPlaceables.maxOfOrNull { it.width } ?: 0
        val afterLeading = (width - if (leadingWidth > 0) leadingWidth + gap else 0).coerceAtLeast(0)
        val trailingPlaceables = trailingMeasurables.map { it.measure(loose.copy(maxWidth = afterLeading)) }
        val trailingWidth = trailingPlaceables.maxOfOrNull { it.width } ?: 0
        val trailingHeight = trailingPlaceables.maxOfOrNull { it.height } ?: 0
        val below = SegmentLayout.trailingBelow(
            rowWidth = width,
            leadingWidth = leadingWidth,
            trailingWidth = trailingWidth,
            gap = gap,
            // Au moins 96 dp, et jamais moins que le mot le plus long du texte : à 200 %, « Minimum » ou
            // « mécanique » ne sont pas coupés en deux, la valeur passe dessous (QA 065).
            minText = maxOf(
                SegmentLayout.MinTextWidth.roundToPx(),
                textMeasurables.maxOfOrNull { it.minIntrinsicWidth(Constraints.Infinity) } ?: 0
            )
        )
        val textWidth = if (below || trailingWidth == 0) afterLeading else afterLeading - trailingWidth - gap
        val textPlaceables = textMeasurables.map {
            it.measure(Constraints(minWidth = textWidth.coerceAtLeast(0), maxWidth = textWidth.coerceAtLeast(0)))
        }
        val textHeight = textPlaceables.maxOfOrNull { it.height } ?: 0
        val leadingHeight = leadingPlaceables.maxOfOrNull { it.height } ?: 0
        val textBlockHeight = if (below && trailingWidth > 0) textHeight + verticalGap + trailingHeight else textHeight
        val contentHeight = maxOf(leadingHeight, textBlockHeight, if (below) 0 else trailingHeight)
        val height = contentHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
        val textX = if (leadingWidth > 0) leadingWidth + gap else 0
        layout(width, height) {
            leadingPlaceables.forEach { it.place(0, (height - it.height) / 2) }
            val textTop = (height - textBlockHeight) / 2
            textPlaceables.forEach { it.place(textX, textTop) }
            if (below) {
                trailingPlaceables.forEach { it.place(textX, textTop + textHeight + verticalGap) }
            } else {
                trailingPlaceables.forEach { it.place(width - it.width, (height - it.height) / 2) }
            }
        }
    }
}

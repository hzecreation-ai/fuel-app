package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import app.fuel.R
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelMotion
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/** Sens d'un bouton (§2 `FuelButton`) : jamais une couleur (ADR 009 R2). */
enum class FuelButtonVariant {
    /** Action principale : citron en sombre, charbon en clair. */
    Primary,

    /** Action secondaire sur conteneur tonal. */
    Tonal,

    /** Action neutre à contour. */
    Outline,

    /** Action destructrice : contour et libellé corail. Jamais citron. */
    Danger,

    /** Ravito et prises : ambre (seul usage de l'ambre). */
    Ravito,

    /** Lien d'action sans fond. */
    Text,

    /**
     * Action destructrice sans fond ni contour : libellé corail, jamais citron. Réservé aux boîtes de dialogue
     * ([DialogButtons], BUG-152) : « Supprimer », « Tout supprimer », « Remplacer mes données »…
     */
    DangerText
}

/** Hauteur d'un bouton (§1.5) : 48 (moyen), 56 (grand), 68 (géant, paire d'actions). */
enum class FuelButtonSize(val height: Dp) {
    Medium(FuelDimens.buttonMedium),
    Large(FuelDimens.buttonLarge),
    Giant(FuelDimens.buttonGiant)
}

/** Rôle d'un coin : extérieur (arrondi en pilule) ou intérieur (coin d'un groupe connecté, 10 → 16 dp à l'appui). */
internal enum class CornerRole { Outer, Inner }

/** Rôle des quatre coins d'un bouton (ordre de `RoundedCornerShape`). */
internal data class ButtonCorners(
    val topStart: CornerRole,
    val topEnd: CornerRole,
    val bottomEnd: CornerRole,
    val bottomStart: CornerRole
) {
    companion object {
        val Pill = ButtonCorners(CornerRole.Outer, CornerRole.Outer, CornerRole.Outer, CornerRole.Outer)
    }
}

/** Règles de forme et de mouvement des boutons (§1.4, §1.7). Pures, testées en JVM. */
internal object ButtonShapes {
    /** Rayon extérieur : demi-hauteur nominale (pilule), gardé si le bouton grandit (libellé sur 2 lignes). */
    fun outerRadius(size: FuelButtonSize): Dp = size.height / 2

    /** Rayon intérieur : 10 dp au repos, 16 dp à l'appui. */
    fun innerRadius(pressed: Boolean): Dp = if (pressed) FuelShapes.radiusBadge else FuelShapes.radiusInnerLarge

    fun radius(role: CornerRole, outer: Dp, inner: Dp): Dp = if (role == CornerRole.Outer) outer else inner

    /**
     * Animation d'appui : 150 ms, courbe standard ; immédiate si « Supprimer les animations » (échelle 0). Pour une
     * autre échelle, Compose applique lui-même l'échelle du système aux durées : on ne la multiplie pas ici.
     */
    fun pressSpec(animatorScale: Float): AnimationSpec<Dp> =
        if (FuelMotion.duration(FuelMotion.PRESS_MS, animatorScale) == 0) {
            snap()
        } else {
            tween(durationMillis = FuelMotion.PRESS_MS, easing = FastOutSlowInEasing)
        }
}

/**
 * Bouton du kit J (§2 `FuelButton`). Libellé sans limite de lignes ni ellipse : le bouton grandit en hauteur.
 * [loading] remplace le libellé par un indicateur sans changer la largeur, rend le bouton non cliquable et l'annonce
 * (« Chargement en cours »). [icon] est décoratif (le libellé suffit).
 */
@Composable
fun FuelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: FuelButtonVariant = FuelButtonVariant.Primary,
    size: FuelButtonSize = FuelButtonSize.Large,
    @DrawableRes icon: Int? = null,
    secondLine: String? = null,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    FuelButtonImpl(
        text = text,
        onClick = onClick,
        modifier = modifier,
        variant = variant,
        size = size,
        icon = icon,
        secondLine = secondLine,
        enabled = enabled,
        loading = loading,
        corners = ButtonCorners.Pill,
        labelStyle = null
    )
}

/** Style du libellé : `titleLarge` pour un bouton géant seul (§1.3), `titleSmall` sinon. */
@Composable
internal fun defaultLabelStyle(size: FuelButtonSize, secondLine: String?): TextStyle =
    if (size == FuelButtonSize.Giant && secondLine == null) {
        MaterialTheme.typography.titleLarge
    } else {
        MaterialTheme.typography.titleSmall
    }

/** Marge intérieure horizontale d'un bouton. */
internal val ButtonHorizontalPadding = GapLarge

/** Marge intérieure horizontale dans une paire (la moitié secondaire ne fait qu’un tiers de la largeur). */
internal val PairHorizontalPadding = GapMedium

@Composable
internal fun FuelButtonImpl(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    variant: FuelButtonVariant,
    size: FuelButtonSize,
    @DrawableRes icon: Int?,
    secondLine: String?,
    enabled: Boolean,
    loading: Boolean,
    corners: ButtonCorners,
    labelStyle: TextStyle?,
    horizontalPadding: Dp = ButtonHorizontalPadding
) {
    val palette = LocalFuelPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val inner by animateDpAsState(
        targetValue = ButtonShapes.innerRadius(pressed),
        animationSpec = ButtonShapes.pressSpec(animatorDurationScale()),
        label = "buttonPressCorner"
    )
    val outer = ButtonShapes.outerRadius(size)
    val shape = RoundedCornerShape(
        topStart = ButtonShapes.radius(corners.topStart, outer, inner),
        topEnd = ButtonShapes.radius(corners.topEnd, outer, inner),
        bottomEnd = ButtonShapes.radius(corners.bottomEnd, outer, inner),
        bottomStart = ButtonShapes.radius(corners.bottomStart, outer, inner)
    )
    val style = buttonStyle(variant, palette, loading)
    val loadingLabel = stringResource(R.string.kit_loading)
    val floating = if (LocalFloatingAction.current) {
        Modifier.shadow(FuelDimens.floatingElevation, shape, clip = false)
    } else {
        Modifier
    }
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = shape,
        colors = style.colors,
        border = style.border(enabled || loading),
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = GapMedium),
        interactionSource = interaction,
        modifier = modifier
            .then(floating)
            .heightIn(min = size.height)
            .semantics { if (loading) stateDescription = loadingLabel }
    ) {
        Box(contentAlignment = Alignment.Center) {
            // Le libellé reste mesuré (largeur conservée) et lu, mais invisible pendant le chargement.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.alpha(if (loading) 0f else 1f)
            ) {
                if (icon != null) {
                    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(FuelDimens.icon))
                    Spacer(Modifier.width(GapMedium))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text, style = labelStyle ?: defaultLabelStyle(size, secondLine), textAlign = TextAlign.Center)
                    if (secondLine != null) {
                        Text(
                            secondLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (enabled) style.secondLine else LocalContentColor.current,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(FuelDimens.icon),
                    color = LocalContentColor.current,
                    strokeWidth = FuelDimens.iconStroke
                )
            }
        }
    }
}

/** Couleurs et contour d'une variante, tirés de la palette du thème. */
internal class ButtonStyle(
    val colors: ButtonColors,
    val secondLine: Color,
    val borderColor: Color?,
    private val disabledBorderColor: Color
) {
    fun border(active: Boolean): BorderStroke? = borderColor?.let {
        BorderStroke(FuelDimens.iconStroke, if (active) it else disabledBorderColor)
    }
}

internal fun buttonStyle(variant: FuelButtonVariant, palette: FuelPalette, loading: Boolean): ButtonStyle {
    val (container, content) = when (variant) {
        FuelButtonVariant.Primary -> palette.primary to palette.onPrimary
        FuelButtonVariant.Tonal -> palette.primaryContainer to palette.onContainerAccent
        FuelButtonVariant.Outline -> Color.Transparent to palette.onSurface
        FuelButtonVariant.Danger -> Color.Transparent to palette.error
        FuelButtonVariant.Ravito -> palette.tertiary to palette.onTertiary
        FuelButtonVariant.Text -> Color.Transparent to palette.accentText
        FuelButtonVariant.DangerText -> Color.Transparent to palette.error
    }
    val filled = container != Color.Transparent
    val disabledContainer = when {
        loading -> container
        filled -> palette.onSurface.copy(alpha = DISABLED_CONTAINER_ALPHA)
        else -> Color.Transparent
    }
    val disabledContent = if (loading) content else palette.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
    val secondLine = when (variant) {
        FuelButtonVariant.Tonal -> palette.onContainerVariant
        else -> content
    }
    val border = when (variant) {
        FuelButtonVariant.Outline -> palette.onSurfaceVariant
        FuelButtonVariant.Danger -> palette.error
        else -> null
    }
    return ButtonStyle(
        colors = ButtonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = disabledContainer,
            disabledContentColor = disabledContent
        ),
        secondLine = secondLine,
        borderColor = border,
        disabledBorderColor = palette.outlineVariant
    )
}

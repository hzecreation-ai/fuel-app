package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.max
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes

/** Sens de l'action principale d'une paire (§2 `ActionPair`). */
enum class ActionPairPrimary(internal val variant: FuelButtonVariant) {
    Primary(FuelButtonVariant.Primary),
    Ravito(FuelButtonVariant.Ravito),
    Danger(FuelButtonVariant.Danger)
}

/** Sens de l'action secondaire : tonale par défaut ; `Danger` pour « Supprimer » + « Recalculer » (§3.3, §3.13). */
enum class ActionPairSecondary(internal val variant: FuelButtonVariant) {
    Tonal(FuelButtonVariant.Tonal),
    Danger(FuelButtonVariant.Danger)
}

/** Place de la paire : seule (pilule entière), ou base d'un bloc héros (coins du haut intérieurs). */
enum class ActionPairPlacement { Standalone, HeroBase }

/** Mesure d'un libellé dans la place qui lui revient en ligne (pixels). */
internal data class LabelFit(val lines: Int, val longestWord: Float, val available: Float)

/** Règles de mise en page de la paire (§2, CA3 du ticket 058). Pures, testées en JVM. */
internal object ActionPairLayout {
    /** Au-delà de 2 lignes, la paire s'empile. */
    const val MAX_LINES: Int = 2

    /** Part de la largeur : secondaire ≈ 1/3, principal ≈ 2/3. */
    const val SECONDARY_WEIGHT: Float = 1f
    const val PRIMARY_WEIGHT: Float = 2f

    /** Empile si un libellé dépasse 2 lignes ou si un de ses mots ne tient pas sur une ligne (aucun mot coupé). */
    fun shouldStack(labels: List<LabelFit>): Boolean =
        labels.any { it.lines > MAX_LINES || it.longestWord > it.available }

    /** Coins en ligne : (secondaire, principal). Sans secondaire, le principal est une pilule entière. */
    fun rowCorners(hasSecondary: Boolean, placement: ActionPairPlacement): Pair<ButtonCorners, ButtonCorners> {
        val top = if (placement == ActionPairPlacement.HeroBase) CornerRole.Inner else CornerRole.Outer
        if (!hasSecondary) {
            val alone = ButtonCorners(top, top, CornerRole.Outer, CornerRole.Outer)
            return alone to alone
        }
        val secondary = ButtonCorners(top, CornerRole.Inner, CornerRole.Inner, CornerRole.Outer)
        val primary = ButtonCorners(CornerRole.Inner, top, CornerRole.Outer, CornerRole.Inner)
        return secondary to primary
    }

    /** Coins empilés : secondaire en haut, principal en bas, chacun en pleine largeur. */
    fun stackCorners(placement: ActionPairPlacement): Pair<ButtonCorners, ButtonCorners> {
        val top = if (placement == ActionPairPlacement.HeroBase) CornerRole.Inner else CornerRole.Outer
        val secondary = ButtonCorners(top, top, CornerRole.Inner, CornerRole.Inner)
        val primary = ButtonCorners(CornerRole.Inner, CornerRole.Inner, CornerRole.Outer, CornerRole.Outer)
        return secondary to primary
    }

    /** Mots d'un libellé (pour vérifier qu'aucun n'est coupé). */
    fun words(text: String): List<String> = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
}

/**
 * Paire d'actions du kit J (§2 `ActionPair`) : pilule coupée en deux, secondaire à gauche (≈ 1/3), principal à droite
 * (≈ 2/3), écart 4. Sans [secondaryText], le principal occupe toute la pilule. Si un libellé dépasse 2 lignes (police
 * agrandie), les deux boutons s'empilent en pleine largeur, le principal en bas. [primaryDescription] et
 * [secondaryDescription] précisent une action dont le libellé seul est ambigu (ticket 063 : « Démarrer la séance : … »).
 */
@Composable
fun ActionPair(
    primaryText: String,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    primary: ActionPairPrimary = ActionPairPrimary.Primary,
    @DrawableRes primaryIcon: Int? = null,
    primarySecondLine: String? = null,
    primaryEnabled: Boolean = true,
    primaryLoading: Boolean = false,
    secondaryText: String? = null,
    onSecondary: () -> Unit = {},
    secondary: ActionPairSecondary = ActionPairSecondary.Tonal,
    secondarySecondLine: String? = null,
    secondaryEnabled: Boolean = true,
    size: FuelButtonSize = FuelButtonSize.Giant,
    placement: ActionPairPlacement = ActionPairPlacement.Standalone,
    primaryDescription: String? = null,
    secondaryDescription: String? = null
) {
    // Principal en `titleMedium`, secondaire en `titleSmall` (moitié étroite, cf. planche P1).
    val labelStyle = MaterialTheme.typography.titleMedium
    val secondaryStyle = MaterialTheme.typography.titleSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = FuelShapes.gapConnected
        val total = maxWidth - gap
        val primaryWidth = if (secondaryText == null) maxWidth else total * (2f / 3f)
        val iconSpace = if (primaryIcon != null) FuelDimens.icon + GapMedium else NoSpace
        val fits = buildList {
            add(fit(measurer, primaryText, labelStyle, primaryWidth - PairHorizontalPadding * 2 - iconSpace, density))
            if (secondaryText != null) {
                add(fit(measurer, secondaryText, secondaryStyle, total / 3f - PairHorizontalPadding * 2, density))
            }
        }
        val stacked = ActionPairLayout.shouldStack(fits)

        @Composable
        fun SecondaryButton(corners: ButtonCorners, buttonSize: FuelButtonSize, buttonModifier: Modifier) {
            FuelButtonImpl(
                text = secondaryText.orEmpty(),
                onClick = onSecondary,
                modifier = buttonModifier.described(secondaryDescription),
                variant = secondary.variant,
                size = buttonSize,
                icon = null,
                secondLine = secondarySecondLine,
                enabled = secondaryEnabled,
                loading = false,
                corners = corners,
                labelStyle = secondaryStyle,
                horizontalPadding = PairHorizontalPadding
            )
        }

        @Composable
        fun PrimaryButton(corners: ButtonCorners, buttonSize: FuelButtonSize, buttonModifier: Modifier) {
            FuelButtonImpl(
                text = primaryText,
                onClick = onPrimary,
                modifier = buttonModifier.described(primaryDescription),
                variant = primary.variant,
                size = buttonSize,
                icon = primaryIcon,
                secondLine = primarySecondLine,
                enabled = primaryEnabled,
                loading = primaryLoading,
                corners = corners,
                labelStyle = labelStyle,
                horizontalPadding = PairHorizontalPadding
            )
        }

        if (stacked) {
            val (secondaryCorners, primaryCorners) = if (secondaryText == null) {
                ActionPairLayout.rowCorners(hasSecondary = false, placement)
            } else {
                ActionPairLayout.stackCorners(placement)
            }
            // Chacun en pleine largeur, au moins 56 dp ; le principal en bas, sous le pouce.
            val stackSize = if (size == FuelButtonSize.Medium) FuelButtonSize.Large else size
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                if (secondaryText != null) {
                    SecondaryButton(secondaryCorners, stackSize, Modifier.fillMaxWidth())
                }
                PrimaryButton(primaryCorners, stackSize, Modifier.fillMaxWidth())
            }
        } else {
            val (secondaryCorners, primaryCorners) = ActionPairLayout.rowCorners(secondaryText != null, placement)
            // Hauteur commune : les deux moitiés de la pilule restent alignées si l'une passe sur 2 lignes.
            Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.height(IntrinsicSize.Min)) {
                if (secondaryText != null) {
                    SecondaryButton(
                        secondaryCorners,
                        size,
                        Modifier.weight(ActionPairLayout.SECONDARY_WEIGHT).fillMaxHeight()
                    )
                }
                PrimaryButton(
                    primaryCorners,
                    size,
                    Modifier.weight(ActionPairLayout.PRIMARY_WEIGHT).fillMaxHeight()
                )
            }
        }
    }
}

/** Description lue à la place du libellé (ex. « Démarrer la séance : … »), si elle est donnée. */
private fun Modifier.described(description: String?): Modifier =
    if (description == null) this else semantics { contentDescription = description }

/** Mesure le libellé dans la largeur [available] : nombre de lignes et largeur du mot le plus long. */
private fun fit(measurer: TextMeasurer, text: String, style: TextStyle, available: Dp, density: Density): LabelFit {
    val width = with(density) { max(available, FuelDimens.gridUnit).roundToPx() }
    val lines = measurer.measure(text, style, constraints = Constraints(maxWidth = width)).lineCount
    val longest = ActionPairLayout.words(text).maxOfOrNull { measurer.measure(it, style).size.width } ?: 0
    return LabelFit(lines = lines, longestWord = longest.toFloat(), available = width.toFloat())
}

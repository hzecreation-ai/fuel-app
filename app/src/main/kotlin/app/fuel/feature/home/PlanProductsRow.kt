package app.fuel.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import app.fuel.R
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.mainNutrient
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

/** Hauteur d'une pastille produit et côté de la forme du nutriment qu'elle contient (pastille d'état, §1). */
private val CHIP_HEIGHT = FuelDimens.statusPillHeight

/** Écart entre la forme du nutriment et la quantité. */
private val CHIP_INNER_GAP = FuelDimens.gridUnit

/** Marge de fin de la pastille (après la quantité), et marges du « +N ». */
private val CHIP_END_PADDING = FuelDimens.gridUnit * 3

/** Écart entre deux pastilles. */
private val CHIP_SPACING = FuelDimens.targetGap

/**
 * Rangée des produits du plan de ravito d'une séance planifiée (ticket 081, réglage désactivé par défaut) : une
 * pastille par produit, à la forme de son nutriment principal (kit 059, [ProductIconBadge]) suivie de sa quantité
 * (« ×4 », « 750 mL ») ; au plus [PlanPreviews.MAX_ICONS] pastilles, moins si la largeur manque, puis « +N » pour les
 * produits restants ([PlanPreviews.fittingCount], BUG-035). Les pastilles tiennent sur une ligne ; si une seule
 * pastille et le « +N » ne tiennent pas ensemble (police 200 %), le « +N » passe à la ligne plutôt que d'être rogné
 * (CA6). Non cliquable (l'appui reste celui de la ligne) ; lue d'un tenant par sa description, avec **tous** les
 * produits (les pastilles elles-mêmes sont muettes).
 *
 * Mise en page maison plutôt que `BoxWithConstraints` : la ligne segmentée mesure ses enfants par leurs tailles
 * intrinsèques, que les mises en page à sous-composition ne savent pas donner.
 */
@Composable
internal fun PlanProductsRow(items: List<PlanPreviewItem>, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    val quantities = items.map { it.badge.text() }
    val description = stringResource(
        R.string.home_plan_products,
        items.indices.joinToString(", ") { "${items[it].snapshot.name} ${quantities[it]}" }
    )
    val candidates = items.take(PlanPreviews.MAX_ICONS)
    // « +N » possibles : au moins une pastille est toujours montrée, donc N va de 1 (ou du surplus au-delà de cinq)
    // à total − 1. Tous sont mesurés ; seul celui qui correspond au nombre retenu est placé.
    val firstHidden = maxOf(items.size - candidates.size, 1)
    val hiddenChoices = (firstHidden until items.size).toList()
    val policy = remember(items.size, candidates.size) { PlanProductsMeasurePolicy(items.size, candidates.size) }
    Layout(
        content = {
            candidates.forEachIndexed { index, item -> ProductChip(item, quantities[index]) }
            hiddenChoices.forEach { MoreChip(it) }
        },
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                testTag = HomeTestTags.PLAN_PRODUCTS
                contentDescription = description
            },
        measurePolicy = policy
    )
}

/**
 * Mise en page de [PlanProductsRow] : [chipCount] pastilles produit puis les « +N » possibles ([total] produits).
 * Largeur intrinsèque minimale = la plus large des pastilles qu'on doit pouvoir montrer seule sur une ligne (la 1re
 * pastille, un « +N ») : la ligne segmentée n'envoie le menu sous le titre que si cette largeur manque vraiment, et
 * non parce que toutes les pastilles réunies ne tiendraient pas à côté.
 */
private class PlanProductsMeasurePolicy(private val total: Int, private val chipCount: Int) : MeasurePolicy {
    private val firstHidden = maxOf(total - chipCount, 1)

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val chips = measurables.take(chipCount).map { it.measure(loose) }
        val mores = measurables.drop(chipCount).map { it.measure(loose) }
        val spacing = CHIP_SPACING.roundToPx()
        val lineGap = FuelDimens.gridUnit.roundToPx()
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val count = PlanPreviews.fittingCount(
            chips.map { it.width },
            total = total,
            spacing = spacing,
            moreWidth = mores.maxOfOrNull { it.width } ?: 0,
            maxWidth = maxWidth
        )
        val placed = chips.take(count) + listOfNotNull(mores.getOrNull(total - count - firstHidden))
        // Placement en lignes : un élément qui ne tient plus passe à la ligne suivante.
        val positions = ArrayList<IntOffset>(placed.size)
        var x = 0
        var y = 0
        var lineHeight = 0
        var width = 0
        placed.forEach { placeable ->
            if (x > 0 && x + placeable.width > maxWidth) {
                x = 0
                y += lineHeight + lineGap
                lineHeight = 0
            }
            positions += IntOffset(x, y)
            x += placeable.width + spacing
            lineHeight = maxOf(lineHeight, placeable.height)
            width = maxOf(width, x - spacing)
        }
        val layoutWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else width
        return layout(
            layoutWidth.coerceAtLeast(constraints.minWidth),
            (y + lineHeight).coerceAtLeast(constraints.minHeight)
        ) {
            placed.forEachIndexed { index, placeable -> placeable.placeRelative(positions[index]) }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int {
        val first = measurables.firstOrNull()?.maxIntrinsicWidth(height) ?: 0
        val more = measurables.drop(chipCount).maxOfOrNull { it.maxIntrinsicWidth(height) } ?: 0
        return maxOf(first, more)
    }
}

/** Pastille d'un produit : forme de son nutriment principal (icône et teinte du produit), puis sa quantité. */
@Composable
private fun ProductChip(item: PlanPreviewItem, quantity: String) {
    val palette = LocalFuelPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clearAndSetSemantics { testTag = HomeTestTags.PLAN_PRODUCT_CHIP }
            .heightIn(min = CHIP_HEIGHT)
            .background(palette.surfaceContainerHighest, RoundedCornerShape(CHIP_HEIGHT / 2))
            .padding(end = CHIP_END_PADDING)
    ) {
        ProductIconBadge(
            icon = item.snapshot.displayIcon,
            accent = item.snapshot.accent,
            contentDescription = null,
            size = CHIP_HEIGHT,
            nutrient = item.snapshot.mainNutrient
        )
        Spacer(Modifier.width(CHIP_INNER_GAP))
        Text(quantity, style = MaterialTheme.typography.labelLarge, color = palette.onSurface, maxLines = 1)
    }
}

/** Pastille « +N » : produits du plan qui n'ont pas trouvé place sur la ligne. */
@Composable
private fun MoreChip(hidden: Int) {
    val palette = LocalFuelPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clearAndSetSemantics {
                testTag = HomeTestTags.PLAN_PRODUCTS_MORE
                hiddenPlanProducts = hidden
            }
            .heightIn(min = CHIP_HEIGHT)
            .background(palette.surfaceContainerHighest, RoundedCornerShape(CHIP_HEIGHT / 2))
            .padding(horizontal = CHIP_END_PADDING)
    ) {
        Text(
            stringResource(R.string.home_plan_more, hidden),
            style = MaterialTheme.typography.labelLarge,
            color = palette.onSurface,
            maxLines = 1
        )
    }
}

/**
 * Nombre de produits résumés par une pastille « +N » ([HomeTestTags.PLAN_PRODUCTS_MORE]), exposé dans la sémantique
 * pour les tests UI (la pastille est muette : la rangée lit tous les produits).
 */
val HiddenPlanProducts: SemanticsPropertyKey<Int> = SemanticsPropertyKey("HiddenPlanProducts")

private var SemanticsPropertyReceiver.hiddenPlanProducts by HiddenPlanProducts

/** Quantité d'une pastille : « ×4 », « ×0,5 » (au centième) ou « 1 500 mL » pour une boisson, sans coupure. */
@Composable
private fun PlanQuantity.text(): String = when (this) {
    is PlanQuantity.Units -> stringResource(R.string.home_plan_units, PlanPreviews.unitsFigure(count))
    is PlanQuantity.Millilitres -> stringResource(R.string.home_plan_ml, PlanPreviews.millilitresFigure(ml))
}

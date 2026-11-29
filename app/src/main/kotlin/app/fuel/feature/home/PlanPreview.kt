package app.fuel.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.feature.fueling.FuelingPlanOps
import app.fuel.feature.fueling.PlanItem
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.theme.LocalFuelPalette
import kotlin.math.abs

/**
 * Produit du plan de ravito d'une séance prévue, affiché en icône sur l'accueil (ticket 031, CA1).
 *
 * @property key clé du produit dans le plan (`p<id>` ou `s<id>`, cf. [PlanItem.key]) : deux éléments de même clé
 * sont regroupés.
 * @property quantity nombre d'unités ; pour une boisson, nombre de contenants (affiché en mL, ticket 028).
 */
data class PlanPreviewItem(val key: String, val snapshot: ProductSnapshot, val quantity: Double) {
    /** Quantité affichée dans le badge de l'icône. */
    val badge: PlanQuantity
        get() {
            val volume = PlanItem.drinkVolumeOf(snapshot)
            return when {
                volume != null -> PlanQuantity.Millilitres(Math.round(volume * quantity))
                abs(quantity - 1.0) < EPSILON -> PlanQuantity.None
                else -> PlanQuantity.Units(quantity)
            }
        }

    private companion object {
        const val EPSILON = 1e-6
    }
}

/** Badge de quantité d'une icône : rien pour une unité, « ×3 » pour des unités, « 750 mL » pour une boisson. */
sealed interface PlanQuantity {
    data object None : PlanQuantity

    data class Units(val count: Double) : PlanQuantity

    data class Millilitres(val ml: Long) : PlanQuantity
}

/** Rangée d'icônes : [shown] (au plus [PlanPreviews.MAX_ICONS]) puis « +[hidden] » s'il en reste. */
data class PlanPreview(val shown: List<PlanPreviewItem>, val hidden: Int)

/** Conversion du plan enregistré d'une séance en rangée d'icônes de l'accueil (ticket 031, CA1). Pur, testé. */
object PlanPreviews {
    /** Au-delà, les produits restants sont résumés par « +N ». */
    const val MAX_ICONS: Int = 5

    /**
     * Produits du plan dans l'ordre d'ajout (id croissant), un par produit, quantités additionnées et arrondies comme
     * l'écran de composition ([FuelingPlanOps.fromSession]). Avant ce regroupement, les éléments illisibles
     * (instantané corrompu) ou de quantité nulle, négative ou non finie sont écartés : `fromSession` échouerait sur
     * le premier et garderait les autres.
     */
    fun itemsOf(items: List<SessionItemEntity>): List<PlanPreviewItem> {
        val readable = items.filter { entity ->
            entity.quantity.isFinite() && entity.quantity > 0.0 &&
                runCatching { ProductSnapshot.fromJson(entity.productSnapshotJson) }.isSuccess
        }
        return FuelingPlanOps.fromSession(readable).map { PlanPreviewItem(it.key, it.snapshot, it.quantity) }
    }

    /** Au plus [max] icônes ; le reste est compté dans [PlanPreview.hidden]. */
    fun preview(items: List<PlanPreviewItem>, max: Int = MAX_ICONS): PlanPreview = if (items.size <= max) {
        PlanPreview(items, hidden = 0)
    } else {
        PlanPreview(items.take(max), hidden = items.size - max)
    }

    /**
     * Nombre d'icônes tenant sur **une** ligne de largeur [maxWidth] (BUG-035) : icônes de largeurs [widths] (badge
     * compris, au plus [MAX_ICONS] considérées), séparées de [spacing], suivies de la pastille « +N » de largeur
     * [moreWidth] si des produits restent cachés ([total] produits au total). Toujours au moins une icône s'il y en a.
     */
    fun fittingCount(widths: List<Int>, total: Int, spacing: Int, moreWidth: Int, maxWidth: Int): Int {
        val candidates = minOf(widths.size, total, MAX_ICONS)
        for (count in candidates downTo 1) {
            val icons = widths.take(count).sum() + spacing * (count - 1)
            val more = if (count < total) spacing + moreWidth else 0
            if (icons + more <= maxWidth) return count
        }
        return minOf(1, candidates)
    }
}

/** Texte du badge, `null` sans badge (quantités au centième, comme l'écran de composition). */
@Composable
private fun PlanQuantity.text(): String? = when (this) {
    PlanQuantity.None -> null
    is PlanQuantity.Units -> stringResource(R.string.home_plan_units, SessionFormat.number(count, 2))
    is PlanQuantity.Millilitres -> stringResource(R.string.fueling_quantity_ml, SessionFormat.number(ml.toDouble()))
}

/**
 * Rangée d'icônes des produits du plan (ticket 031, CA1) : [ProductIconBadge] et badge de quantité, puis « +N ».
 * Toujours sur **une seule ligne** (BUG-035) : au plus [PlanPreviews.MAX_ICONS] icônes, moins si la largeur manque
 * (écran étroit, badge large comme « 1 500 mL »), la pastille « +N » comptant les produits restants. Non cliquable
 * (les actions sont les boutons de la carte) ; un seul nœud lu d'un tenant, avec **tous** les produits.
 */
@Composable
internal fun PlanIconsRow(items: List<PlanPreviewItem>, modifier: Modifier = Modifier) {
    val parts = items.map { item ->
        val quantity = item.badge.text()
        if (quantity == null) item.snapshot.name else "${item.snapshot.name} $quantity"
    }
    val description = stringResource(R.string.home_plan_products, parts.joinToString(", "))
    val candidates = items.take(PlanPreviews.MAX_ICONS)
    val badges = candidates.map { it.badge.text() }
    val measurer = rememberTextMeasurer()
    val badgeStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold)
    val density = LocalDensity.current
    BoxWithConstraints(modifier.clearAndSetSemantics { contentDescription = description }) {
        // Largeur de chaque icône, badge compris (texte mesuré sans le composer : rien d'invisible dans l'arbre).
        val widths = with(density) {
            badges.map { badge ->
                val badgeWidth = badge?.let {
                    measurer.measure(it, badgeStyle, maxLines = 1).size.width + (BADGE_PADDING * 2).roundToPx()
                } ?: 0
                maxOf(ICON_SIZE.roundToPx(), badgeWidth)
            }
        }
        val count = with(density) {
            PlanPreviews.fittingCount(
                widths,
                total = items.size,
                spacing = ICON_SPACING.roundToPx(),
                moreWidth = ICON_SIZE.roundToPx(),
                maxWidth = constraints.maxWidth
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(ICON_SPACING)) {
            candidates.take(count).forEachIndexed { index, item -> PlanIcon(item, badges[index], badgeStyle) }
            if (items.size > count) MoreChip(items.size - count)
        }
    }
}

/** Pastille « +N » : produits du plan non affichés en icône. */
@Composable
private fun MoreChip(hidden: Int) {
    val palette = LocalFuelPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(ICON_SIZE)
            .background(palette.primaryContainer, CircleShape)
    ) {
        Text(
            stringResource(R.string.home_plan_more, hidden),
            style = MaterialTheme.typography.labelLarge,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = palette.onPrimaryContainer,
            maxLines = 1
        )
    }
}

/** Icône d'un produit et, dessous, son badge de quantité [quantity] (chevauche le bas de la pastille). */
@Composable
private fun PlanIcon(item: PlanPreviewItem, quantity: String?, style: TextStyle) {
    val palette = LocalFuelPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ProductIconBadge(item.snapshot.displayIcon, item.snapshot.accent, contentDescription = null, size = ICON_SIZE)
        if (quantity != null) {
            Text(
                quantity,
                style = style,
                color = palette.onPrimary,
                maxLines = 1,
                modifier = Modifier
                    .offset(y = (-BADGE_OVERLAP))
                    .background(palette.primary, RoundedCornerShape(10.dp))
                    .padding(horizontal = BADGE_PADDING)
            )
        }
    }
}

private val ICON_SIZE = 40.dp
private val ICON_SPACING = 8.dp
private val BADGE_OVERLAP = 8.dp
private val BADGE_PADDING = 6.dp

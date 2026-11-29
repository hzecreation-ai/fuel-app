package app.fuel.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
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
     * Produits du plan dans l'ordre d'ajout (id croissant), un par produit (quantités additionnées) ; éléments
     * illisibles (instantané corrompu) ou de quantité nulle, négative ou non finie ignorés.
     */
    fun itemsOf(items: List<SessionItemEntity>): List<PlanPreviewItem> {
        val grouped = LinkedHashMap<String, PlanPreviewItem>()
        items.sortedBy { it.id }.forEach { entity ->
            if (!entity.quantity.isFinite() || entity.quantity <= 0.0) return@forEach
            val item = runCatching { PlanItem.of(entity) }.getOrNull() ?: return@forEach
            val previous = grouped[item.key]
            grouped[item.key] = previous?.copy(quantity = previous.quantity + item.quantity)
                ?: PlanPreviewItem(item.key, item.snapshot, item.quantity)
        }
        return grouped.values.toList()
    }

    /** Au plus [max] icônes ; le reste est compté dans [PlanPreview.hidden]. */
    fun preview(items: List<PlanPreviewItem>, max: Int = MAX_ICONS): PlanPreview = if (items.size <= max) {
        PlanPreview(items, hidden = 0)
    } else {
        PlanPreview(items.take(max), hidden = items.size - max)
    }
}

/** Texte du badge, `null` sans badge. */
@Composable
private fun PlanQuantity.text(): String? = when (this) {
    PlanQuantity.None -> null
    is PlanQuantity.Units -> stringResource(R.string.home_plan_units, SessionFormat.number(count, 1))
    is PlanQuantity.Millilitres -> stringResource(R.string.fueling_quantity_ml, SessionFormat.number(ml.toDouble()))
}

/**
 * Rangée d'icônes des produits du plan (ticket 031, CA1) : [ProductIconBadge] et badge de quantité, « +N » au-delà
 * de [PlanPreviews.MAX_ICONS]. Non cliquable (les actions sont les boutons de la carte) ; un seul nœud lu d'un tenant, avec
 * **tous** les produits, y compris ceux résumés par « +N ».
 */
@Composable
internal fun PlanIconsRow(items: List<PlanPreviewItem>, modifier: Modifier = Modifier) {
    val palette = LocalFuelPalette.current
    val preview = PlanPreviews.preview(items)
    val parts = items.map { item ->
        val quantity = item.badge.text()
        if (quantity == null) item.snapshot.name else "${item.snapshot.name} $quantity"
    }
    val description = stringResource(R.string.home_plan_products, parts.joinToString(", "))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description }
    ) {
        preview.shown.forEach { item -> PlanIcon(item) }
        if (preview.hidden > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(ICON_SIZE)
                    .background(palette.primaryContainer, CircleShape)
            ) {
                Text(
                    stringResource(R.string.home_plan_more, preview.hidden),
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.onPrimaryContainer,
                    maxLines = 1
                )
            }
        }
    }
}

/** Icône d'un produit et, dessous, son badge de quantité (chevauche le bas de la pastille). */
@Composable
private fun PlanIcon(item: PlanPreviewItem) {
    val palette = LocalFuelPalette.current
    val quantity = item.badge.text()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ProductIconBadge(item.snapshot.displayIcon, item.snapshot.accent, contentDescription = null, size = ICON_SIZE)
        if (quantity != null) {
            Text(
                quantity,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = palette.onPrimary,
                maxLines = 1,
                modifier = Modifier
                    .offset(y = (-BADGE_OVERLAP))
                    .background(palette.primary, RoundedCornerShape(10.dp))
                    .padding(horizontal = 6.dp)
            )
        }
    }
}

private val ICON_SIZE = 40.dp
private val BADGE_OVERLAP = 8.dp

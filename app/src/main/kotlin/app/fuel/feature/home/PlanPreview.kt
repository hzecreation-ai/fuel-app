package app.fuel.feature.home

import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.ProductSnapshot
import app.fuel.feature.fueling.FuelingPlanOps
import app.fuel.feature.fueling.PlanItem
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.NutrientKit

/**
 * Produit du plan de ravito d'une séance prévue (ticket 031, CA1). Ticket 064 : la rangée d'icônes de l'ancienne
 * carte a disparu avec la liste J (pastille d'étape à la place). Ticket 081 : de retour en pastilles
 * ([PlanProductsRow]) derrière le réglage « Afficher les produits du ravito sur les séances planifiées ».
 *
 * @property key clé du produit dans le plan (`p<id>` ou `s<id>`, cf. [PlanItem.key]) : deux éléments de même clé
 * sont regroupés.
 * @property quantity nombre d'unités ; pour une boisson, nombre de contenants (affiché en mL, ticket 028).
 */
data class PlanPreviewItem(val key: String, val snapshot: ProductSnapshot, val quantity: Double) {
    /** Quantité affichée dans le badge de l'icône, toujours présente, « ×1 » compris (ticket 043, CA1). */
    val badge: PlanQuantity
        get() {
            val volume = PlanItem.drinkVolumeOf(snapshot)
            return if (volume != null) {
                PlanQuantity.Millilitres(Math.round(volume * quantity))
            } else {
                PlanQuantity.Units(quantity)
            }
        }
}

/** Badge de quantité d'une icône : « ×1 », « ×3 », « ×0,5 » pour des unités, « 750 mL » pour une boisson (ticket 043). */
sealed interface PlanQuantity {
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

    /** Nombre d'unités d'une pastille, au centième comme l'écran de composition : « 4 », « 0,5 », « 1,25 ». */
    fun unitsFigure(count: Double): String = SessionFormat.number(count, 2)

    /** Volume d'une boisson en mL, milliers séparés par une espace insécable normale (« 1 500 », jamais coupé). */
    fun millilitresFigure(ml: Long): String = NutrientKit.widenThousands(SessionFormat.number(ml.toDouble()))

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

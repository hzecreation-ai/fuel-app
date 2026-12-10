package app.fuel.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.LocalFuelPalette

/** Dessin vectoriel original de l'icône (`res/drawable/ic_product_*.xml`, ticket 032). */
@DrawableRes
fun ProductIcon.drawableRes(): Int = when (this) {
    ProductIcon.GEL -> R.drawable.ic_product_gel
    ProductIcon.FLASK -> R.drawable.ic_product_flask
    ProductIcon.BAR -> R.drawable.ic_product_bar
    ProductIcon.WAFFLE -> R.drawable.ic_product_waffle
    ProductIcon.BOTTLE -> R.drawable.ic_product_bottle
    ProductIcon.TABLET -> R.drawable.ic_product_tablet
    ProductIcon.BANANA -> R.drawable.ic_product_banana
    ProductIcon.PUREE -> R.drawable.ic_product_puree
    ProductIcon.CANDY -> R.drawable.ic_product_candy
    ProductIcon.CAFFEINE -> R.drawable.ic_product_caffeine
    ProductIcon.BAG -> R.drawable.ic_product_bag
}

/** Nom de l'icône dans la grille de choix de l'éditeur. */
@StringRes
fun ProductIcon.labelRes(): Int = when (this) {
    ProductIcon.GEL -> R.string.product_icon_gel
    ProductIcon.FLASK -> R.string.product_icon_flask
    ProductIcon.BAR -> R.string.product_icon_bar
    ProductIcon.WAFFLE -> R.string.product_icon_waffle
    ProductIcon.BOTTLE -> R.string.product_icon_bottle
    ProductIcon.TABLET -> R.string.product_icon_tablet
    ProductIcon.BANANA -> R.string.product_icon_banana
    ProductIcon.PUREE -> R.string.product_icon_puree
    ProductIcon.CANDY -> R.string.product_icon_candy
    ProductIcon.CAFFEINE -> R.string.product_icon_caffeine
    ProductIcon.BAG -> R.string.product_icon_bag
}

/** Nom de la couleur d'accent dans l'éditeur. */
@StringRes
fun ProductAccent.labelRes(): Int = when (this) {
    ProductAccent.GREEN -> R.string.product_accent_green
    ProductAccent.TEAL -> R.string.product_accent_teal
    ProductAccent.PLUM -> R.string.product_accent_plum
    ProductAccent.SLATE -> R.string.product_accent_slate
}

/**
 * Couleur de l'accent dans la palette J, en clair comme en sombre ; `null` = défaut (ticket 056, Q4 : citron en sombre,
 * olive `accentText` en clair, le citron n'étant jamais posé sur une surface claire).
 * Contraste ≥ 4,5:1 sur la pastille teintée et sur le fond (au-delà des 3:1 demandés pour un pictogramme).
 * Bleu canard et prune sont des teintes propres aux icônes, sans signification d'état (ticket 035).
 */
fun ProductAccent?.color(palette: FuelPalette): Color = when (this ?: ProductAccent.GREEN) {
    ProductAccent.GREEN -> palette.accentText
    ProductAccent.TEAL -> palette.iconTeal
    ProductAccent.PLUM -> palette.iconPlum
    ProductAccent.SLATE -> palette.onSurfaceVariant
}

/** Opacité du fond de la pastille, teinté de l'accent (l'icône pleine reste lisible dessus). */
internal const val BACKGROUND_ALPHA = 0.14f

/**
 * Pastille de l'icône d'un produit (ticket 032), à réutiliser partout où un produit apparaît (liste, ravito,
 * horaires ; frise 030, accueil 031, séance en cours 015). Décorative : non cliquable, elle se place dans la ligne
 * du produit (dont la cible tactile fait ≥ 48 dp). Ticket 059 : elle prend la forme du nutriment principal du produit
 * ([NutrientKit.mainNutrient] ; fleur, arche ou gemme) au lieu du disque ; accent et sémantique inchangés.
 *
 * @param contentDescription nom du produit (accessibilité minimale, CA5) ; `null` si le nom est lu ailleurs.
 * @param size côté de la pastille ; l'icône en occupe 60 %.
 * @param tint couleur imposée (ex. blanc sur le fond noir de la séance en cours), sinon celle de l'[accent].
 * @param nutrient nutriment principal du produit, qui donne la forme ; glucides (fleur) par défaut pour les appels qui
 *   ne connaissent que l'icône (à préciser par les tickets d'écran).
 */
@Composable
fun ProductIconBadge(
    icon: ProductIcon,
    accent: ProductAccent?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color? = null,
    nutrient: Nutrient = Nutrient.CARBS
) {
    val color = tint ?: accent.color(LocalFuelPalette.current)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .background(color.copy(alpha = BACKGROUND_ALPHA), NutrientShape.of(nutrient))
            .semantics {
                shownProductIcon = icon
                shownNutrient = nutrient
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                    role = Role.Image
                }
            }
    ) {
        Icon(
            painter = painterResource(icon.drawableRes()),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(size * ICON_FRACTION)
        )
    }
}

/** Pastille d'un produit de la bibliothèque, libellée par son nom. */
@Composable
fun ProductIconBadge(product: ProductEntity, modifier: Modifier = Modifier, size: Dp = 40.dp) = ProductIconBadge(
    icon = product.displayIcon,
    accent = product.accent,
    contentDescription = product.name,
    modifier = modifier,
    size = size,
    nutrient = product.mainNutrient
)

/** Pastille d'un élément de plan ou de séance (instantané du produit), libellée par son nom. */
@Composable
fun ProductIconBadge(product: ProductSnapshot, modifier: Modifier = Modifier, size: Dp = 40.dp) = ProductIconBadge(
    icon = product.displayIcon,
    accent = product.accent,
    contentDescription = product.name,
    modifier = modifier,
    size = size,
    nutrient = product.mainNutrient
)

private const val ICON_FRACTION = 0.6f

/** Icône affichée par une [ProductIconBadge], exposée dans la sémantique pour les tests UI (ticket 032). */
val ShownProductIcon: SemanticsPropertyKey<ProductIcon> = SemanticsPropertyKey("ShownProductIcon")

private var SemanticsPropertyReceiver.shownProductIcon by ShownProductIcon

/** Nutriment principal d'un produit de la bibliothèque (forme de sa pastille, ticket 059). */
val ProductEntity.mainNutrient: Nutrient get() = NutrientKit.mainNutrient(type, carbsG, sodiumMg)

/** Nutriment principal d'un instantané de produit (forme de sa pastille, ticket 059). */
val ProductSnapshot.mainNutrient: Nutrient get() = NutrientKit.mainNutrient(type, carbsG, sodiumMg)

/** Nutriment dont une [ProductIconBadge] prend la forme, exposé dans la sémantique pour les tests UI (ticket 070). */
val ShownNutrient: SemanticsPropertyKey<Nutrient> = SemanticsPropertyKey("ShownNutrient")

private var SemanticsPropertyReceiver.shownNutrient by ShownNutrient

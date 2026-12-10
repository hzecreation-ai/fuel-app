package app.fuel.feature.products

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.components.NutrientShape
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.color
import app.fuel.ui.components.labelRes
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette

/** Côté d'une case de la grille (icône ou couleur) : cible tactile ≥ 48 dp, même avec des gants (CA5 du 032). */
private val CellSize = FuelDimens.nutrientBadgeMedium

/** Accent par défaut (sans choix enregistré) : citron (Q4 du 024, ticket 074). */
private val DefaultAccent = ProductAccent.GREEN

/**
 * Choix de l'icône et de sa couleur dans l'éditeur (ticket 032, CA1 ; ticket 074 : habillage J). La case sélectionnée
 * est celle de [ProductForm.displayIcon] : sans choix, l'icône du type est présélectionnée (CA2). Chaque case est
 * libellée « Icône : Gel », « Couleur : Citron » (tests UI, accessibilité minimale). Pastilles et nuances prennent la
 * forme du [nutrient] principal du produit (règles du PO, ticket 059), comme l'aperçu en tête de l'éditeur.
 * Accents (Q4) : citron par défaut, bleu canard, prune, ardoise.
 */
@Composable
fun ProductIconFields(
    form: ProductForm,
    onEdit: ((ProductForm) -> ProductForm) -> Unit,
    nutrient: Nutrient = ProductEditorModel.previewNutrient(form)
) {
    val palette = LocalFuelPalette.current
    val shape = NutrientShape.of(nutrient)
    SectionHeader(R.string.product_icon)
    HelpText(R.string.product_icon_help)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.targetGap)
            .selectableGroup()
    ) {
        ProductIcon.entries.forEach { icon ->
            val label = stringResource(R.string.product_icon_choice, stringResource(icon.labelRes()))
            ChoiceCell(
                selected = form.displayIcon == icon,
                description = label,
                // Toucher le défaut (icône du type) ne modifie rien : elle continue de suivre le type.
                onClick = {
                    if (form.icon != null ||
                        icon != ProductIcon.defaultFor(form.type)
                    ) {
                        onEdit { it.copy(icon = icon) }
                    }
                }
            ) {
                ProductIconBadge(
                    icon = icon,
                    accent = form.accent,
                    contentDescription = null,
                    size = FuelDimens.nutrientBadgeSmall,
                    nutrient = nutrient
                )
            }
        }
    }

    SectionHeader(R.string.product_accent)
    HelpText(R.string.product_accent_help)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.targetGap)
            .selectableGroup()
    ) {
        ProductAccent.entries.forEach { accent ->
            val label = stringResource(R.string.product_accent_choice, stringResource(accent.labelRes()))
            ChoiceCell(
                selected = (form.accent ?: DefaultAccent) == accent,
                description = label,
                onClick = {
                    if (form.accent != null ||
                        accent != DefaultAccent
                    ) {
                        onEdit { it.copy(accent = accent) }
                    }
                }
            ) {
                // Nuance pleine dans la forme du nutriment (couleur du pictogramme, sans le fond pâle de la pastille).
                Box(Modifier.size(FuelDimens.nutrientBadgeXSmall).background(accent.color(palette), shape))
            }
        }
    }
}

@Composable
private fun HelpText(@StringRes textRes: Int) {
    Text(
        stringResource(textRes),
        style = MaterialTheme.typography.bodyMedium,
        color = LocalFuelPalette.current.onSurfaceVariant
    )
}

/**
 * Case de [CellSize] sélectionnable (bouton radio de la sémantique). Choisie : conteneur tonal, contour épais de la
 * couleur d'action et coche dans le coin (jamais la couleur seule) ; sinon carte et filet discret.
 */
@Composable
private fun ChoiceCell(selected: Boolean, description: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val palette = LocalFuelPalette.current
    val shape = FuelShapes.badge
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(CellSize)
            .clip(shape)
            .background(if (selected) palette.primaryContainer else palette.surfaceContainer)
            .border(
                if (selected) FuelDimens.iconStroke else FuelDimens.iconStroke / 2,
                if (selected) palette.primary else palette.outlineVariant,
                shape
            )
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .semantics { contentDescription = description }
    ) {
        content()
        if (selected) {
            Icon(
                painterResource(R.drawable.ic_kit_check),
                contentDescription = null,
                tint = palette.onContainerAccent,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(FuelDimens.gridUnit / 2)
                    .size(FuelDimens.iconInPill)
            )
        }
    }
}

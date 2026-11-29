package app.fuel.feature.products

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.feature.profile.SectionTitle
import app.fuel.ui.components.ProductIconBadge
import app.fuel.ui.components.color
import app.fuel.ui.components.labelRes
import app.fuel.ui.theme.LocalFuelPalette

/** Côté d'une case de la grille (icône ou couleur) : cible tactile ≥ 48 dp, même avec des gants (CA5). */
private val CELL_SIZE = 56.dp

/**
 * Choix de l'icône et de sa couleur dans l'éditeur (ticket 032, CA1). La case sélectionnée est celle de
 * [ProductForm.displayIcon] : sans choix, l'icône du type est présélectionnée (CA2). Chaque case est libellée
 * « Icône : Gel », « Couleur : Ocre » (tests UI, accessibilité minimale).
 */
@Composable
fun ProductIconFields(form: ProductForm, onEdit: ((ProductForm) -> ProductForm) -> Unit) {
    val palette = LocalFuelPalette.current
    SectionTitle(R.string.product_icon)
    Text(stringResource(R.string.product_icon_help), style = MaterialTheme.typography.bodyMedium)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .selectableGroup()
    ) {
        ProductIcon.entries.forEach { icon ->
            val label = stringResource(R.string.product_icon_choice, stringResource(icon.labelRes()))
            val selected = form.displayIcon == icon
            ChoiceCell(
                selected = selected,
                description = label,
                selectedColor = form.accent.color(palette),
                // Toucher le défaut (icône du type) ne modifie rien : elle continue de suivre le type.
                onClick = {
                    if (form.icon != null ||
                        icon != ProductIcon.defaultFor(form.type)
                    ) {
                        onEdit { it.copy(icon = icon) }
                    }
                }
            ) {
                ProductIconBadge(icon = icon, accent = form.accent, contentDescription = null, size = 44.dp)
            }
        }
    }

    SectionTitle(R.string.product_accent)
    Text(stringResource(R.string.product_accent_help), style = MaterialTheme.typography.bodyMedium)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .selectableGroup()
    ) {
        ProductAccent.entries.forEach { accent ->
            val label = stringResource(R.string.product_accent_choice, stringResource(accent.labelRes()))
            val color = accent.color(palette)
            ChoiceCell(
                selected = (form.accent ?: ProductAccent.GREEN) == accent,
                description = label,
                selectedColor = color,
                onClick = {
                    if (form.accent != null ||
                        accent != ProductAccent.GREEN
                    ) {
                        onEdit { it.copy(accent = accent) }
                    }
                }
            ) {
                Box(Modifier.size(32.dp).background(color, CircleShape))
            }
        }
    }
}

/**
 * Case de [CELL_SIZE] sélectionnable (bouton radio de la sémantique) ; la sélection est marquée par un cadre épais
 * (pas seulement par la couleur).
 */
@Composable
private fun ChoiceCell(
    selected: Boolean,
    description: String,
    selectedColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val border = if (selected) {
        BorderStroke(3.dp, selectedColor)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(CELL_SIZE)
            .clip(shape)
            .border(border, shape)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .semantics { contentDescription = description }
    ) {
        content()
    }
}

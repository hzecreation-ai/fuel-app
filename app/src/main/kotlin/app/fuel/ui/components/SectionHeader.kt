package app.fuel.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.LocalFuelPalette

/**
 * Titre de section d'une page de texte, annoncé comme titre (navigation par titres). Composant partagé (ADR 009,
 * R2 / P3 « SectionHeader ») ; utilisé par « À propos » et « Comment c'est calculé » (ticket 019). Signature gardée
 * au ticket 058.
 */
@Composable
fun SectionHeader(@StringRes title: Int, modifier: Modifier = Modifier) {
    SectionHeader(title = stringResource(title), modifier = modifier)
}

/**
 * Titre de section du kit J (§2 `SectionHeader`) avec lien facultatif à droite (« Tout voir », « Modifier »), cible
 * ≥ 48 dp. Si la place manque (police agrandie), le lien passe sous le titre. [actionDescription] précise le lien
 * quand son libellé seul est ambigu (« Modifier le ressenti »).
 *
 * Ticket 106 (CA8) : [dangerActionLabel] ajoute, à gauche du lien, une action irréversible en corail (couleur
 * `error`, BUG-163), elle aussi ≥ 48 dp. Les deux liens restent groupés à droite ; s'ils ne tiennent pas côte à côte
 * (police 200 %), le second passe sous le premier.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionDescription: String? = null,
    onAction: (() -> Unit)? = null,
    dangerActionLabel: String? = null,
    onDangerAction: (() -> Unit)? = null
) {
    val hasAction = actionLabel != null && onAction != null
    val hasDanger = dangerActionLabel != null && onDangerAction != null
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.sectionGap, bottom = GapMedium)
    ) {
        // QA 064 : écart minimal entre le titre et le lien quand ils tiennent juste sur une ligne (police 200 % :
        // « Cette semaine » et « Tout voir » se touchaient, 2 dp) ; sinon le lien passe sous le titre.
        Box(
            Modifier
                .padding(end = if (hasAction || hasDanger) FuelDimens.targetGap else NoSpace)
                .heightIn(min = if (hasAction || hasDanger) FuelDimens.minTouchTarget else NoSpace)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .semantics { heading() }
            )
        }
        val link: @Composable () -> Unit = {
            HeaderLink(actionLabel.orEmpty(), actionDescription, LocalFuelPalette.current.accentText) {
                onAction?.invoke()
            }
        }
        if (hasDanger) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                HeaderLink(dangerActionLabel.orEmpty(), null, LocalFuelPalette.current.error) {
                    onDangerAction?.invoke()
                }
                if (hasAction) link()
            }
        } else if (hasAction) {
            link()
        }
    }
}

/**
 * Lien d'en-tête de section. BUG-108 : pas de marge intérieure latérale (celle d'un `TextButton` décalait le lien de
 * 12 dp quand il passe sous le titre) ; le texte est sur le bord de la zone, qui garde ≥ 48 × 48 dp.
 */
@Composable
private fun HeaderLink(label: String, description: String?, color: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .heightIn(min = FuelDimens.minTouchTarget)
            .widthIn(min = FuelDimens.minTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (description != null) contentDescription = description }
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = color
        )
    }
}

/** Paragraphe de texte courant, style du thème. */
@Composable
fun BodyParagraph(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
}

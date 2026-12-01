package app.fuel.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionDescription: String? = null,
    onAction: (() -> Unit)? = null
) {
    val hasAction = actionLabel != null && onAction != null
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = FuelDimens.sectionGap, bottom = GapMedium)
    ) {
        Box(Modifier.heightIn(min = if (hasAction) FuelDimens.minTouchTarget else NoSpace)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .semantics { heading() }
            )
        }
        if (hasAction) {
            TextButton(
                onClick = { onAction?.invoke() },
                modifier = Modifier
                    .heightIn(min = FuelDimens.minTouchTarget)
                    .widthIn(min = FuelDimens.minTouchTarget)
                    .semantics { if (actionDescription != null) contentDescription = actionDescription }
            ) {
                Text(
                    actionLabel.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = LocalFuelPalette.current.accentText
                )
            }
        }
    }
}

/** Paragraphe de texte courant, style du thème. */
@Composable
fun BodyParagraph(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
}

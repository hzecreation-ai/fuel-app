package app.fuel.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Titre de section d'une page de texte, annoncé comme titre (navigation par titres). Composant partagé (ADR 009,
 * R2 / P3 « SectionHeader ») ; utilisé par « À propos » et « Comment c'est calculé » (ticket 019).
 */
@Composable
fun SectionHeader(@StringRes title: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier
            .padding(top = 24.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

/** Paragraphe de texte courant, style du thème. */
@Composable
fun BodyParagraph(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
}

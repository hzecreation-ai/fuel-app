package app.fuel.feature.session

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.components.SubScreen

/**
 * Confirmations de la modification d'une séance (ticket 023) : effacer les horaires des prises quand les besoins
 * changent (CA3), supprimer la séance (CA6). L'état est porté par le ViewModel (survit à la rotation).
 */
@Composable
internal fun SessionEditDialogs(
    edit: SessionEditUi,
    onConfirmReset: () -> Unit,
    onDismissReset: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit
) {
    if (edit.confirmScheduleReset) {
        AlertDialog(
            onDismissRequest = onDismissReset,
            title = { Text(stringResource(R.string.session_schedule_reset_title)) },
            text = { Text(stringResource(R.string.session_schedule_reset_text)) },
            confirmButton = {
                TextButton(onClick = onConfirmReset) { Text(stringResource(R.string.session_schedule_reset_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = onDismissReset) { Text(stringResource(R.string.session_edit_cancel)) }
            }
        )
    }
    if (edit.confirmDelete) DeleteSessionDialog(onConfirmDelete, onDismissDelete)
}

/** Confirmation de « Supprimer la séance » (CA6 : formulaire ; CA7 : carte de l'accueil). */
@Composable
fun DeleteSessionDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.session_delete_title)) },
        text = { Text(stringResource(R.string.session_delete_text)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.session_delete_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.session_edit_cancel)) }
        }
    )
}

/** Bouton « Supprimer la séance » en bas du formulaire d'une séance enregistrée (CA6), couleur d'erreur. */
@Composable
internal fun DeleteSessionButton(onClick: () -> Unit, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp)
            .heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.session_delete)) }
}

/** Lecture de la séance à modifier. */
@Composable
internal fun EditLoadingContent(onBack: () -> Unit) {
    SubScreen(titleRes = R.string.session_edit_title, onBack = onBack) {
        LinearProgressIndicator(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )
        Text(
            stringResource(R.string.session_edit_loading),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 16.dp)
        )
    }
}

/** Séance introuvable, ou démarrée / terminée : lecture seule (CA4, le ressenti relève du ticket 016). */
@Composable
internal fun EditUnavailableContent(reason: EditUnavailable, onBack: () -> Unit) {
    SubScreen(titleRes = R.string.session_edit_title, onBack = onBack) {
        Text(
            stringResource(
                when (reason) {
                    EditUnavailable.NOT_FOUND -> R.string.session_edit_not_found
                    EditUnavailable.READ_ONLY -> R.string.session_edit_read_only
                }
            ),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .padding(top = 16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
        Button(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.session_edit_back)) }
    }
}

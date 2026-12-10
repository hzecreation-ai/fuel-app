package app.fuel.feature.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.fuel.R
import app.fuel.domain.EditUnavailable
import app.fuel.ui.components.DialogButtons
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.LoadingBlock
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens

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
                DialogButtons(
                    confirmText = stringResource(R.string.session_schedule_reset_confirm),
                    onConfirm = onConfirmReset,
                    dismissText = stringResource(R.string.session_edit_cancel),
                    onDismiss = onDismissReset,
                    // BUG-163 : les horaires retouchés à la main sont remplacés sans retour.
                    destructive = true
                )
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
            DialogButtons(
                confirmText = stringResource(R.string.session_delete_confirm),
                onConfirm = onConfirm,
                dismissText = stringResource(R.string.session_edit_cancel),
                onDismiss = onDismiss,
                destructive = true
            )
        }
    )
}

/** Lecture de la séance à modifier : lignes fantômes du kit et phrase (pas de sablier plein écran). */
@Composable
internal fun EditLoadingContent(onBack: () -> Unit) {
    SubScreen(titleRes = R.string.session_edit_title, onBack = onBack) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier.padding(vertical = FuelDimens.blockGap)
        ) {
            Text(stringResource(R.string.session_edit_loading), style = MaterialTheme.typography.bodyLarge)
            LoadingBlock()
        }
    }
}

/** Séance introuvable, ou démarrée / terminée : lecture seule (CA4, le ressenti relève du ticket 016). */
@Composable
internal fun EditUnavailableContent(reason: EditUnavailable, onBack: () -> Unit) {
    SubScreen(
        titleRes = R.string.session_edit_title,
        onBack = onBack,
        floatingAction = {
            FuelButton(
                text = stringResource(R.string.session_edit_back),
                onClick = onBack,
                size = FuelButtonSize.Giant,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        Text(
            stringResource(
                when (reason) {
                    EditUnavailable.NOT_FOUND -> R.string.session_edit_not_found
                    EditUnavailable.READ_ONLY -> R.string.session_edit_read_only
                }
            ),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .padding(vertical = FuelDimens.blockGap)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

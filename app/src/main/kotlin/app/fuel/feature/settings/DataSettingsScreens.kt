package app.fuel.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.BackupSummary
import app.fuel.ui.components.ErrorBanner
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelShapes
import app.fuel.ui.theme.LocalFuelPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EXPORT_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy 'à' HH:mm", Locale.FRANCE)

/** Types MIME proposés au sélecteur d'import : certains gestionnaires de fichiers ne reconnaissent pas le JSON. */
private val IMPORT_TYPES = arrayOf("application/json", "text/plain", "application/octet-stream")

/** Actions de l'écran « Mes données » (sans état, testable). */
data class DataSettingsActions(
    val onBack: () -> Unit = {},
    val onExport: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onConfirmImport: () -> Unit = {},
    val onCancelImport: () -> Unit = {},
    val onRequestWipe: () -> Unit = {},
    val onContinueWipe: () -> Unit = {},
    val onConfirmWipe: () -> Unit = {},
    val onCancelWipe: () -> Unit = {}
)

/** Écran relié à son ViewModel et au sélecteur de fichiers système (SAF : aucune permission de stockage). */
@Composable
fun DataSettingsRoute(viewModel: DataSettingsViewModel, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
        viewModel::onExportTarget
    )
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
        viewModel::onImportSource
    )
    DataSettingsContent(
        ui = ui,
        actions = DataSettingsActions(
            onBack = onBack,
            onExport = { exportLauncher.launch(viewModel.exportFileName()) },
            onImport = { importLauncher.launch(IMPORT_TYPES) },
            onConfirmImport = viewModel::confirmImport,
            onCancelImport = viewModel::cancelImport,
            onRequestWipe = viewModel::requestWipe,
            onContinueWipe = viewModel::continueWipe,
            onConfirmWipe = viewModel::confirmWipe,
            onCancelWipe = viewModel::cancelWipe
        )
    )
}

/**
 * Réglages › Mes données (ticket 017, refait en J au ticket 079) : export, import, suppression totale. Chaque action
 * est un bloc (titre annoncé comme titre, explication, bouton) ; l'opération en cours met son bouton en chargement et
 * affiche une barre de progression, puis un message écrit en toutes lettres. « Supprimer toutes mes données » est en
 * `Danger` (jamais citron) et garde sa double confirmation (ENF-4).
 */
@Composable
fun DataSettingsContent(
    ui: DataSettingsUi,
    actions: DataSettingsActions = DataSettingsActions(),
    zone: ZoneId = ZoneId.systemDefault()
) {
    ui.pendingImport?.let { ImportConfirmDialog(it, zone, actions) }
    when (ui.wipeStep) {
        WipeStep.FIRST -> ConfirmDialog(
            titleRes = R.string.data_wipe_first_title,
            textRes = R.string.data_wipe_first_text,
            confirmRes = R.string.data_wipe_continue,
            onConfirm = actions.onContinueWipe,
            onDismiss = actions.onCancelWipe
        )

        WipeStep.FINAL -> ConfirmDialog(
            titleRes = R.string.data_wipe_final_title,
            textRes = R.string.data_wipe_final_text,
            confirmRes = R.string.data_wipe_confirm,
            onConfirm = actions.onConfirmWipe,
            onDismiss = actions.onCancelWipe
        )

        WipeStep.NONE -> Unit
    }
    val idle = ui.busy == null
    SubScreen(titleRes = R.string.data_title, onBack = actions.onBack) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier.padding(top = FuelDimens.gridUnit, bottom = FuelDimens.screenMargin)
        ) {
            Text(
                stringResource(R.string.data_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
            ui.busy?.let { BusyIndicator(it) }
            ui.message?.let { MessageBlock(it) }
            DataBlock(R.string.data_export_title, R.string.data_export_text) {
                FuelButton(
                    text = stringResource(R.string.data_export_button),
                    onClick = actions.onExport,
                    variant = FuelButtonVariant.Primary,
                    size = FuelButtonSize.Medium,
                    enabled = idle,
                    loading = ui.busy == DataBusy.EXPORTING,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            DataBlock(R.string.data_import_title, R.string.data_import_text) {
                FuelButton(
                    text = stringResource(R.string.data_import_button),
                    onClick = actions.onImport,
                    variant = FuelButtonVariant.Outline,
                    size = FuelButtonSize.Medium,
                    enabled = idle,
                    loading = ui.busy == DataBusy.READING || ui.busy == DataBusy.IMPORTING,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            DataBlock(R.string.data_wipe_title, R.string.data_wipe_text) {
                FuelButton(
                    text = stringResource(R.string.data_wipe_button),
                    onClick = actions.onRequestWipe,
                    variant = FuelButtonVariant.Danger,
                    size = FuelButtonSize.Medium,
                    enabled = idle,
                    loading = ui.busy == DataBusy.WIPING,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Bloc d'une action : titre (annoncé comme titre), explication, bouton pleine largeur. */
@Composable
private fun DataBlock(@StringRes titleRes: Int, @StringRes textRes: Int, action: @Composable () -> Unit) {
    SegmentedBlock(position = SegmentPosition.Single) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
            modifier = Modifier
                .fillMaxWidth()
                .padding(FuelDimens.blockPadding)
        ) {
            Text(
                stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(textRes),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
            action()
        }
    }
}

/** Opération en cours : phrase annoncée à son apparition et barre de progression indéterminée. */
@Composable
private fun BusyIndicator(busy: DataBusy) {
    val palette = LocalFuelPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
        Text(
            stringResource(
                when (busy) {
                    DataBusy.EXPORTING -> R.string.data_busy_exporting
                    DataBusy.READING -> R.string.data_busy_reading
                    DataBusy.IMPORTING -> R.string.data_busy_importing
                    DataBusy.WIPING -> R.string.data_busy_wiping
                }
            ),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        LinearProgressIndicator(
            color = palette.accentText,
            trackColor = palette.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Résultat écrit en toutes lettres : réussite sur fond « dans la cible » avec coche, échec dans le bandeau d'erreur
 * du kit. La couleur et l'icône ne font que doubler le texte.
 */
@Composable
private fun MessageBlock(message: DataMessage) {
    val success = message is DataMessage.Exported || message is DataMessage.Imported
    val text = messageText(message)
    if (!success) {
        ErrorBanner(message = text)
        return
    }
    val palette = LocalFuelPalette.current
    Surface(
        shape = FuelShapes.outer,
        color = palette.inTargetContainer,
        contentColor = palette.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(FuelDimens.blockPadding)) {
            Icon(
                painterResource(R.drawable.ic_kit_check),
                contentDescription = null,
                tint = palette.inTarget,
                modifier = Modifier.size(FuelDimens.icon)
            )
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = FuelDimens.blockGap)
            )
        }
    }
}

@Composable
private fun messageText(message: DataMessage): String = when (message) {
    DataMessage.Exported -> stringResource(R.string.data_msg_exported)

    DataMessage.ExportFailed -> stringResource(R.string.data_msg_export_failed)

    is DataMessage.Imported -> stringResource(
        R.string.data_msg_imported,
        message.summary.products,
        message.summary.templates,
        message.summary.sessions
    )

    is DataMessage.ImportRefused -> stringResource(
        when (message.error) {
            BackupError.INVALID -> R.string.data_msg_invalid
            BackupError.FUTURE_VERSION -> R.string.data_msg_future
            BackupError.TOO_LARGE -> R.string.data_msg_too_large
            BackupError.IO -> R.string.data_msg_io
            BackupError.SESSION_IN_PROGRESS -> R.string.data_msg_session_in_progress
        }
    )

    DataMessage.ImportFailed -> stringResource(R.string.data_msg_import_failed)

    DataMessage.WipeFailed -> stringResource(R.string.data_msg_wipe_failed)
}

/** Confirmation de l'import : date et contenu du fichier ; « Remplacer mes données » en `Danger` (tout est remplacé). */
@Composable
private fun ImportConfirmDialog(summary: BackupSummary, zone: ZoneId, actions: DataSettingsActions) {
    AlertDialog(
        onDismissRequest = actions.onCancelImport,
        title = { Text(stringResource(R.string.data_import_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap)) {
                Text(
                    stringResource(
                        R.string.data_import_confirm_date,
                        EXPORT_DATE.format(Instant.ofEpochMilli(summary.exportedAt).atZone(zone))
                    )
                )
                Text(
                    stringResource(
                        R.string.data_import_confirm_counts,
                        summary.products,
                        summary.templates,
                        summary.sessions
                    )
                )
                Text(stringResource(R.string.data_import_confirm_text))
            }
        },
        confirmButton = { DangerButton(R.string.data_import_confirm, actions.onConfirmImport) },
        dismissButton = { CancelButton(actions.onCancelImport) }
    )
}

/** Étape de la double confirmation de suppression (ENF-4) : « Annuler » en texte, l'action en `Danger`. */
@Composable
private fun ConfirmDialog(
    @StringRes titleRes: Int,
    @StringRes textRes: Int,
    @StringRes confirmRes: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = { Text(stringResource(textRes)) },
        confirmButton = { DangerButton(confirmRes, onConfirm) },
        dismissButton = { CancelButton(onDismiss) }
    )
}

@Composable
private fun DangerButton(@StringRes label: Int, onClick: () -> Unit) {
    FuelButton(
        text = stringResource(label),
        onClick = onClick,
        variant = FuelButtonVariant.Danger,
        size = FuelButtonSize.Medium
    )
}

@Composable
private fun CancelButton(onClick: () -> Unit) {
    FuelButton(
        text = stringResource(R.string.data_cancel),
        onClick = onClick,
        variant = FuelButtonVariant.Text,
        size = FuelButtonSize.Medium
    )
}

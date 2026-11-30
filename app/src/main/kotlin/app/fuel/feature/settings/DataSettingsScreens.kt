package app.fuel.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.R
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.BackupSummary
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.LocalFuelPalette
import app.fuel.ui.theme.PaletteMaterialTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CARD_SHAPE = RoundedCornerShape(16.dp)
private val MIN_TARGET = 48.dp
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

/** Réglages › Mes données (ticket 017) : export, import, suppression totale. */
@Composable
fun DataSettingsContent(
    ui: DataSettingsUi,
    actions: DataSettingsActions = DataSettingsActions(),
    zone: ZoneId = ZoneId.systemDefault()
) = PaletteMaterialTheme {
    ui.pendingImport?.let { ImportConfirmDialog(it, zone, actions) }
    when (ui.wipeStep) {
        WipeStep.FIRST -> WipeDialog(
            titleRes = R.string.data_wipe_first_title,
            textRes = R.string.data_wipe_first_text,
            confirmRes = R.string.data_wipe_continue,
            onConfirm = actions.onContinueWipe,
            onDismiss = actions.onCancelWipe
        )

        WipeStep.FINAL -> WipeDialog(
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
        ) {
            Text(
                stringResource(R.string.data_intro),
                style = MaterialTheme.typography.bodyLarge,
                color = LocalFuelPalette.current.onSurfaceVariant
            )
            ui.busy?.let { BusyIndicator(it) }
            ui.message?.let { MessageCard(it) }
            DataCard(R.string.data_export_title, R.string.data_export_text) {
                Button(
                    onClick = actions.onExport,
                    enabled = idle,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MIN_TARGET)
                ) { Text(stringResource(R.string.data_export_button)) }
            }
            DataCard(R.string.data_import_title, R.string.data_import_text) {
                OutlinedButton(
                    onClick = actions.onImport,
                    enabled = idle,
                    modifier = Modifier.fillMaxWidth().heightIn(min = MIN_TARGET)
                ) { Text(stringResource(R.string.data_import_button)) }
            }
            DataCard(R.string.data_wipe_title, R.string.data_wipe_text) {
                val palette = LocalFuelPalette.current
                OutlinedButton(
                    onClick = actions.onRequestWipe,
                    enabled = idle,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.error),
                    modifier = Modifier.fillMaxWidth().heightIn(min = MIN_TARGET)
                ) { Text(stringResource(R.string.data_wipe_button)) }
            }
        }
    }
}

@Composable
private fun DataCard(@StringRes titleRes: Int, @StringRes textRes: Int, action: @Composable () -> Unit) {
    val palette = LocalFuelPalette.current
    Card(
        shape = CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = palette.surface, contentColor = palette.onSurface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(textRes),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant
            )
            action()
        }
    }
}

@Composable
private fun BusyIndicator(busy: DataBusy) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(
                when (busy) {
                    DataBusy.EXPORTING -> R.string.data_busy_exporting
                    DataBusy.READING -> R.string.data_busy_reading
                    DataBusy.IMPORTING -> R.string.data_busy_importing
                    DataBusy.WIPING -> R.string.data_busy_wiping
                }
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        )
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/** Résultat écrit en toutes lettres ; la couleur (vert / rouge de la palette) ne fait que le doubler. */
@Composable
private fun MessageCard(message: DataMessage) {
    val palette = LocalFuelPalette.current
    val success = message is DataMessage.Exported || message is DataMessage.Imported
    val (container, content) = if (success) {
        palette.primaryContainer to palette.onPrimaryContainer
    } else {
        Color.Transparent to palette.error
    }
    Card(
        shape = CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
        border = if (success) null else BorderStroke(1.dp, palette.error),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            messageText(message),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .padding(16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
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

@Composable
private fun ImportConfirmDialog(summary: BackupSummary, zone: ZoneId, actions: DataSettingsActions) {
    AlertDialog(
        onDismissRequest = actions.onCancelImport,
        title = { Text(stringResource(R.string.data_import_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        confirmButton = {
            TextButton(onClick = actions.onConfirmImport, modifier = Modifier.heightIn(min = MIN_TARGET)) {
                Text(stringResource(R.string.data_import_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onCancelImport, modifier = Modifier.heightIn(min = MIN_TARGET)) {
                Text(stringResource(R.string.data_cancel))
            }
        }
    )
}

@Composable
private fun WipeDialog(
    @StringRes titleRes: Int,
    @StringRes textRes: Int,
    @StringRes confirmRes: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalFuelPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = { Text(stringResource(textRes)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = palette.error),
                modifier = Modifier.heightIn(min = MIN_TARGET)
            ) { Text(stringResource(confirmRes)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MIN_TARGET)) {
                Text(stringResource(R.string.data_cancel))
            }
        }
    )
}

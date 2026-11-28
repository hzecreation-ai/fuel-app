package app.fuel.reminders.debug

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.fuel.R
import app.fuel.reminders.AlarmVariant
import app.fuel.reminders.FgsMode
import app.fuel.reminders.ReminderController
import app.fuel.reminders.ReminderLogCsv
import app.fuel.reminders.ReminderNotifications
import app.fuel.reminders.ReminderPlan
import app.fuel.reminders.SessionStatus
import java.text.DateFormat
import java.util.Date

/** État des autorisations utiles aux rappels (relu à chaque retour sur l'écran). */
private data class PermissionState(
    val notifications: Boolean,
    val exactAlarms: Boolean,
    val ignoringBatteryOptimizations: Boolean
)

private fun readPermissions(context: Context, controller: ReminderController) = PermissionState(
    notifications = ReminderNotifications.canPost(context),
    exactAlarms = controller.scheduler.canScheduleExact(),
    ignoringBatteryOptimizations = context.getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(context.packageName)
)

/** Écran de debug du ticket 002 : lancer un test de N prises toutes les X s/min et mesurer la dérive. */
@Composable
fun ReminderPocScreen(controller: ReminderController, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var permissions by remember { mutableStateOf(readPermissions(context, controller)) }
    LifecycleResumeEffect(Unit) {
        permissions = readPermissions(context, controller)
        onPauseOrDispose { }
    }
    val refresh = { permissions = readPermissions(context, controller) }
    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    val session by controller.session.collectAsState()
    val logVersion by controller.logVersion.collectAsState()
    val entries = remember(logVersion) { controller.logEntries() }

    var count by rememberSaveable { mutableStateOf("18") }
    var intervalSeconds by rememberSaveable { mutableStateOf("1200") }
    var variant by rememberSaveable { mutableIntStateOf(AlarmVariant.EXACT_ALLOW_WHILE_IDLE.ordinal) }
    var fgs by rememberSaveable { mutableIntStateOf(FgsMode.SPECIAL_USE.ordinal) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.poc_title), style = MaterialTheme.typography.titleLarge)

        // --- Autorisations ---
        Text(stringResource(R.string.poc_section_permissions), style = MaterialTheme.typography.titleMedium)
        PermissionRow(R.string.poc_perm_notifications, permissions.notifications) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        PermissionRow(R.string.poc_perm_exact_alarms, permissions.exactAlarms) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.openSettings(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())
                )
            }
        }
        PermissionRow(R.string.poc_perm_battery, permissions.ignoringBatteryOptimizations) {
            // Pas de REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (encadrée par Play, ADR 003) : liste système.
            context.openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        OutlinedButton(onClick = {
            context.openSettings(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
            )
        }) { Text(stringResource(R.string.poc_open_app_settings)) }

        HorizontalDivider()

        // --- Paramètres du test ---
        Text(stringResource(R.string.poc_section_test), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = count,
            onValueChange = { count = it.filter(Char::isDigit).take(3) },
            label = { Text(stringResource(R.string.poc_count)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = intervalSeconds,
            onValueChange = { intervalSeconds = it.filter(Char::isDigit).take(5) },
            label = { Text(stringResource(R.string.poc_interval_seconds)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(stringResource(R.string.poc_variant))
        ChoiceRow(R.string.poc_variant_a, variant == AlarmVariant.EXACT_ALLOW_WHILE_IDLE.ordinal) {
            variant = AlarmVariant.EXACT_ALLOW_WHILE_IDLE.ordinal
        }
        ChoiceRow(R.string.poc_variant_b, variant == AlarmVariant.ALARM_CLOCK.ordinal) {
            variant = AlarmVariant.ALARM_CLOCK.ordinal
        }
        Text(stringResource(R.string.poc_fgs))
        ChoiceRow(R.string.poc_fgs_none, fgs == FgsMode.NONE.ordinal) { fgs = FgsMode.NONE.ordinal }
        ChoiceRow(R.string.poc_fgs_special, fgs == FgsMode.SPECIAL_USE.ordinal) { fgs = FgsMode.SPECIAL_USE.ordinal }

        val n = count.toIntOrNull()?.takeIf { it in 1..MAX_INTAKES }
        val intervalS = intervalSeconds.toLongOrNull()?.takeIf { it >= MIN_INTERVAL_S }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = n != null && intervalS != null,
                onClick = {
                    if (n != null && intervalS != null) {
                        controller.start(n, intervalS * 1000, AlarmVariant.entries[variant], FgsMode.entries[fgs])
                    }
                }
            ) { Text(stringResource(R.string.poc_start)) }
            val current = session
            if (current?.status == SessionStatus.RUNNING) {
                OutlinedButton(onClick = controller::pause) { Text(stringResource(R.string.poc_pause)) }
            } else if (current?.status == SessionStatus.PAUSED) {
                OutlinedButton(onClick = controller::resume) { Text(stringResource(R.string.poc_resume)) }
            }
            OutlinedButton(onClick = controller::stop) { Text(stringResource(R.string.poc_stop)) }
        }

        HorizontalDivider()

        // --- État et mesures ---
        val current = session
        if (current == null) {
            Text(stringResource(R.string.poc_no_session))
        } else {
            Text(
                stringResource(
                    R.string.poc_session_state,
                    current.status.name,
                    current.handledIndices.size,
                    current.intakeCount,
                    current.variant.name,
                    current.fgsMode.name
                )
            )
            ReminderPlan.nextPending(current)?.let { next ->
                val at = DateFormat.getTimeInstance(
                    DateFormat.MEDIUM
                ).format(Date(ReminderPlan.plannedWallMs(current, next)))
                Text(stringResource(R.string.poc_next_intake, next, at))
            }
            val summary = ReminderLogCsv.summarize(entries, current.id)
            Text(
                stringResource(
                    R.string.poc_summary,
                    summary.fired,
                    summary.missed,
                    summary.taken,
                    summary.skipped,
                    summary.maxAbsDriftMs?.toString() ?: "-",
                    summary.meanDriftMs?.toString() ?: "-"
                )
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { context.shareLog(controller) }) { Text(stringResource(R.string.poc_export)) }
            OutlinedButton(onClick = controller::clearLog) { Text(stringResource(R.string.poc_clear_log)) }
        }
        Text(stringResource(R.string.poc_last_events), style = MaterialTheme.typography.titleSmall)
        entries.takeLast(LAST_EVENTS).reversed().forEach { entry ->
            Text(
                text = listOfNotNull(
                    entry.event.name,
                    entry.index?.let { "#$it" },
                    entry.driftMs?.let { "${it}ms" },
                    entry.source.name,
                    if (entry.deviceIdle) "doze" else null
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun PermissionRow(@StringRes labelRes: Int, granted: Boolean, onRequest: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(
                R.string.poc_perm_line,
                stringResource(labelRes),
                stringResource(if (granted) R.string.poc_granted else R.string.poc_denied)
            ),
            modifier = Modifier.weight(1f)
        )
        if (!granted) OutlinedButton(onClick = onRequest) { Text(stringResource(R.string.poc_fix)) }
    }
}

@Composable
private fun ChoiceRow(@StringRes labelRes: Int, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(stringResource(labelRes), modifier = Modifier.padding(start = 8.dp))
    }
}

private fun Context.openSettings(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

private fun Context.shareLog(controller: ReminderController) {
    val file = controller.logFile
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        // ClipData : la permission de lecture accordée suit l'URI jusqu'à l'appli choisie (Android 10+).
        .apply { clipData = ClipData.newRawUri("", uri) }
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(Intent.createChooser(send, getString(R.string.poc_export)))
}

private const val MAX_INTAKES = 200
private const val MIN_INTERVAL_S = 10L
private const val LAST_EVENTS = 12

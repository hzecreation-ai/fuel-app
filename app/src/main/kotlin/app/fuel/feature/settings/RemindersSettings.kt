package app.fuel.feature.settings

import android.Manifest
import android.content.ActivityNotFoundException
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.fuel.R
import app.fuel.reminders.ReminderNotifications
import app.fuel.reminders.ReminderScheduler
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.LocalFuelPalette
import java.text.DateFormat
import java.util.Date

/**
 * Diagnostic des rappels (ADR 003, architecture §9 point 7).
 *
 * @property notifications notifications autorisées et canal « Prises » actif.
 * @property exactAlarms autorisation « Alarmes et rappels » (sinon repli `setWindow`, jusqu'à 10 min de retard).
 * @property batteryUnrestricted appli hors optimisation de la batterie.
 * @property samsung téléphone Samsung : guide One UI mis en avant.
 */
data class ReminderDiagnostics(
    val notifications: Boolean,
    val exactAlarms: Boolean,
    val batteryUnrestricted: Boolean,
    val samsung: Boolean
) {
    /** Mode dégradé (« fiabilité réduite ») : un rappel peut manquer ou arriver en retard. */
    val degraded: Boolean get() = !notifications || !exactAlarms

    companion object {
        fun read(context: Context, scheduler: ReminderScheduler): ReminderDiagnostics = ReminderDiagnostics(
            notifications = ReminderNotifications.notificationsOk(context),
            exactAlarms = scheduler.canScheduleExact(),
            batteryUnrestricted = context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true,
            samsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        )
    }
}

/** Actions de l'écran « Rappels & batterie ». */
data class RemindersSettingsActions(
    val onBack: () -> Unit = {},
    val onFixNotifications: () -> Unit = {},
    val onFixExactAlarms: () -> Unit = {},
    val onFixBattery: () -> Unit = {},
    val onOpenAppSettings: () -> Unit = {},
    val onTest: () -> Unit = {},
    val onOpenWatchHelp: () -> Unit = {}
)

/** « Rappels & batterie » relié au système : diagnostic relu à chaque retour sur l'écran. */
@Composable
fun RemindersSettingsRoute(
    scheduler: ReminderScheduler,
    scheduleTest: () -> Pair<Long, ReminderScheduler.Mechanism>,
    onBack: () -> Unit,
    onOpenWatchHelp: () -> Unit
) {
    val context = LocalContext.current
    var diagnostics by remember { mutableStateOf(ReminderDiagnostics.read(context, scheduler)) }
    val refresh = { diagnostics = ReminderDiagnostics.read(context, scheduler) }
    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose { }
    }
    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    var testAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var testDegraded by rememberSaveable { mutableStateOf(false) }
    val testMessage = testAt?.let { at ->
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
        stringResource(
            if (testDegraded) R.string.reminders_test_scheduled_degraded else R.string.reminders_test_scheduled,
            time
        )
    }
    RemindersSettingsContent(
        diagnostics = diagnostics,
        testMessage = testMessage,
        actions = RemindersSettingsActions(
            onBack = onBack,
            onFixNotifications = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotifications.canPost(context)) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.openSettings(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                }
            },
            onFixExactAlarms = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.openSettings(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())
                    )
                }
            },
            // Pas de REQUEST_IGNORE_BATTERY_OPTIMIZATIONS (encadrée par Play, ADR 003) : liste système.
            onFixBattery = { context.openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
            onOpenAppSettings = {
                context.openSettings(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                )
            },
            onTest = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotifications.canPost(context)) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                val (at, mechanism) = scheduleTest()
                testAt = at
                testDegraded = mechanism == ReminderScheduler.Mechanism.WINDOW
            },
            onOpenWatchHelp = onOpenWatchHelp
        )
    )
}

/** Ouvre un écran système ; repli sur les infos de l'appli si l'écran n'existe pas sur ce téléphone. */
private fun Context.openSettings(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * « Rappels & batterie », sans état (architecture §9 point 7) : état global (prêt / fiabilité réduite), autorisations
 * avec lien système, guide Samsung, « Tester un rappel dans 1 min », lien vers l'aide montre / compteur.
 */
@Composable
fun RemindersSettingsContent(
    diagnostics: ReminderDiagnostics,
    testMessage: String?,
    actions: RemindersSettingsActions
) {
    val palette = LocalFuelPalette.current
    SubScreen(titleRes = R.string.reminders_title, onBack = actions.onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                stringResource(
                    if (diagnostics.degraded) R.string.reminders_status_degraded else R.string.reminders_status_ok
                ),
                style = MaterialTheme.typography.titleMedium,
                color = if (diagnostics.degraded) palette.error else palette.primary
            )
            PermissionRow(
                R.string.reminders_perm_notifications,
                if (diagnostics.notifications) {
                    R.string.reminders_notifications_ok
                } else {
                    R.string.reminders_notifications_ko
                },
                diagnostics.notifications,
                actions.onFixNotifications
            )
            PermissionRow(
                R.string.reminders_perm_exact,
                if (diagnostics.exactAlarms) R.string.reminders_exact_ok else R.string.reminders_exact_ko,
                diagnostics.exactAlarms,
                actions.onFixExactAlarms
            )
            PermissionRow(
                R.string.reminders_perm_battery,
                if (diagnostics.batteryUnrestricted) R.string.reminders_battery_ok else R.string.reminders_battery_ko,
                diagnostics.batteryUnrestricted,
                actions.onFixBattery
            )
            HorizontalDivider()
            SectionTitle(if (diagnostics.samsung) R.string.reminders_samsung_title else R.string.reminders_brand_title)
            if (!diagnostics.samsung) {
                Text(stringResource(R.string.reminders_brand_intro), style = MaterialTheme.typography.bodyMedium)
            }
            Text(stringResource(R.string.reminders_samsung_steps), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = actions.onOpenAppSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.reminders_open_app_settings)) }
            HorizontalDivider()
            SectionTitle(R.string.reminders_test_title)
            Text(stringResource(R.string.reminders_test_intro), style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = actions.onTest,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.reminders_test_button)) }
            testMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            HorizontalDivider()
            TextButton(
                onClick = actions.onOpenWatchHelp,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.watch_help_title)) }
        }
    }
}

@Composable
private fun SectionTitle(@StringRes title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun PermissionRow(@StringRes title: Int, @StringRes summary: Int, ok: Boolean, onFix: () -> Unit) {
    val palette = LocalFuelPalette.current
    val titleText = stringResource(title)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(titleText, style = MaterialTheme.typography.bodyLarge)
            // L'état est écrit (« Autorisées », « Refusées… ») : la couleur ne fait que le doubler.
            Text(
                stringResource(summary),
                style = MaterialTheme.typography.bodyMedium,
                color = if (ok) palette.onSurfaceVariant else palette.error
            )
        }
        if (!ok) {
            val fixFor = stringResource(R.string.reminders_fix_for, titleText)
            TextButton(
                onClick = onFix,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = fixFor }
            ) { Text(stringResource(R.string.reminders_fix)) }
        }
    }
}

/** Aide « Voir les rappels sur ma montre / mon compteur » (RAP-2 CA3) : texte seul, aucune intégration (§8.3). */
@Composable
fun WatchHelpScreen(onBack: () -> Unit, onOpenNotificationSettings: () -> Unit) {
    SubScreen(titleRes = R.string.watch_help_title, onBack = onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            Text(stringResource(R.string.watch_intro), style = MaterialTheme.typography.bodyLarge)
            SectionTitle(R.string.watch_garmin_title)
            listOf(
                R.string.watch_garmin_step1,
                R.string.watch_garmin_step2,
                R.string.watch_garmin_step3,
                R.string.watch_garmin_step4
            ).forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
            SectionTitle(R.string.watch_phone_title)
            Text(stringResource(R.string.watch_phone_text), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = onOpenNotificationSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.watch_open_notifications)) }
            SectionTitle(R.string.watch_other_title)
            Text(stringResource(R.string.watch_other_text), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.watch_tip), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Ouvre les réglages des notifications de l'appli (canaux « Prises » et « Séance en cours »). */
fun openAppNotificationSettings(context: Context) {
    context.openSettings(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )
}

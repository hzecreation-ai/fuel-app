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
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.fuel.R
import app.fuel.reminders.ReminderNotifications
import app.fuel.reminders.ReminderScheduler
import app.fuel.ui.components.FuelButton
import app.fuel.ui.components.FuelButtonSize
import app.fuel.ui.components.FuelButtonVariant
import app.fuel.ui.components.InfoBlock
import app.fuel.ui.components.InfoBlockVariant
import app.fuel.ui.components.SectionHeader
import app.fuel.ui.components.SegmentPosition
import app.fuel.ui.components.SegmentedBlock
import app.fuel.ui.components.SegmentedGroup
import app.fuel.ui.components.SegmentedItem
import app.fuel.ui.components.StatusPill
import app.fuel.ui.components.SubScreen
import app.fuel.ui.theme.FuelDimens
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

    /** État global (ticket 078) : bloqué sans notifications, réduit sans alarmes exactes, prêt sinon. */
    val health: ReminderHealth
        get() = when {
            !notifications -> ReminderHealth.Blocked
            !exactAlarms -> ReminderHealth.Reduced
            else -> ReminderHealth.Ready
        }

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
    val (diagnostics, refresh) = rememberRefreshableDiagnostics(scheduler)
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

/** Diagnostic des rappels, relu à chaque retour sur l'écran (l'utilisateur revient des réglages du système). */
@Composable
fun rememberReminderDiagnostics(scheduler: ReminderScheduler): ReminderDiagnostics =
    rememberRefreshableDiagnostics(scheduler).first

@Composable
private fun rememberRefreshableDiagnostics(scheduler: ReminderScheduler): Pair<ReminderDiagnostics, () -> Unit> {
    val context = LocalContext.current
    var diagnostics by remember { mutableStateOf(ReminderDiagnostics.read(context, scheduler)) }
    val refresh = { diagnostics = ReminderDiagnostics.read(context, scheduler) }
    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose { }
    }
    return diagnostics to refresh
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
 * « Rappels & batterie », sans état (architecture §9 point 7, ticket 078) : état global en pastille (prêts, fiabilité
 * réduite, bloqués), autorisations en liste segmentée (pastille couleur + icône + mot, phrase, « Régler » vers l'écran
 * système), guide de la batterie, « Tester un rappel dans 1 min », lien vers l'aide montre / compteur.
 */
@Composable
fun RemindersSettingsContent(
    diagnostics: ReminderDiagnostics,
    testMessage: String?,
    actions: RemindersSettingsActions
) {
    SubScreen(titleRes = R.string.reminders_title, onBack = actions.onBack) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.blockGap),
            modifier = Modifier.padding(vertical = FuelDimens.blockGap)
        ) {
            GlobalStatus(diagnostics)
            SegmentedGroup {
                PermissionRow(
                    R.string.reminders_perm_notifications,
                    if (diagnostics.notifications) {
                        R.string.reminders_notifications_ok
                    } else {
                        R.string.reminders_notifications_ko
                    },
                    permissionPill(diagnostics.notifications, blocking = true),
                    SegmentPosition.First,
                    actions.onFixNotifications.takeUnless { diagnostics.notifications }
                )
                PermissionRow(
                    R.string.reminders_perm_exact,
                    if (diagnostics.exactAlarms) R.string.reminders_exact_ok else R.string.reminders_exact_ko,
                    permissionPill(diagnostics.exactAlarms, blocking = false),
                    SegmentPosition.Middle,
                    actions.onFixExactAlarms.takeUnless { diagnostics.exactAlarms }
                )
                PermissionRow(
                    R.string.reminders_perm_battery,
                    if (diagnostics.batteryUnrestricted) {
                        R.string.reminders_battery_ok
                    } else {
                        R.string.reminders_battery_ko
                    },
                    permissionPill(diagnostics.batteryUnrestricted, blocking = false),
                    SegmentPosition.Last,
                    actions.onFixBattery.takeUnless { diagnostics.batteryUnrestricted }
                )
            }
            Column {
                SectionHeader(
                    if (diagnostics.samsung) R.string.reminders_samsung_title else R.string.reminders_brand_title
                )
                if (!diagnostics.samsung) {
                    Text(
                        stringResource(R.string.reminders_brand_intro),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(bottom = FuelDimens.targetGap)
                    )
                }
                Text(stringResource(R.string.reminders_samsung_steps), style = MaterialTheme.typography.bodyLarge)
            }
            FuelButton(
                text = stringResource(R.string.reminders_open_app_settings),
                onClick = actions.onOpenAppSettings,
                variant = FuelButtonVariant.Outline,
                size = FuelButtonSize.Medium,
                modifier = Modifier.fillMaxWidth()
            )
            Column {
                SectionHeader(R.string.reminders_test_title)
                Text(stringResource(R.string.reminders_test_intro), style = MaterialTheme.typography.bodyLarge)
            }
            FuelButton(
                text = stringResource(R.string.reminders_test_button),
                onClick = actions.onTest,
                variant = FuelButtonVariant.Tonal,
                modifier = Modifier.fillMaxWidth()
            )
            testMessage?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            SegmentedGroup(Modifier.padding(top = FuelDimens.blockGap)) {
                SegmentedItem(
                    title = stringResource(R.string.watch_help_title),
                    position = SegmentPosition.Single,
                    onClick = actions.onOpenWatchHelp,
                    leading = { LineIcon(R.drawable.ic_settings_watch) },
                    trailing = { LineIcon(R.drawable.ic_kit_chevron_right) }
                )
            }
        }
    }
}

/** État global : pastille (couleur + icône + mot) et phrase d'explication. */
@Composable
private fun GlobalStatus(diagnostics: ReminderDiagnostics) {
    val pill = diagnostics.health.pill()
    SegmentedGroup {
        SegmentedBlock(position = SegmentPosition.Single, hero = true) {
            Column(
                verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.blockPadding)
                    .semantics(mergeDescendants = true) {}
            ) {
                StatusPill(pill.state, stringResource(pill.label))
                // BUG-151 : la phrase suit le même état que la pastille et ne la répète pas.
                Text(stringResource(diagnostics.health.sentence()), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/**
 * Autorisation du diagnostic : titre, pastille d'état, phrase ; « Régler » (vers l'écran système) si elle manque, lu
 * « Régler : <autorisation> ».
 */
@Composable
private fun PermissionRow(
    @StringRes title: Int,
    @StringRes summary: Int,
    pill: SettingsValue,
    position: SegmentPosition,
    onFix: (() -> Unit)?
) {
    val titleText = stringResource(title)
    SegmentedItem(
        position = position,
        trailing = onFix?.let { fix ->
            {
                val fixFor = stringResource(R.string.reminders_fix_for, titleText)
                FuelButton(
                    text = stringResource(R.string.reminders_fix),
                    onClick = fix,
                    variant = FuelButtonVariant.Tonal,
                    size = FuelButtonSize.Medium,
                    modifier = Modifier.semantics { contentDescription = fixFor }
                )
            }
        }
    ) {
        Text(titleText, style = MaterialTheme.typography.titleSmall)
        StatusPill(
            pill.state,
            stringResource(pill.label),
            modifier = Modifier.padding(vertical = FuelDimens.targetGap)
        )
        Text(
            stringResource(summary),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalFuelPalette.current.onSurfaceVariant
        )
    }
}

/** Icône au trait décorative de 24 dp (le libellé de la ligne suffit). */
@Composable
private fun LineIcon(@DrawableRes icon: Int) {
    Icon(
        painterResource(icon),
        contentDescription = null,
        tint = LocalFuelPalette.current.onSurfaceVariant,
        modifier = Modifier.size(FuelDimens.icon)
    )
}

/** Aide « Voir les rappels sur ma montre / mon compteur » (RAP-2 CA3) : texte seul, aucune intégration (§8.3). */
@Composable
fun WatchHelpScreen(onBack: () -> Unit, onOpenNotificationSettings: () -> Unit) {
    SubScreen(titleRes = R.string.watch_help_title, onBack = onBack) {
        Column(
            verticalArrangement = Arrangement.spacedBy(FuelDimens.targetGap),
            modifier = Modifier.padding(vertical = FuelDimens.blockGap)
        ) {
            Text(stringResource(R.string.watch_intro), style = MaterialTheme.typography.bodyLarge)
            SectionHeader(R.string.watch_garmin_title)
            listOf(
                R.string.watch_garmin_step1,
                R.string.watch_garmin_step2,
                R.string.watch_garmin_step3,
                R.string.watch_garmin_step4
            ).forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyLarge) }
            // Ticket 126 (RAP-2 CA3) : rappel de départ relayé avec ses actions ; limite des compteurs sans le nommer.
            SectionHeader(R.string.watch_departure_title)
            listOf(
                R.string.watch_departure_text,
                R.string.watch_departure_text_more,
                R.string.watch_departure_devices
            ).forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyLarge) }
            SectionHeader(R.string.watch_phone_title)
            Text(stringResource(R.string.watch_phone_text), style = MaterialTheme.typography.bodyLarge)
            FuelButton(
                text = stringResource(R.string.watch_open_notifications),
                onClick = onOpenNotificationSettings,
                variant = FuelButtonVariant.Outline,
                size = FuelButtonSize.Medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = FuelDimens.targetGap)
            )
            SectionHeader(R.string.watch_other_title)
            Text(stringResource(R.string.watch_other_text), style = MaterialTheme.typography.bodyLarge)
            InfoBlock(
                variant = InfoBlockVariant.Info,
                text = stringResource(R.string.watch_tip),
                modifier = Modifier.padding(top = FuelDimens.blockGap)
            )
        }
    }
}

/** Ouvre les réglages des notifications de l'appli (canaux « Prises » et « Séance en cours »). */
fun openAppNotificationSettings(context: Context) {
    context.openSettings(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )
}

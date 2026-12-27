package app.fuel.navigation

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fuel.AppContainer
import app.fuel.data.db.entity.SessionEntity
import app.fuel.domain.PlannedSessionReadiness
import app.fuel.reminders.ReminderNotifications
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Autorisation des notifications à demander (Android 13+, pas encore accordée). */
internal fun needsNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderNotifications.canPost(context)

/**
 * Demande anticipée de l'autorisation des notifications pour le rappel de départ (ticket 126, ADR 015 § 3.6 et Q5,
 * maquette 126 écran 7), sans écran de plus : juste après l'enregistrement des horaires d'une séance qui peut avoir
 * un rappel (séance simple, vélo, course ou trail, à venir), ou quand on rallume l'interrupteur (session `null`) ;
 * seulement si le réglage est actif et l'autorisation manque. Accordée : le rappel est recalculé tout de suite (aucune
 * écriture en base ne le relancerait). Refusée : [onRefused] (message « Sans notifications… » avec « Régler »).
 */
@Composable
internal fun rememberDepartureNotificationRequest(
    container: AppContainer,
    onRefused: () -> Unit = {}
): (session: SessionEntity?, force: Boolean) -> Unit {
    val context = LocalContext.current
    val enabledFlow =
        remember(container) { container.data.profileRepository.profile.map { it.departureReminderEnabled } }
    val enabled by enabledFlow.collectAsStateWithLifecycle(initialValue = false)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            container.appScope.launch(CoroutineName("departure-permission")) { container.departureReminders.sync() }
        } else {
            onRefused()
        }
    }
    return { session, force ->
        val concerned = session == null ||
            (PlannedSessionReadiness.departureKind(session) && session.plannedStartAt > container.clock.millis())
        if ((force || enabled) && concerned && needsNotificationPermission(context)) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

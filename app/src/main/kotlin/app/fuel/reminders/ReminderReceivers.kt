package app.fuel.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.fuel.FuelApplication
import app.fuel.data.model.IntakeStatus
import kotlinx.coroutines.launch

/**
 * Exécute [block] hors du thread principal (accès Room `suspend`) en gardant le récepteur vivant (`goAsync`) jusqu'à
 * la fin, dans la limite des ~10 s accordées à une diffusion.
 */
private fun BroadcastReceiver.runAsync(context: Context, block: suspend (LiveSessionController) -> Unit) {
    val pending = goAsync()
    val container = (context.applicationContext as FuelApplication).container
    container.appScope.launch {
        try {
            block(container.liveSession)
        } catch (e: RuntimeException) {
            Log.e("ReminderReceivers", "Traitement du rappel en échec", e)
        } finally {
            pending.finish()
        }
    }
}

/** Reçoit l'alarme d'un rappel et publie la notification « Prises » (ou le rappel de test). */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TEST -> ReminderNotifications.showTest(context)

            ACTION_REMINDER -> {
                val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1)
                val key = intent.getStringExtra(EXTRA_KEY) ?: return
                runAsync(context) { it.onAlarm(sessionId, key) }
            }
        }
    }

    companion object {
        const val ACTION_REMINDER = "app.fuel.reminders.action.REMINDER"
        const val ACTION_TEST = "app.fuel.reminders.action.TEST"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_KEY = "key"
    }
}

/** Actions « Pris » / « Sauté » / « Pause » / « Reprendre » des notifications (téléphone ou montre). */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1)
        when (intent.action) {
            ACTION_TAKEN, ACTION_SKIPPED -> {
                val intakeId = intent.getLongExtra(EXTRA_INTAKE_ID, -1)
                val status = if (intent.action == ACTION_TAKEN) IntakeStatus.TAKEN else IntakeStatus.SKIPPED
                runAsync(context) { it.decide(sessionId, intakeId, status) }
            }

            // M4 : sans effet si la notification vient d'une autre séance que la séance active.
            ACTION_PAUSE -> runAsync(context) { it.pause(expectedSessionId = sessionId) }

            ACTION_RESUME -> runAsync(context) { it.resume(expectedSessionId = sessionId) }
        }
    }

    companion object {
        const val ACTION_TAKEN = "app.fuel.reminders.action.TAKEN"
        const val ACTION_SKIPPED = "app.fuel.reminders.action.SKIPPED"
        const val ACTION_PAUSE = "app.fuel.reminders.action.PAUSE"
        const val ACTION_RESUME = "app.fuel.reminders.action.RESUME"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_INTAKE_ID = "intake_id"
    }
}

/**
 * Reprogramme les alarmes d'une séance en cours après redémarrage, mise à jour de l'appli ou octroi de
 * l'autorisation « Alarmes et rappels » (les alarmes ne survivent pas à un redémarrage).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
            -> runAsync(context) { it.reschedule() }
        }
    }
}

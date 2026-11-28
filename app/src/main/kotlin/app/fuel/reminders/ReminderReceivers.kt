package app.fuel.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fuel.FuelApplication

private val Context.reminderController: ReminderController
    get() = (applicationContext as FuelApplication).container.reminderController

/** Reçoit l'alarme d'une prise et publie la notification « Prises ». */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INTAKE) return
        val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1)
        val index = intent.getIntExtra(EXTRA_INDEX, -1)
        context.reminderController.onAlarm(sessionId, index)
    }

    companion object {
        const val ACTION_INTAKE = "app.fuel.reminders.action.INTAKE"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_INDEX = "index"
    }
}

/** Actions « Pris » / « Sauté » de la notification (depuis le téléphone ou relayées par la montre). */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val taken = when (intent.action) {
            ACTION_TAKEN -> true
            ACTION_SKIPPED -> false
            else -> return
        }
        context.reminderController.onAction(
            sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1),
            index = intent.getIntExtra(EXTRA_INDEX, -1),
            taken = taken
        )
    }

    companion object {
        const val ACTION_TAKEN = "app.fuel.reminders.action.TAKEN"
        const val ACTION_SKIPPED = "app.fuel.reminders.action.SKIPPED"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_INDEX = "index"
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
            -> context.reminderController.reschedule(intent.action.orEmpty().substringAfterLast('.'))
        }
    }
}

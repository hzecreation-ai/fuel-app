package app.fuel.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.fuel.AppContainer
import app.fuel.FuelApplication
import app.fuel.data.model.IntakeStatus
import app.fuel.launchUntilFinished
import app.fuel.runSuspendCatching

/**
 * Exécute [block] hors du thread principal (accès Room `suspend`) en gardant le récepteur vivant (`goAsync`) jusqu'à
 * la fin, dans la limite des ~10 s accordées à une diffusion. Seul appel autorisé à `goAsync()` (ADR 007).
 *
 * Ticket 044 : `finish()` est appelé une seule fois quelle que soit l'issue ; une erreur (y compris une `Error`)
 * remonte ensuite au gestionnaire commun de `appScope` (journal, sans plantage) sous le nom [name]. Pas de
 * `withTimeout` : couper un traitement sous le verrou du contrôleur serait plus risqué que dépasser le délai.
 */
private fun BroadcastReceiver.runAsync(context: Context, name: String, block: suspend (AppContainer) -> Unit) {
    val pending = goAsync()
    val container = (context.applicationContext as FuelApplication).container
    container.appScope.launchUntilFinished(name, finish = pending::finish) { block(container) }
}

/** [runAsync] pour la séance en cours. */
private fun BroadcastReceiver.runLive(context: Context, name: String, block: suspend (LiveSessionController) -> Unit) =
    runAsync(context, name) { block(it.liveSession) }

/** [runAsync] pour le rappel de départ (ticket 126). */
private fun BroadcastReceiver.runDeparture(
    context: Context,
    name: String,
    block: suspend (DepartureReminders) -> Unit
) = runAsync(context, name) { block(it.departureReminders) }

/** Reçoit l'alarme d'un rappel et publie la notification « Prises » (ou le rappel de test). */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TEST -> ReminderNotifications.showTest(context)

            // Ticket 126 : heure prévue, relance ou retrait du rappel de départ (alarme unique, ADR 015 § 3.1).
            ACTION_DEPARTURE -> runDeparture(context, "receiver-departure") { it.sync(alert = true) }

            ACTION_REMINDER -> {
                val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1)
                val key = intent.getStringExtra(EXTRA_KEY) ?: return
                runLive(context, "receiver-alarm") { it.onAlarm(sessionId, key) }
            }
        }
    }

    companion object {
        const val ACTION_REMINDER = "app.fuel.reminders.action.REMINDER"
        const val ACTION_TEST = "app.fuel.reminders.action.TEST"
        const val ACTION_DEPARTURE = "app.fuel.reminders.action.DEPARTURE"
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
                val name = if (status == IntakeStatus.TAKEN) "receiver-taken" else "receiver-skipped"
                runLive(context, name) { it.decide(sessionId, intakeId, status) }
            }

            // M4 : sans effet si la notification vient d'une autre séance que la séance active.
            ACTION_PAUSE -> runLive(context, "receiver-pause") { it.pause(expectedSessionId = sessionId) }

            ACTION_RESUME -> runLive(context, "receiver-resume") { it.resume(expectedSessionId = sessionId) }

            // Ticket 126 : rappel de départ (téléphone ou montre). Seul « Démarrer » démarre une séance (CA14).
            ACTION_DEPARTURE_START, ACTION_DEPARTURE_SNOOZE, ACTION_DEPARTURE_STOP, ACTION_DEPARTURE_DISMISSED -> {
                val key = DepartureKey(sessionId, intent.getLongExtra(EXTRA_PLANNED_START_AT, -1))
                when (intent.action) {
                    ACTION_DEPARTURE_START -> runDeparture(context, "receiver-departure-start") { it.start(key) }
                    ACTION_DEPARTURE_SNOOZE -> runDeparture(context, "receiver-departure-snooze") { it.snooze(key) }
                    ACTION_DEPARTURE_STOP -> runDeparture(context, "receiver-departure-stop") { it.stop(key) }
                    else -> runDeparture(context, "receiver-departure-dismissed") { it.snooze(key, dismissed = true) }
                }
            }
        }
    }

    companion object {
        const val ACTION_TAKEN = "app.fuel.reminders.action.TAKEN"
        const val ACTION_SKIPPED = "app.fuel.reminders.action.SKIPPED"
        const val ACTION_PAUSE = "app.fuel.reminders.action.PAUSE"
        const val ACTION_RESUME = "app.fuel.reminders.action.RESUME"
        const val ACTION_DEPARTURE_START = "app.fuel.reminders.action.DEPARTURE_START"
        const val ACTION_DEPARTURE_SNOOZE = "app.fuel.reminders.action.DEPARTURE_SNOOZE"
        const val ACTION_DEPARTURE_STOP = "app.fuel.reminders.action.DEPARTURE_STOP"
        const val ACTION_DEPARTURE_DISMISSED = "app.fuel.reminders.action.DEPARTURE_DISMISSED"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_INTAKE_ID = "intake_id"
        const val EXTRA_PLANNED_START_AT = "planned_start_at"
    }
}

/**
 * Reprogramme les alarmes d'une séance en cours et le rappel de départ (ticket 126) après redémarrage, mise à jour
 * de l'appli, octroi de l'autorisation « Alarmes et rappels », mise à l'heure ou changement de fuseau (les alarmes ne
 * survivent pas à un redémarrage ; ADR 015 § 3.7).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
            -> runAsync(context, "receiver-boot") { container ->
                // Chaque filet est tenté même si l'autre échoue ; la première erreur remonte ensuite (ADR 007).
                val failure = runSuspendCatching { container.liveSession.reschedule() }.exceptionOrNull()
                container.departureReminders.sync()
                failure?.let { throw it }
            }
        }
    }
}

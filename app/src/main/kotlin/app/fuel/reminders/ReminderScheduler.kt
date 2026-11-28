package app.fuel.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.net.toUri
import app.fuel.MainActivity

/**
 * Programme une alarme par prise (ADR 003, option 3). Le mécanisme dépend de la variante et de
 * l'autorisation « Alarmes et rappels » : sans elle, repli sur `setWindow` (fiabilité réduite).
 */
class ReminderScheduler(
    private val context: Context,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val elapsedClock: () -> Long = SystemClock::elapsedRealtime
) {
    private val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java)

    enum class Mechanism { EXACT_ALLOW_WHILE_IDLE, ALARM_CLOCK, WINDOW }

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    /** Programme toutes les prises en attente ; retourne le mécanisme effectivement utilisé. */
    fun scheduleAll(session: PocSession): Mechanism? =
        ReminderPlan.pendingIndices(session).map { schedule(session, it) }.lastOrNull()

    fun schedule(session: PocSession, index: Int): Mechanism {
        val plannedWall = ReminderPlan.plannedWallMs(session, index)
        val nowWall = wallClock()
        val triggerElapsed = elapsedClock() + (plannedWall - nowWall).coerceAtLeast(0)
        val operation = alarmIntent(session.id, index)
        if (canScheduleExact()) {
            try {
                return when (session.variant) {
                    AlarmVariant.EXACT_ALLOW_WHILE_IDLE -> {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.ELAPSED_REALTIME_WAKEUP,
                            triggerElapsed,
                            operation
                        )
                        Mechanism.EXACT_ALLOW_WHILE_IDLE
                    }

                    AlarmVariant.ALARM_CLOCK -> {
                        // setAlarmClock n'accepte qu'une heure murale (RTC_WAKEUP).
                        val info = AlarmManager.AlarmClockInfo(plannedWall.coerceAtLeast(nowWall), showIntent())
                        alarmManager.setAlarmClock(info, operation)
                        Mechanism.ALARM_CLOCK
                    }
                }
            } catch (e: SecurityException) {
                // Autorisation retirée entre la vérification et l'appel : on bascule sur le repli.
                Log.w(TAG, "Alarme exacte refusée, repli sur setWindow", e)
            }
        }
        alarmManager.setWindow(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, FALLBACK_WINDOW_MS, operation)
        return Mechanism.WINDOW
    }

    fun cancelAll(session: PocSession) {
        for (index in 1..session.intakeCount) {
            val pending = PendingIntent.getBroadcast(
                context,
                index,
                baseIntent(index),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pending != null) {
                alarmManager.cancel(pending)
                pending.cancel()
            }
        }
    }

    private fun baseIntent(index: Int): Intent = Intent(context, AlarmReceiver::class.java)
        .setAction(AlarmReceiver.ACTION_INTAKE)
        // Donnée unique par prise : un PendingIntent distinct pour chacune.
        .setData("fuel-poc://intake/$index".toUri())

    private fun alarmIntent(sessionId: Long, index: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        index,
        baseIntent(index)
            .putExtra(AlarmReceiver.EXTRA_SESSION_ID, sessionId)
            .putExtra(AlarmReceiver.EXTRA_INDEX, index),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun showIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        SHOW_ALARM_REQUEST_CODE,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    companion object {
        private const val TAG = "ReminderScheduler"

        // Distinct du PendingIntent d'ouverture des notifications (ReminderNotifications).
        private const val SHOW_ALARM_REQUEST_CODE = 2

        /** Fenêtre demandée en mode dégradé ; Android 12+ la porte en pratique à 10 min. */
        const val FALLBACK_WINDOW_MS = 60_000L
    }
}

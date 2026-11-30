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

/** Méthode `AlarmManager` utilisée pour chaque rappel (ADR 003, variantes A et B du ticket 002). */
enum class AlarmVariant {
    /** Variante A, retenue : `setExactAndAllowWhileIdle` (horloge `ELAPSED_REALTIME_WAKEUP`). */
    EXACT_ALLOW_WHILE_IDLE,

    /** Variante B, en réserve : `setAlarmClock` (sort de Doze, affiche l'icône réveil). */
    ALARM_CLOCK
}

/**
 * Programme une alarme par rappel (ADR 003, option 3). Le mécanisme dépend de la variante et de l'autorisation
 * « Alarmes et rappels » : sans elle, repli sur `setWindow` (fiabilité réduite).
 */
class ReminderScheduler(
    private val context: Context,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val elapsedClock: () -> Long = SystemClock::elapsedRealtime,
    private val variant: AlarmVariant = AlarmVariant.EXACT_ALLOW_WHILE_IDLE
) {
    private val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java)

    enum class Mechanism { EXACT_ALLOW_WHILE_IDLE, ALARM_CLOCK, WINDOW }

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    /** Programme le rappel [key] de la séance [sessionId] à l'heure murale [plannedWallMs]. */
    fun schedule(sessionId: Long, key: String, plannedWallMs: Long): Mechanism =
        set(plannedWallMs, alarmIntent(sessionId, key, PendingIntent.FLAG_UPDATE_CURRENT)!!)

    /** « Tester un rappel dans 1 min » (écran Rappels & batterie) : même mécanisme qu'un vrai rappel. */
    fun scheduleTest(plannedWallMs: Long): Mechanism = set(plannedWallMs, testIntent())

    /** Annule l'alarme de test « dans 1 min » si elle est programmée (« Supprimer toutes mes données », ticket 017). */
    fun cancelTest() {
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_TEST)
                .setData("fuel://reminder/test".toUri()),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        alarmManager.cancel(pending)
        pending.cancel()
    }

    /** Annule les alarmes des rappels [keys] de la séance [sessionId] (celles qui n'existent pas sont ignorées). */
    fun cancel(sessionId: Long, keys: Collection<String>) {
        for (key in keys) {
            val pending = alarmIntent(sessionId, key, PendingIntent.FLAG_NO_CREATE) ?: continue
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }

    private fun set(plannedWall: Long, operation: PendingIntent): Mechanism {
        val nowWall = wallClock()
        val triggerElapsed = elapsedClock() + (plannedWall - nowWall).coerceAtLeast(0)
        if (canScheduleExact()) {
            try {
                return when (variant) {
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

    private fun alarmIntent(sessionId: Long, key: String, flag: Int): PendingIntent? = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, AlarmReceiver::class.java)
            .setAction(AlarmReceiver.ACTION_REMINDER)
            // Donnée unique par rappel : un PendingIntent distinct pour chacun, retrouvable pour l'annuler.
            .setData("fuel://reminder/$sessionId/$key".toUri())
            .putExtra(AlarmReceiver.EXTRA_SESSION_ID, sessionId)
            .putExtra(AlarmReceiver.EXTRA_KEY, key),
        flag or PendingIntent.FLAG_IMMUTABLE
    )

    private fun testIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, AlarmReceiver::class.java)
            .setAction(AlarmReceiver.ACTION_TEST)
            .setData("fuel://reminder/test".toUri()),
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

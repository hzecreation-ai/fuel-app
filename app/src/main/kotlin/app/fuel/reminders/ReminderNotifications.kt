package app.fuel.reminders

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import app.fuel.MainActivity
import app.fuel.R
import java.text.DateFormat
import java.util.Date

/**
 * Notifications des rappels (architecture §8.3) :
 * - canal « Prises » haute importance (son + vibration), relayé sur la montre / le compteur ;
 * - canal « Séance en cours » silencieux pour la notification du service, séparé pour ne pas encombrer la montre.
 */
object ReminderNotifications {
    const val CHANNEL_INTAKES = "intakes"
    const val CHANNEL_LIVE = "live_session"
    const val LIVE_NOTIFICATION_ID = 1
    private const val OPEN_APP_REQUEST_CODE = 1
    private val VIBRATION = longArrayOf(0, 400, 200, 400)

    fun intakeNotificationId(index: Int) = 1000 + index

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val intakes = NotificationChannel(
            CHANNEL_INTAKES,
            context.getString(R.string.channel_intakes_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_intakes_description)
            enableVibration(true)
            vibrationPattern = VIBRATION
        }
        val live = NotificationChannel(
            CHANNEL_LIVE,
            context.getString(R.string.channel_live_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.channel_live_description)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannels(listOf(intakes, live))
    }

    fun canPost(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

    /**
     * Notifications réellement visibles : autorisées pour l'appli **et** canal « Prises » non désactivé.
     * Journalisé à chaque prise (`notif_ok=`) pour distinguer « alarme en retard » de « notification masquée ».
     */
    fun notificationsOk(context: Context): Boolean {
        val compat = NotificationManagerCompat.from(context)
        val channel = compat.getNotificationChannel(CHANNEL_INTAKES)
        return compat.areNotificationsEnabled() &&
            (channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE)
    }

    fun intakeTitle(context: Context, session: PocSession, index: Int): String = ReminderPlan.fitNotificationText(
        context.getString(
            R.string.intake_title,
            index,
            session.intakeCount,
            ReminderPlan.formatSessionTime(ReminderPlan.sessionTimeMs(session, index))
        )
    )

    fun showIntake(context: Context, session: PocSession, index: Int) {
        if (!canPost(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_INTAKES)
            .setSmallIcon(R.drawable.ic_stat_fuel)
            .setContentTitle(intakeTitle(context, session, index))
            .setContentText(ReminderPlan.fitNotificationText(context.getString(R.string.intake_text)))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(VIBRATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .addAction(0, context.getString(R.string.action_taken), actionIntent(context, session.id, index, true))
            .addAction(0, context.getString(R.string.action_skipped), actionIntent(context, session.id, index, false))
            .build()
        safeNotify(context, intakeNotificationId(index), notification)
    }

    fun cancelIntake(context: Context, index: Int) {
        NotificationManagerCompat.from(context).cancel(intakeNotificationId(index))
    }

    /** Notification du service ; [session] nul : notification minimale (le service s'arrête aussitôt). */
    fun buildLive(context: Context, session: PocSession?, degraded: Boolean): Notification {
        val next = session?.let(ReminderPlan::nextPending)
        val text = when {
            session == null -> context.getString(R.string.live_done)

            session.status == SessionStatus.PAUSED -> context.getString(R.string.live_paused)

            next == null -> context.getString(R.string.live_done)

            else -> context.getString(
                R.string.live_next,
                next,
                session.intakeCount,
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ReminderPlan.plannedWallMs(session, next)))
            )
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_stat_fuel)
            .setContentTitle(context.getString(if (degraded) R.string.live_title_degraded else R.string.live_title))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setLocalOnly(true)
            .setContentIntent(openAppIntent(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (session?.status == SessionStatus.RUNNING) {
            builder.setUsesChronometer(true).setShowWhen(true).setWhen(session.startWallMs + session.pausedTotalMs)
        }
        return builder.build()
    }

    fun updateLive(context: Context, session: PocSession, degraded: Boolean) {
        if (!canPost(context)) return
        safeNotify(context, LIVE_NOTIFICATION_ID, buildLive(context, session, degraded))
    }

    /** Autorisation vérifiée par [canPost] ; elle peut être retirée entre-temps : on ignore alors la notification. */
    private fun safeNotify(context: Context, id: Int, notification: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            Log.w("ReminderNotifications", "Notification refusée", e)
        }
    }

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        OPEN_APP_REQUEST_CODE,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun actionIntent(context: Context, sessionId: Long, index: Int, taken: Boolean): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(
                if (taken) NotificationActionReceiver.ACTION_TAKEN else NotificationActionReceiver.ACTION_SKIPPED
            )
            .setData("fuel-poc://action/$index/$taken".toUri())
            .putExtra(NotificationActionReceiver.EXTRA_SESSION_ID, sessionId)
            .putExtra(NotificationActionReceiver.EXTRA_INDEX, index)
        return PendingIntent.getBroadcast(
            context,
            index * 2 + if (taken) 0 else 1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

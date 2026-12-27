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
import app.fuel.data.model.SessionStatus
import app.fuel.feature.session.SessionFormat
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

/**
 * Notifications des rappels (architecture §8.3) :
 * - canal « Prises » haute importance (son + vibration), relayé sur la montre / le compteur ; titre et texte
 *   ≤ 40 caractères ; la notification de prise précédente est annulée à chaque nouvelle (pas de regroupement
 *   système à partir de 4, note du ticket 002 ; design 015) ;
 * - canal « Séance en cours » silencieux pour la notification du service, séparé pour ne pas encombrer la montre.
 */
object ReminderNotifications {
    const val CHANNEL_INTAKES = "intakes"
    const val CHANNEL_LIVE = "live_session"
    const val LIVE_NOTIFICATION_ID = 1
    const val TEST_NOTIFICATION_ID = 3
    private const val INTAKE_NOTIFICATION_BASE = 10_000
    private const val INTAKE_NOTIFICATION_RANGE = 100_000
    private const val OPEN_APP_REQUEST_CODE = 1
    private const val MS_PER_MINUTE = 60_000L
    private val VIBRATION = longArrayOf(0, 400, 200, 400)

    fun reminderNotificationId(key: String): Int =
        INTAKE_NOTIFICATION_BASE + abs(key.hashCode() % INTAKE_NOTIFICATION_RANGE)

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
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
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
        // Ticket 126 : canal « Départ » du rappel de départ (réglable à part dans Android et Garmin Connect).
        manager.createNotificationChannels(listOf(intakes, live, DepartureNotifications.channel(context)))
    }

    /** Autorisation d'exécution des notifications (Android 13+). */
    fun canPost(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

    /** Notifications réellement visibles : autorisées pour l'appli **et** canal « Prises » non désactivé. */
    fun notificationsOk(context: Context): Boolean {
        val compat = NotificationManagerCompat.from(context)
        val channel = compat.getNotificationChannel(CHANNEL_INTAKES)
        return canPost(context) && compat.areNotificationsEnabled() &&
            (channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE)
    }

    /** Rappel de prise (ou de boisson seule) : actions « Pris » / « Sauté » pour une prise enregistrée. */
    fun showReminder(context: Context, sessionId: Long, reminder: LiveReminder) {
        if (!canPost(context)) return
        cancelReminders(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_INTAKES)
            .setSmallIcon(R.drawable.ic_stat_fuel)
            .setContentTitle(ReminderPlan.fitNotificationText(reminder.title))
            .setContentText(ReminderPlan.fitNotificationText(reminder.text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(VIBRATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
        reminder.intakeId?.let { intakeId ->
            builder
                .addAction(
                    0,
                    context.getString(R.string.action_taken),
                    intakeIntent(context, sessionId, intakeId, true)
                )
                .addAction(
                    0,
                    context.getString(R.string.action_skipped),
                    intakeIntent(context, sessionId, intakeId, false)
                )
        }
        safeNotify(context, reminderNotificationId(reminder.key), builder.build())
    }

    /** Notification du rappel de test (écran Rappels & batterie), sur le canal « Prises » comme un vrai rappel. */
    fun showTest(context: Context) {
        if (!canPost(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_INTAKES)
            .setSmallIcon(R.drawable.ic_stat_fuel)
            .setContentTitle(context.getString(R.string.reminder_test_title))
            .setContentText(context.getString(R.string.reminder_test_text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(VIBRATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        safeNotify(context, TEST_NOTIFICATION_ID, notification)
    }

    /** Annule les notifications de prise affichées (nouvelle prise, arrêt de la séance). */
    fun cancelReminders(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications
            .filter { it.notification.channelId == CHANNEL_INTAKES && it.id != TEST_NOTIFICATION_ID }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    fun cancelReminder(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel(reminderNotificationId(key))
    }

    /**
     * Notification du service « Séance en cours » ; [snapshot] nul : notification minimale (le service s'arrête
     * ou attend l'état). Titre : prochaine prise et son heure ; texte : glucides pris ; chrono système ; actions
     * Pris / Sauté (prise courante) et Pause / Reprendre (design 015, SEC-9).
     */
    fun buildLive(context: Context, snapshot: LiveSnapshot?, degraded: Boolean, nowWallMs: Long): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_stat_fuel)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setLocalOnly(true)
            .setContentIntent(openAppIntent(context))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (degraded) builder.setSubText(context.getString(R.string.live_degraded))
        if (snapshot == null) {
            return builder.setContentTitle(context.getString(R.string.channel_live_name)).build()
        }
        val session = snapshot.session
        val paused = session.status == SessionStatus.PAUSED
        val next = snapshot.nextReminder(nowWallMs)
        val nextText = if (next == null) {
            context.getString(R.string.live_done)
        } else {
            context.getString(
                R.string.live_next,
                DateFormat.getTimeInstance(DateFormat.SHORT)
                    .format(Date(ReminderPlan.plannedWallMs(session, next.offsetSec))),
                next.title
            )
        }
        val timeline = snapshot.timeline
        if (timeline != null) {
            // Ticket 085-e : triathlon ; titre = segment en cours et temps passé dedans, texte = prochaine prise (le
            // chrono système garde le temps total). Pas de cumul de glucides : l'appli prescrit.
            val title = if (paused) {
                context.getString(R.string.live_paused)
            } else {
                liveSegmentTitle(context, timeline, ReminderPlan.elapsedMs(session, nowWallMs))
            }
            builder.setContentTitle(title).setContentText(nextText)
        } else {
            val title = if (paused) context.getString(R.string.live_paused) else nextText
            builder
                .setContentTitle(title)
                .setContentText(context.getString(R.string.live_text, SessionFormat.number(snapshot.realizedCarbsG)))
        }
        if (!paused) {
            builder.setUsesChronometer(true).setShowWhen(true)
                .setWhen((session.startedAt ?: nowWallMs) + session.pausedTotalMs)
        }
        // BUG-221 / BUG-222 : prise courante à cette heure (triathlon : jamais celle d'un sport dépassé), sans « Pris » /
        // « Sauté » en natation, T1 et T2 tant que rien n'est dû, comme l'écran (BUG-219). La notification est refaite
        // au bouton du sport et toutes les 30 s pour un triathlon (`LiveSessionService`), donc au passage automatique.
        snapshot.decisionAt(nowWallMs)?.let { intake ->
            builder
                .addAction(
                    0,
                    context.getString(R.string.action_taken),
                    intakeIntent(context, session.id, intake.id, true)
                )
                .addAction(
                    0,
                    context.getString(R.string.action_skipped),
                    intakeIntent(context, session.id, intake.id, false)
                )
        }
        builder.addAction(
            0,
            context.getString(if (paused) R.string.live_action_resume else R.string.live_action_pause),
            pauseIntent(context, session.id, resume = paused)
        )
        return builder.build()
    }

    /**
     * Titre de la notification d'un triathlon en cours : « Vélo · 23 min » (segment et minutes entières passées dedans,
     * ticket 085-e ; « 1 h 05 » au-delà d'une heure, avis du PO du 11/12/2026).
     */
    fun liveSegmentTitle(context: Context, timeline: SegmentTimeline, elapsedMs: Long): String {
        val segment = timeline.current(elapsedMs)
        val minutes = (elapsedMs - segment.startMs).coerceAtLeast(0) / MS_PER_MINUTE
        return context.getString(
            R.string.live_tri_notification_title,
            context.getString(segment.labelRes()),
            SessionFormat.duration(context.resources, minutes.toDouble())
        )
    }

    fun updateLive(context: Context, snapshot: LiveSnapshot?, degraded: Boolean, nowWallMs: Long) {
        if (!canPost(context)) return
        safeNotify(context, LIVE_NOTIFICATION_ID, buildLive(context, snapshot, degraded, nowWallMs))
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

    /** Mêmes PendingIntent depuis le téléphone ou relayés par la montre (design 015). */
    private fun intakeIntent(context: Context, sessionId: Long, intakeId: Long, taken: Boolean): PendingIntent {
        val action = if (taken) NotificationActionReceiver.ACTION_TAKEN else NotificationActionReceiver.ACTION_SKIPPED
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .setData("fuel://action/$sessionId/$intakeId/$taken".toUri())
            .putExtra(NotificationActionReceiver.EXTRA_SESSION_ID, sessionId)
            .putExtra(NotificationActionReceiver.EXTRA_INTAKE_ID, intakeId)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun pauseIntent(context: Context, sessionId: Long, resume: Boolean): PendingIntent {
        val action = if (resume) NotificationActionReceiver.ACTION_RESUME else NotificationActionReceiver.ACTION_PAUSE
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .setData("fuel://action/$sessionId/$action".toUri())
            .putExtra(NotificationActionReceiver.EXTRA_SESSION_ID, sessionId)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

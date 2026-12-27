package app.fuel.reminders

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Bundle
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import app.fuel.MainActivity
import app.fuel.R
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

/** Séance d'un rappel de départ : identifiant et heure prévue (une séance déplacée est un autre rappel). */
data class DepartureKey(val sessionId: Long, val plannedStartAt: Long) {
    /** Forme écrite dans l'état et les notifications : « id:heure ». */
    val text: String get() = "$sessionId:$plannedStartAt"

    companion object {
        fun parse(text: String?): DepartureKey? {
            val parts = text?.split(':')?.takeIf { it.size == 2 } ?: return null
            val id = parts[0].toLongOrNull() ?: return null
            val at = parts[1].toLongOrNull() ?: return null
            return DepartureKey(id, at)
        }
    }
}

/**
 * Textes de la notification de départ (maquette 126 § 3), purs pour être testés : 40 caractères au plus (RAP-2 CA2),
 * aucune dose, heures au format court du téléphone.
 */
object DepartureTexts {
    /** Nom de la séance coupé à 18 caractères au plus (« … » en fin de nom), jamais le reste du texte. */
    const val NAME_MAX = 18

    private const val MINUTES_PER_HOUR = 60
    private const val MS_PER_MINUTE = 60_000L

    fun shortName(name: String): String {
        val trimmed = name.trim()
        return if (trimmed.length <= NAME_MAX) trimmed else trimmed.take(NAME_MAX - 1).trimEnd() + "…"
    }

    fun time(atMs: Long, zone: TimeZone = TimeZone.getDefault()): String =
        DateFormat.getTimeInstance(DateFormat.SHORT).apply { timeZone = zone }.format(Date(atMs))

    /** Titre : « Départ prévu à 8:00 », puis « … · il y a 10 min » aux relances, « … · il y a 1 h » à la dernière. */
    fun title(resources: Resources, plannedStartAt: Long, nowMs: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val at = time(plannedStartAt, zone)
        // Minutes arrondies : une alarme exacte en avance ou en retard de quelques secondes donne le bon chiffre.
        val minutes = ((nowMs - plannedStartAt + MS_PER_MINUTE / 2) / MS_PER_MINUTE).toInt()
        return when {
            minutes < 1 -> resources.getString(R.string.departure_title, at)

            minutes < MINUTES_PER_HOUR -> resources.getString(R.string.departure_title_late_min, at, minutes)

            minutes % MINUTES_PER_HOUR == 0 ->
                resources.getString(R.string.departure_title_late_hour, at, minutes / MINUTES_PER_HOUR)

            else -> resources.getString(
                R.string.departure_title_late_hour_min,
                at,
                minutes / MINUTES_PER_HOUR,
                minutes % MINUTES_PER_HOUR
            )
        }
    }

    /** Texte : « Sortie longue · appuie sur Démarrer », ou « Dernier rappel · démarre depuis l'appli ». */
    fun text(resources: Resources, name: String, last: Boolean): String = if (last) {
        resources.getString(R.string.departure_text_last)
    } else {
        resources.getString(R.string.departure_text, shortName(name))
    }
}

/**
 * Notifications du rappel de départ (ticket 126, ADR 015 § 3.1, maquette 126) sur le canal « Départ » : haute
 * importance, son et vibration, visible écran verrouillé, relayé sur la montre. Une seule notification de départ à
 * la fois ([DEPARTURE_NOTIFICATION_ID], remplacée à chaque relance) ; confirmation et erreur sur [RESULT_NOTIFICATION_ID].
 */
object DepartureNotifications {
    const val CHANNEL_DEPARTURE = "departure"
    const val DEPARTURE_NOTIFICATION_ID = 126
    const val RESULT_NOTIFICATION_ID = 127

    /** Confirmation « C'est parti » retirée seule après 2 min (téléphone et montre). */
    const val CONFIRMATION_TIMEOUT_MS = 2 * 60_000L

    /** Clé de la séance dans les extras de la notification affichée. */
    const val EXTRA_KEY = "app.fuel.departure.key"

    private const val OPEN_APP_REQUEST_CODE = 126
    private const val START = NotificationActionReceiver.ACTION_DEPARTURE_START
    private const val SNOOZE = NotificationActionReceiver.ACTION_DEPARTURE_SNOOZE
    private const val STOP = NotificationActionReceiver.ACTION_DEPARTURE_STOP

    /**
     * Une seule vibration longue : par canal depuis Android 8, donc la même pour le rappel et la confirmation (« une
     * vibration », maquette 126 écran 6).
     */
    private val VIBRATION = longArrayOf(0, 600)

    fun channel(context: Context): NotificationChannel = NotificationChannel(
        CHANNEL_DEPARTURE,
        context.getString(R.string.channel_departure_name),
        NotificationManager.IMPORTANCE_HIGH
    ).apply {
        description = context.getString(R.string.channel_departure_description)
        enableVibration(true)
        vibrationPattern = VIBRATION
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
    }

    /** Notifications visibles pour le canal « Départ » (autorisation, appli et canal non coupés). */
    fun enabled(context: Context): Boolean {
        val compat = NotificationManagerCompat.from(context)
        val channel = compat.getNotificationChannel(CHANNEL_DEPARTURE)
        return ReminderNotifications.canPost(context) && compat.areNotificationsEnabled() &&
            (channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE)
    }

    /**
     * Notification de départ de [key] : [title] et [text] (≤ 40 caractères), trois actions dans l'ordre Démarrer,
     * Dans 5 min, Ne plus rappeler, chacune avec une icône réelle (montres) et sans déverrouillage demandé ; balayer
     * vaut « Dans 5 min ». [alert] : son et vibration (heure prévue, relance) ; sinon republiée sans bruit
     * (redémarrage du téléphone pendant la fenêtre). [timeoutMs] : retrait par le système, en filet.
     */
    fun build(
        context: Context,
        key: DepartureKey,
        title: String,
        text: String,
        alert: Boolean,
        timeoutMs: Long
    ): Notification = NotificationCompat.Builder(context, CHANNEL_DEPARTURE)
        .setSmallIcon(R.drawable.ic_stat_fuel)
        .setContentTitle(ReminderPlan.fitNotificationText(title))
        .setContentText(ReminderPlan.fitNotificationText(text))
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setVibrate(VIBRATION)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setOnlyAlertOnce(false)
        .setSilent(!alert)
        .setAutoCancel(false)
        .setShowWhen(true)
        .setWhen(key.plannedStartAt)
        .setTimeoutAfter(timeoutMs.coerceAtLeast(1))
        .setContentIntent(openAppIntent(context))
        .setDeleteIntent(actionIntent(context, NotificationActionReceiver.ACTION_DEPARTURE_DISMISSED, key))
        .addExtras(Bundle().apply { putString(EXTRA_KEY, key.text) })
        .addAction(action(context, key, R.drawable.ic_play, R.string.departure_action_start, START))
        .addAction(action(context, key, R.drawable.ic_snooze, R.string.departure_action_snooze, SNOOZE))
        .addAction(action(context, key, R.drawable.ic_notifications_off, R.string.departure_action_stop, STOP))
        .build()

    fun show(context: Context, notification: Notification) =
        safeNotify(context, DEPARTURE_NOTIFICATION_ID, notification)

    /** Clé de la notification de départ affichée, `null` s'il n'y en a pas. */
    fun shown(context: Context): DepartureKey? = context.getSystemService(NotificationManager::class.java)
        .activeNotifications
        .firstOrNull { it.id == DEPARTURE_NOTIFICATION_ID }
        ?.let { DepartureKey.parse(it.notification.extras.getString(EXTRA_KEY)) }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(DEPARTURE_NOTIFICATION_ID)

    /** « C'est parti » / « 1re prise à 8:20 » : une vibration, sans action, retirée après 2 min. */
    fun showStarted(context: Context, firstIntakeAt: Long?) {
        val builder = resultBuilder(context, context.getString(R.string.departure_started_title))
            .setTimeoutAfter(CONFIRMATION_TIMEOUT_MS)
        firstIntakeAt?.let {
            builder.setContentText(context.getString(R.string.departure_started_text, DepartureTexts.time(it)))
        }
        safeNotify(context, RESULT_NOTIFICATION_ID, builder.build())
    }

    /** « Séance non démarrée » / « Ouvre Kerozen pour voir pourquoi » : sans son ni action, l'appui ouvre l'appli. */
    fun showFailed(context: Context) {
        val notification = resultBuilder(context, context.getString(R.string.departure_failed_title))
            .setContentText(context.getString(R.string.departure_failed_text))
            .setSilent(true)
            .build()
        safeNotify(context, RESULT_NOTIFICATION_ID, notification)
    }

    /** Retire notification de départ, confirmation et erreur (réglage coupé, « Supprimer toutes mes données »). */
    fun cancelAll(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        manager.cancel(DEPARTURE_NOTIFICATION_ID)
        manager.cancel(RESULT_NOTIFICATION_ID)
    }

    private fun resultBuilder(context: Context, title: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL_DEPARTURE)
            .setSmallIcon(R.drawable.ic_stat_fuel)
            .setContentTitle(title)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(VIBRATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))

    private fun action(
        context: Context,
        key: DepartureKey,
        @DrawableRes icon: Int,
        @StringRes label: Int,
        which: String
    ): NotificationCompat.Action = NotificationCompat.Action.Builder(
        IconCompat.createWithResource(context, icon),
        context.getString(label),
        actionIntent(context, which, key)
    )
        // ADR 015 § 3.1 point 5 : gants, téléphone en poche ; démarrer n'expose aucune donnée.
        .setAuthenticationRequired(false)
        .setShowsUserInterface(false)
        .build()

    /** Diffusion vers le récepteur d'actions ; donnée unique par séance et par action (`fuel://departure/…`). */
    private fun actionIntent(context: Context, action: String, key: DepartureKey): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(action)
                .setData("fuel://departure/${key.sessionId}/${key.plannedStartAt}/$action".toUri())
                .putExtra(NotificationActionReceiver.EXTRA_SESSION_ID, key.sessionId)
                .putExtra(NotificationActionReceiver.EXTRA_PLANNED_START_AT, key.plannedStartAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        OPEN_APP_REQUEST_CODE,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun safeNotify(context: Context, id: Int, notification: Notification) {
        if (!ReminderNotifications.canPost(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            Log.w("DepartureNotifications", "Notification refusée", e)
        }
    }
}

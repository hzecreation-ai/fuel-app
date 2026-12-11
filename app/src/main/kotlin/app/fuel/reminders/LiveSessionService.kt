package app.fuel.reminders

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import app.fuel.FuelApplication
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.launch

/**
 * Service de premier plan « Séance en cours » (type `specialUse`, ADR 003) : notification silencieuse avec chrono
 * et prochaine prise ; maintient le processus. Les alarmes restent la source de vérité. Sans autorisation d'alarme
 * exacte uniquement, il ajoute une minuterie interne (mode dégradé), sans wakelock : elle s'arrête quand le
 * processeur dort.
 */
class LiveSessionService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val container get() = (application as FuelApplication).container
    private val controller get() = container.liveSession

    private val tick = object : Runnable {
        override fun run() {
            // Dès que l'autorisation est accordée, les alarmes exactes prennent le relais : la minuterie s'arrête.
            if (controller.scheduler.canScheduleExact()) return
            // Ticket 044 : une erreur à un tick est signalée sans plantage ; le tick suivant est déjà reprogrammé.
            container.appScope.launch(CoroutineName(TICK_NAME)) { controller.fireDue() }
            handler.postDelayed(this, TIMER_PERIOD_MS)
        }
    }

    /**
     * Ticket 085-e : la notification d'un triathlon affiche le segment en cours et le temps passé dedans ; le passage
     * automatique d'un segment au suivant n'est pas un événement des rappels : elle est rafraîchie à intervalle régulier
     * tant que la séance en cours est un triathlon (sans wakelock : rattrapée au réveil de l'écran).
     *
     * BUG-223 : après une relance par le système (`START_STICKY`, nouveau processus), l'état n'est pas encore relu au
     * premier passage : le rafraîchissement attend alors, sans rien publier, que la séance soit chargée. Il s'arrête
     * pour une séance simple, ou quand le service a été arrêté (aucune séance en cours).
     */
    private val segmentTick = object : Runnable {
        override fun run() {
            val snapshot = controller.live.value
            if (snapshot == null) {
                if (running) handler.postDelayed(this, SEGMENT_REFRESH_MS)
                return
            }
            if (snapshot.timeline == null) return
            ReminderNotifications.updateLive(
                this@LiveSessionService,
                snapshot,
                !controller.scheduler.canScheduleExact(),
                container.clock.millis()
            )
            handler.postDelayed(this, SEGMENT_REFRESH_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val snapshot = controller.live.value
        // startForegroundService impose d'appeler startForeground, même si l'on s'arrête aussitôt.
        // M7 (revue 015) : si le premier plan est refusé lors d'une relance START_STICKY, reschedule() n'est pas
        // appelé dans ce processus ; impact faible, les alarmes restent la source de vérité (relues à l'ouverture).
        if (!enterForeground(snapshot)) return START_NOT_STICKY
        running = true
        if (snapshot == null) {
            // Relancé par le système (START_STICKY) dans un nouveau processus : l'état est relu en base ; le
            // contrôleur met à jour ou arrête le service.
            container.appScope.launch(CoroutineName(RESTART_NAME)) { controller.reschedule() }
        }
        handler.removeCallbacks(tick)
        if (!controller.scheduler.canScheduleExact()) handler.postDelayed(tick, TIMER_PERIOD_MS)
        // Ticket 085-e, BUG-223 : jamais programmé deux fois (retiré avant d'être reposté) ; programmé aussi quand
        // l'état n'est pas encore relu (relance par le système) : segmentTick tranche une fois la séance chargée.
        handler.removeCallbacks(segmentTick)
        if (snapshot == null || snapshot.timeline != null) handler.postDelayed(segmentTick, SEGMENT_REFRESH_MS)
        return START_STICKY
    }

    private fun enterForeground(snapshot: LiveSnapshot?): Boolean {
        val notification = ReminderNotifications.buildLive(
            this,
            snapshot,
            !controller.scheduler.canScheduleExact(),
            container.clock.millis()
        )
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    ReminderNotifications.LIVE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                // Avant Android 14, le type n'est pas obligatoire : celui du manifeste s'applique.
                startForeground(ReminderNotifications.LIVE_NOTIFICATION_ID, notification)
            }
            true
        } catch (e: RuntimeException) {
            // ForegroundServiceStartNotAllowedException (démarrage hors exemption). Les alarmes continuent de
            // déclencher les rappels ; seule la notification permanente manque.
            Log.e(TAG, "startForeground refusé", e)
            stopSelf()
            false
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        handler.removeCallbacks(segmentTick)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LiveSessionService"
        private const val TIMER_PERIOD_MS = 15_000L

        /** Rafraîchissement du segment en cours d'un triathlon dans la notification (ticket 085-e). */
        private const val SEGMENT_REFRESH_MS = 30_000L

        /** Noms des traitements de fond du service (ADR 007), visibles dans `adb logcat -s FuelBackground`. */
        internal const val TICK_NAME = "service-tick"
        internal const val RESTART_NAME = "service-restart"

        /**
         * Vrai tant que le service tourne au premier plan dans ce processus. Remis à faux dès [stop] : un démarrage
         * enchaîné doit relancer le service.
         */
        @VisibleForTesting
        @Volatile
        internal var running = false

        /**
         * Le service n'a lieu d'être que s'il a quelque chose à rappeler (ticket 084-g, CA5) : pour un sport sans rappel
         * pendant l'effort (`Sport.remindersDuringEffort` faux, natation), ni service ni notification « Séance en
         * cours » ; la séance se suit à l'écran (chrono, prochaine prise), maintenu allumé. Vélo, course, trail :
         * inchangé, le service tourne toute la séance.
         */
        fun needed(snapshot: LiveSnapshot): Boolean = snapshot.session.sport.remindersDuringEffort

        fun startOrUpdate(context: Context, snapshot: LiveSnapshot, degraded: Boolean, nowWallMs: Long) {
            if (running) {
                // Déjà au premier plan : simple mise à jour de la notification, sans nouveau démarrage depuis
                // l'arrière-plan (soumis aux restrictions d'Android 12+).
                ReminderNotifications.updateLive(context, snapshot, degraded, nowWallMs)
                return
            }
            try {
                ContextCompat.startForegroundService(context, Intent(context, LiveSessionService::class.java))
            } catch (e: IllegalStateException) {
                // Démarrage depuis l'arrière-plan refusé (Android 12+) hors exemptions (alarme exacte,
                // BOOT_COMPLETED, appli visible) : on garde au moins la notification à jour.
                Log.w(TAG, "Démarrage du service refusé", e)
                ReminderNotifications.updateLive(context, snapshot, degraded, nowWallMs)
            }
        }

        fun stop(context: Context) {
            running = false
            context.stopService(Intent(context, LiveSessionService::class.java))
            ContextCompat.getSystemService(context, android.app.NotificationManager::class.java)
                ?.cancel(ReminderNotifications.LIVE_NOTIFICATION_ID)
        }
    }
}

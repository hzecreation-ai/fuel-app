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

/**
 * Service de premier plan « Séance en cours » (type `specialUse`, ADR 003) : notification silencieuse avec chrono
 * et prochaine prise ; maintient le processus. Les alarmes restent la source de vérité. Sans autorisation d'alarme
 * exacte uniquement, il ajoute une minuterie interne (mode dégradé), sans wakelock : elle s'arrête quand le
 * processeur dort.
 */
class LiveSessionService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val controller get() = (application as FuelApplication).container.reminderController

    private val tick = object : Runnable {
        override fun run() {
            // Dès que l'autorisation est accordée, les alarmes exactes prennent le relais : la minuterie s'arrête
            // (sinon elle fausserait la mesure des alarmes).
            if (controller.scheduler.canScheduleExact()) return
            controller.fireDue(FireSource.TIMER)
            controller.session.value?.let { ReminderNotifications.updateLive(this@LiveSessionService, it, true) }
            handler.postDelayed(this, TIMER_PERIOD_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = controller.session.value
        // startForegroundService impose d'appeler startForeground, même si l'on s'arrête aussitôt.
        if (!enterForeground(session)) return START_NOT_STICKY
        val active = session != null && session.fgsMode != FgsMode.NONE &&
            (session.status == SessionStatus.RUNNING || session.status == SessionStatus.PAUSED)
        if (!active) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        handler.removeCallbacks(tick)
        if (!controller.scheduler.canScheduleExact()) handler.postDelayed(tick, TIMER_PERIOD_MS)
        return START_STICKY
    }

    private fun enterForeground(session: PocSession?): Boolean {
        val notification = ReminderNotifications.buildLive(this, session, !controller.scheduler.canScheduleExact())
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
            // ForegroundServiceStartNotAllowedException (démarrage hors exemption). Le système a déjà refusé le
            // passage au premier plan : on journalise et on s'arrête ; les alarmes continuent de déclencher.
            Log.e(TAG, "startForeground refusé", e)
            session?.let { controller.record(it, LogEvent.FGS_ERROR, FireSource.USER, detail = e.javaClass.simpleName) }
            stopSelf()
            false
        }
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "LiveSessionService"
        private const val TIMER_PERIOD_MS = 15_000L

        /**
         * Vrai tant que le service tourne au premier plan dans ce processus (thread principal uniquement).
         * Remis à faux dès [stop] : un « Démarrer » enchaîné sur un test actif doit relancer le service.
         */
        @VisibleForTesting
        internal var running = false

        fun startOrUpdate(context: Context) {
            val controller = (context.applicationContext as FuelApplication).container.reminderController
            if (running) {
                // Déjà au premier plan : simple mise à jour de la notification, sans nouveau démarrage
                // depuis l'arrière-plan (soumis aux restrictions d'Android 12+).
                controller.session.value?.let {
                    ReminderNotifications.updateLive(context, it, !controller.scheduler.canScheduleExact())
                }
                return
            }
            try {
                ContextCompat.startForegroundService(context, Intent(context, LiveSessionService::class.java))
            } catch (e: IllegalStateException) {
                // Démarrage depuis l'arrière-plan refusé (Android 12+) hors exemptions (alarme exacte,
                // BOOT_COMPLETED, appli visible) : on garde au moins la notification à jour.
                Log.w(TAG, "Démarrage du service refusé", e)
                controller.session.value?.let { session ->
                    controller.record(session, LogEvent.FGS_ERROR, FireSource.USER, detail = e.javaClass.simpleName)
                }
            }
        }

        fun stop(context: Context) {
            running = false
            context.stopService(Intent(context, LiveSessionService::class.java))
        }
    }
}

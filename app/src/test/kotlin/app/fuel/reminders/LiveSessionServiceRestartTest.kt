package app.fuel.reminders

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.app.Service
import android.os.Looper
import android.os.SystemClock
import app.fuel.FuelApplication
import app.fuel.data.repository.PlannedItem
import app.fuel.testing.LiveFixtures
import app.fuel.testing.TriathlonLiveFixtures
import app.fuel.testing.useClock
import java.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * BUG-223 : Android relance seul le service de la séance en cours (`START_STICKY`, intent nul) dans un nouveau
 * processus, où l'état n'est pas encore relu (`live.value == null`). Le rafraîchissement du triathlon toutes les 30 s
 * (`segmentTick`, ticket 085-e) doit reprendre une fois la séance relue ; séance simple et « aucune séance en cours »
 * inchangées.
 *
 * Processus neuf : chaque test a sa propre application Robolectric, donc un contrôleur du conteneur jamais publié. La
 * séance est démarrée par un autre contrôleur sur la même base (le processus d'avant), sans effet sur le service.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveSessionServiceRestartTest {
    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val container get() = app.container
    private val sessions get() = container.data.sessionRepository
    private val notifications get() = app.getSystemService(NotificationManager::class.java)
    private var service: ServiceController<LiveSessionService>? = null

    /** Effets du processus d'avant, tué : rien n'atteint le service de ce processus. */
    private object NoEffects : LiveEffects {
        override fun showReminder(sessionId: Long, reminder: LiveReminder) = Unit

        override fun cancelReminder(key: String) = Unit

        override fun cancelReminders() = Unit

        override fun syncService(snapshot: LiveSnapshot?) = Unit
    }

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        container.useClock()
    }

    @After
    fun tearDown() {
        service?.destroy()
        LiveSessionService.running = false
    }

    /** Démarre la séance [id] dans le « processus d'avant » (même base, même marqueur d'appareil). */
    private fun startedBeforeTheKill(id: Long) {
        val previous = LiveSessionController(
            app,
            sessions,
            container.data.profileRepository,
            clock = { container.clock.millis() },
            effects = NoEffects
        )
        assertEquals(StartResult.Started, runBlocking { previous.start(id) })
    }

    private fun triathlon(): Long = runBlocking {
        TriathlonLiveFixtures.create(sessions, container.data.productRepository)
    }

    private fun single(): Long = runBlocking {
        val gel = container.data.productRepository.products.first().first { it.builtInKey == "generic_gel_25g" }
        sessions.create(
            LiveFixtures.plannedEntity(),
            items = listOf(PlannedItem(gel, 4.0)),
            intakes = LiveFixtures.plannedIntakes(4)
        )
    }

    /** Relance par le système : `onStartCommand` avec un intent nul, puis relecture de la base (`reschedule`) finie. */
    private fun restartedBySystem() {
        assertNull("processus neuf : état pas encore relu", container.liveSession.live.value)
        val controller = Robolectric.buildService(LiveSessionService::class.java).create()
        service = controller
        assertEquals(
            Service.START_STICKY,
            controller.get().onStartCommand(null, Service.START_FLAG_RETRY, 1)
        )
        // La relecture tourne sur appScope (Dispatchers.Default) : on attend qu'elle ait publié (séance relue, ou
        // service arrêté faute de séance), puis la fin de reschedule() (même verrou).
        runBlocking {
            withTimeout(10_000) {
                while (container.liveSession.live.value == null && LiveSessionService.running) delay(10)
                container.liveSession.runIfIdle { }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun liveNotification() =
        notifications.activeNotifications.firstOrNull { it.id == ReminderNotifications.LIVE_NOTIFICATION_ID }

    /** Retire la notification puis laisse passer [seconds] s sur le fil principal : est-elle refaite ? */
    private fun refreshedAfter(seconds: Long): Boolean {
        notifications.cancel(ReminderNotifications.LIVE_NOTIFICATION_ID)
        assertNull(liveNotification())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
        return liveNotification() != null
    }

    @Test
    fun `BUG-223 - triathlon, service restarted by the system with no state yet - refresh resumes every 30 s`() {
        val id = triathlon()
        startedBeforeTheKill(id)

        restartedBySystem()

        assertNotNull(container.liveSession.live.value?.timeline)
        assertTrue(LiveSessionService.running)
        // Premier rafraîchissement au plus 30 s après la relance (le premier passage a attendu l'état), puis le suivant.
        assertTrue("notification refaite dans les 30 s", refreshedAfter(30))
        assertTrue("puis encore 30 s plus tard", refreshedAfter(30))
    }

    @Test
    fun `BUG-223 - triathlon, several start commands - a single refresh is programmed`() {
        val id = triathlon()
        startedBeforeTheKill(id)
        restartedBySystem()
        // Nouvelle commande (alarme, bouton) : le rafraîchissement est retiré puis reposté, jamais en double.
        service!!.get().onStartCommand(null, 0, 2)
        service!!.get().onStartCommand(null, 0, 3)

        assertTrue(refreshedAfter(30))
        // Au plus un rafraîchissement en attente : un seul passage de segmentTick toutes les 30 s.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15))
        notifications.cancel(ReminderNotifications.LIVE_NOTIFICATION_ID)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(14))
        assertNull("aucun rafraîchissement décalé en double", liveNotification())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertNotNull(liveNotification())
    }

    @Test
    fun `BUG-223 - single session, service restarted by the system - no periodic refresh`() {
        val id = single()
        startedBeforeTheKill(id)

        restartedBySystem()

        assertNotNull(container.liveSession.live.value)
        assertNull(container.liveSession.live.value?.timeline)
        assertTrue(LiveSessionService.running)
        assertFalse("séance simple : pas de rafraîchissement périodique", refreshedAfter(30))
        assertFalse(refreshedAfter(120))
    }

    @Test
    fun `BUG-223 - no running session, service restarted by the system - it stops cleanly`() {
        restartedBySystem()

        assertNull(container.liveSession.live.value)
        assertFalse("service arrêté par le contrôleur", LiveSessionService.running)
        assertNotNull(shadowOf(app as Application).nextStoppedService)
        assertFalse(refreshedAfter(30))
        assertFalse(refreshedAfter(120))
        // Plus rien de programmé sur le fil principal par le service (ni minuterie, ni rafraîchissement).
        assertEquals(Duration.ZERO, shadowOf(Looper.getMainLooper()).nextScheduledTaskTime)
    }

    @Test
    fun `QA BUG-223 - triathlon restarted, then the session is stopped - the refresh stops for good`() {
        val id = triathlon()
        startedBeforeTheKill(id)
        restartedBySystem()
        assertTrue(refreshedAfter(30))

        // Séance terminée : le contrôleur arrête le service. Sous Robolectric, stopService ne détruit pas le service
        // construit par le test : le rafraîchissement doit s'éteindre de lui-même (état nul, running faux).
        runBlocking { container.liveSession.stop() }
        assertNull(container.liveSession.live.value)
        assertFalse(LiveSessionService.running)

        assertFalse(refreshedAfter(30))
        assertFalse(refreshedAfter(120))
        assertEquals(Duration.ZERO, shadowOf(Looper.getMainLooper()).nextScheduledTaskTime)
    }

    @Test
    fun `QA BUG-223 - triathlon restarted, service destroyed by the system - no refresh left pending`() {
        val id = triathlon()
        startedBeforeTheKill(id)
        restartedBySystem()

        service!!.destroy()
        service = null

        // onDestroy retire segmentTick, même si la séance est toujours en cours (état publié).
        assertNotNull(container.liveSession.live.value?.timeline)
        assertEquals(Duration.ZERO, shadowOf(Looper.getMainLooper()).nextScheduledTaskTime)
        assertFalse(refreshedAfter(120))
    }

    @Test
    fun `QA BUG-223 - state still null while the service runs - waits without publishing, one pending refresh`() {
        val id = triathlon()
        startedBeforeTheKill(id)
        restartedBySystem()
        assertTrue(refreshedAfter(30))

        // État ramené à nul sans arrêt du service (relecture en échec, `load` nul) : simulé en touchant l'état privé.
        val field = LiveSessionController::class.java.getDeclaredField("_live").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(container.liveSession) as MutableStateFlow<LiveSnapshot?>).value = null
        assertTrue(LiveSessionService.running)

        // segmentTick se reprogramme toutes les 30 s sans rien publier ; jamais plus de 30 s d'avance.
        assertFalse(refreshedAfter(90))
        val next = shadowOf(Looper.getMainLooper()).nextScheduledTaskTime.toMillis() - SystemClock.uptimeMillis()
        assertTrue("prochain passage dans ]0 ; 30 s] : $next ms", next in 1..30_000)
        assertFalse(refreshedAfter(30))
    }
}

package app.fuel.reminders

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import app.fuel.R
import app.fuel.data.model.IntakeStatus
import app.fuel.testing.LiveFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * QA du ticket 015 (Q-LS13, Q-LS14) : notifications réellement publiées (`NotificationManager` de Robolectric) —
 * titres et textes ≤ 40 caractères même avec un libellé non tronqué en amont, actions Pris / Sauté, une seule
 * notification de prise à la fois, mode dégradé signalé dans la notification du service.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReminderNotificationsQaTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ReminderNotifications.ensureChannels(context)
    }

    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private val posted get() = shadowOf(manager).allNotifications

    // Q-LS13
    @Test
    fun `posted reminder is cut to 40 characters, has Taken and Skipped, replaces the previous one`() {
        val long = "Barre énergétique amande-abricot très très longue 🍓 édition limitée"
        val text = "1234 g glucides · prise 600/600 · bonus en plus"
        ReminderNotifications.showReminder(context, 1, LiveReminder("i1", 1, 1200, long, text))
        ReminderNotifications.showReminder(context, 1, LiveReminder("i2", 2, 2400, long, text))
        val shown = posted.single()
        assertTrue(shown.title()!!.length <= 40)
        assertTrue(shown.text()!!.length <= 40)
        assertTrue(shown.title()!!.endsWith("…"))
        assertEquals(
            listOf(context.getString(R.string.action_taken), context.getString(R.string.action_skipped)),
            shown.actions.map { it.title.toString() }
        )
        assertEquals(ReminderNotifications.CHANNEL_INTAKES, shown.channelId)
    }

    // Q-LS13 bis
    @Test
    fun `drink only reminder has no Taken or Skipped action`() {
        ReminderNotifications.showReminder(context, 1, LiveReminder("h1", null, 3600, "Bidon 1 à finir", "Hydratation"))
        assertNull(posted.single().actions)
    }

    // Q-LS14
    @Test
    fun `live notification says reduced reliability in degraded mode only`() {
        val snapshot = LiveSnapshot(
            LiveFixtures.session(startedAt = 0),
            listOf(LiveReminder("i1", 1, 1200, "Gel", "25 g glucides · prise 1/1")),
            listOf(LiveFixtures.intake(1, 20, IntakeStatus.PENDING))
        )
        val degraded = ReminderNotifications.buildLive(context, snapshot, degraded = true, nowWallMs = 60_000)
        val normal = ReminderNotifications.buildLive(context, snapshot, degraded = false, nowWallMs = 60_000)
        assertEquals(
            context.getString(R.string.live_degraded),
            degraded.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        )
        assertNull(normal.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        // Non relayée sur la montre (setLocalOnly) : la limite de 40 caractères ne s'y applique pas.
        assertTrue(normal.flags and Notification.FLAG_LOCAL_ONLY != 0)
    }
}

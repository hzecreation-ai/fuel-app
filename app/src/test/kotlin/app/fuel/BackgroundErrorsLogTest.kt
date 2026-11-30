package app.fuel

import kotlinx.coroutines.CoroutineName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * BUG-066 (ticket 044, CA3) : ce qui part réellement dans le journal Android. `Log.e` reçoit le texte nettoyé et
 * **aucune** exception (sinon Android ajouterait la pile brute, messages compris).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackgroundErrorsLogTest {
    @Test
    fun `log writes the cleaned text only, without the raw throwable`() {
        ShadowLog.clear()
        val error = IllegalStateException("clé abc123", RuntimeException("48.85,2.35"))

        BackgroundErrors.log("open-reschedule", error)

        val entry = ShadowLog.getLogsForTag(BackgroundErrors.TAG).single()
        assertNull(entry.throwable)
        assertEquals(BackgroundErrors.logText("open-reschedule", error), entry.msg)
        listOf("abc123", "48.85").forEach { assertFalse(entry.msg.contains(it)) }
    }

    @Test
    fun `a failing reporter is logged without any exception message`() {
        ShadowLog.clear()

        BackgroundErrors.handle(CoroutineName("x"), IllegalStateException()) { _, _ ->
            throw IllegalArgumentException("clé abc123")
        }

        val entry = ShadowLog.getLogsForTag(BackgroundErrors.TAG).single()
        assertNull(entry.throwable)
        assertFalse(entry.msg.contains("abc123"))
    }
}

package app.fuel

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ticket 015 et BUG-053 : ménage des restes du PoC des rappels au démarrage, qui ne lève jamais. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PocLeftoversTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `removes the PoC preferences and log directory`() {
        context.getSharedPreferences(POC_PREFERENCES, Context.MODE_PRIVATE).edit().putLong("start", 1L).commit()
        val logDir = File(context.filesDir, POC_LOG_DIR).apply { mkdirs() }
        File(logDir, "log.csv").writeText("t;event\n")

        assertTrue(removePocLeftovers(context))

        assertFalse(logDir.exists())
        assertTrue(context.getSharedPreferences(POC_PREFERENCES, Context.MODE_PRIVATE).all.isEmpty())
    }

    @Test
    fun `nothing to remove is not an error`() {
        assertTrue(removePocLeftovers(context))
    }

    @Test
    fun `an unavailable context never throws (BUG-053)`() {
        // Contexte sans base : chaque appel lève une NullPointerException, comme le contexte d'une appli Robolectric
        // déjà démontée quand le ménage, lancé en arrière-plan, s'exécute enfin.
        assertFalse(removePocLeftovers(ContextWrapper(null)))
    }
}

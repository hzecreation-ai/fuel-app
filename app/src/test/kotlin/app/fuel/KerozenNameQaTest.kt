package app.fuel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA ticket 021 (décision D4) : l'appli s'appelle « Kerozen » (lanceur, À propos, notifications système) et son
 * identifiant est `com.hze.kerozen` ; le package du code reste `app.fuel`. Le build debug (porteur, 04/12/2026)
 * s'appelle « Kerozen dev » et a l'identifiant `com.hze.kerozen.debug`, pour cohabiter avec la version Play.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KerozenNameQaTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val expectedName = if (BuildConfig.DEBUG) "Kerozen dev" else "Kerozen"
    private val expectedId = if (BuildConfig.DEBUG) "com.hze.kerozen.debug" else "com.hze.kerozen"

    @Test
    fun `the visible name is Kerozen, Kerozen dev for the debug build`() {
        assertEquals(expectedName, context.getString(R.string.app_name))
        assertEquals(expectedName, context.applicationInfo.loadLabel(context.packageManager).toString())
    }

    @Test
    fun `the application id is com hze kerozen while the code package stays app fuel`() {
        assertEquals(expectedId, context.packageName)
        assertEquals(expectedId, BuildConfig.APPLICATION_ID)
        assertEquals("app.fuel", BuildConfig::class.java.packageName)
    }
}

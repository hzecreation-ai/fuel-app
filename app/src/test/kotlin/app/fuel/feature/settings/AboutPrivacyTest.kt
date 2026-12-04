package app.fuel.feature.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 102 : lien « Politique de confidentialité » dans « À propos » (exigence Google Play) et texte Intervals.icu
 * aligné sur la connexion OAuth (ADR 008). La capture (`102-a-propos-confidentialite-200.png`) n'est écrite que si
 * la variable d'environnement `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class AboutPrivacyTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val resources get() = RuntimeEnvironment.getApplication().resources
    private fun text(id: Int) = resources.getString(id)

    @Test
    fun `privacy policy url is the published https page`() {
        assertEquals("https://sites.google.com/view/kerozen-confidentialite", PRIVACY_POLICY_URL)
    }

    @Test
    fun `privacy link opens the policy through the phone browser`() {
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides browser) { FuelTheme { AboutScreen(onBack = {}) } }
        }
        composeRule.onNodeWithText(text(R.string.about_privacy_title)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.about_privacy)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.about_privacy_link))
            .performScrollTo()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf(PRIVACY_POLICY_URL), opened)
    }

    @Test
    fun `privacy link at 200 percent font on 360 dp stays readable and at least 48 dp`() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme { AboutScreen(onBack = {}, onOpenUrl = {}) }
            }
        }
        composeRule.onNodeWithText(text(R.string.about_privacy_link))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(text(R.string.about_privacy)).performScrollTo().assertIsDisplayed()
        save("102-a-propos-confidentialite-200.png")
    }

    @Test
    fun `intervals text describes the account connection and keeps the brand notice`() {
        val intervals = text(R.string.about_intervals)
        assertFalse(intervals, intervals.contains("clé", ignoreCase = true))
        assertTrue(intervals, intervals.contains("ton compte"))
        assertTrue(intervals, intervals.contains("lecture de ton calendrier"))
        assertTrue(
            intervals,
            intervals.endsWith(
                "Intervals.icu, son nom et son logo appartiennent à leur éditeur. " +
                    "Cette appli n'est ni affiliée à Intervals.icu ni approuvée par lui."
            )
        )
    }

    private fun save(name: String) {
        val outDir = System.getenv("FUEL_CAPTURES_DIR") ?: return
        composeRule.waitForIdle()
        // Rendu direct de la vue racine (captureToImage attend une frame que Robolectric ne produit pas ici).
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(outDir, name).apply { parentFile?.mkdirs() }.outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}

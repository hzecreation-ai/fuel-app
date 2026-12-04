package app.fuel.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.testing.WcagContrast
import app.fuel.testing.WcagContrast.NON_TEXT_AA
import app.fuel.testing.WcagContrast.TEXT_AA
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 102 (docs/tests.md §101) : lien de la politique de confidentialité en thème sombre à 200 %,
 * contrastes AA du lien sur le fond du bloc (clair et sombre), place de la section dans l'écran.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class AboutPrivacyQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().resources.getString(id)

    @Test
    fun `privacy link in dark theme at 200 percent on 360 dp is displayed and at least 48 dp`() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FuelTheme(darkTheme = true) { AboutScreen(onBack = {}, onOpenUrl = {}) }
            }
        }
        composeRule.onNodeWithText(text(R.string.about_privacy_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.about_privacy)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.about_privacy_link))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `privacy link colours reach AA on the block ground in light and dark`() {
        listOf("clair" to LightPalette, "sombre" to DarkPalette).forEach { (name, p) ->
            // Le lien et son chevron sont en accentText dans un SegmentedBlock (fond surfaceContainer).
            val textRatio = WcagContrast.ratio(p.accentText, p.surfaceContainer)
            assertTrue("$name : libellé $textRatio < $TEXT_AA", textRatio >= TEXT_AA)
            assertTrue("$name : chevron $textRatio < $NON_TEXT_AA", textRatio >= NON_TEXT_AA)
            val bodyRatio = WcagContrast.ratio(p.onSurface, p.surfaceContainer)
            assertTrue("$name : texte $bodyRatio < $TEXT_AA", bodyRatio >= TEXT_AA)
        }
    }

    @Test
    fun `privacy section sits between the health disclaimer and data and services`() {
        composeRule.setContent { FuelTheme { AboutScreen(onBack = {}, onOpenUrl = {}) } }
        fun top(id: Int) = composeRule.onNodeWithText(text(id)).fetchSemanticsNode().positionInRoot.y
        val disclaimer = top(R.string.about_disclaimer_title)
        val privacy = top(R.string.about_privacy_title)
        val link = top(R.string.about_privacy_link)
        val services = top(R.string.about_services_title)
        assertTrue(
            "ordre : $disclaimer < $privacy < $link < $services",
            disclaimer < privacy && privacy < link && link < services
        )
    }
}

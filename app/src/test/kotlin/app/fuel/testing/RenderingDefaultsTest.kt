package app.fuel.testing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Témoin de la configuration par défaut des tests (BUG-198), volontairement **sans** `@GraphicsMode` ni écran fixé :
 * il prouve l'effet de `robolectric.properties` (rendu `NATIVE`, écran 360 × 780 dp) et échoue si l'une des deux
 * lignes est retirée ou cassée. En rendu `LEGACY`, une phrase mesure quelques pixels ; l'écran par défaut de
 * Robolectric fait 320 × 470 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RenderingDefaultsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a short sentence has a realistic width at 100 percent`() {
        var widthPx = 0
        composeRule.setContent {
            Text(SENTENCE, fontSize = 16.sp, softWrap = false, onTextLayout = { widthPx = it.size.width })
        }
        composeRule.waitForIdle()
        val width = with(composeRule.density) { widthPx.toDp() }
        // « Composer le ravito » en 16 sp : environ 140 dp en rendu réel ; quelques pixels en LEGACY.
        assertTrue("« $SENTENCE » large de $width : rendu NATIVE attendu (robolectric.properties)", width > MIN_WIDTH)
    }

    @Test
    fun `the default screen is the 360 x 780 dp reference phone`() {
        var widthDp = 0
        var heightDp = 0
        var boxWidthPx = 0
        composeRule.setContent {
            val configuration = LocalConfiguration.current
            widthDp = configuration.screenWidthDp
            heightDp = configuration.screenHeightDp
            Box(Modifier.fillMaxSize().onSizeChanged { boxWidthPx = it.width })
        }
        composeRule.waitForIdle()
        assertEquals("largeur de l'écran par défaut (robolectric.properties)", 360, widthDp)
        assertEquals("hauteur de l'écran par défaut (robolectric.properties)", 780, heightDp)
        // Le contenu Compose occupe bien toute cette largeur.
        assertEquals(360f, with(composeRule.density) { boxWidthPx.toDp() }.value, 1f)
    }

    private companion object {
        const val SENTENCE = "Composer le ravito"
        val MIN_WIDTH: Dp = Dp(60f)
    }
}

package app.fuel.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import app.fuel.ui.theme.FuelTheme
import java.io.File
import kotlin.math.ceil
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 058 (CA8) : catalogue du kit J (actions, blocs, messages) en clair et en sombre, police à 100 %
 * et à 200 %, sur 360 dp de large → `058-kit-<page>-<variante>.png`. Données inventées. Ignoré sauf si
 * `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h4000dp-xhdpi")
class KitCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private enum class Variant(val tag: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("clair", false, 1f),
        DARK("sombre", true, 1f),
        LIGHT_200("clair-200", false, 2f),
        DARK_200("sombre-200", true, 2f)
    }

    private fun capture(page: KitCatalog.Page, name: String) {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) { Surface { KitCatalog.Show(page) } }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            val bounds = composeRule.onNodeWithTag(KitCatalog.TAG).getBoundsInRoot()
            val heightPx = ceil(bounds.bottom.value * composeRule.density.density).toInt()
            save("058-kit-$name-${variant.tag}.png", heightPx)
        }
    }

    /** Dessine la fenêtre et la recadre à la hauteur du catalogue. */
    private fun save(fileName: String, heightPx: Int) {
        val file = File(outDir, fileName)
        file.parentFile?.mkdirs()
        val view = composeRule.activity.window.decorView
        val full = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(full))
        val cropped = Bitmap.createBitmap(full, 0, 0, full.width, heightPx.coerceIn(1, full.height))
        file.outputStream().use { cropped.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `actions catalogue`() = capture(KitCatalog.Page.Actions, "actions")

    @Test
    fun `blocks catalogue`() = capture(KitCatalog.Page.Blocks, "blocs")

    @Test
    fun `messages catalogue`() = capture(KitCatalog.Page.Messages, "messages")
}

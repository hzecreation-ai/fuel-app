package app.fuel.feature.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures de contrôle du ticket 084-i (`084-i-methode-natation-*.png`) : section « Natation » de la page « Comment
 * c'est calculé » et ses sources, page par page depuis le titre de la section jusqu'au bas de l'écran ; clair, sombre,
 * police à 200 % (clair et sombre), sur 360 × 780 dp. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class MethodSwimmingCaptureTest {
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

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun y(text: String): Float = composeRule.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    @Test
    fun `method page - swimming section`() {
        val current = mutableStateOf(Variant.LIGHT)
        val scroll = ScrollState(0)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) {
                    Surface { MethodScreen(onBack = {}, showSwimming = true, scrollState = scroll) }
                }
            }
        }
        val title = composeRule.activity.getString(R.string.method_swimming_title)
        val intro = composeRule.activity.getString(R.string.method_intro, app.fuel.engine.ENGINE_VERSION.toString())
        Variant.entries.forEach { variant ->
            current.value = variant
            runBlocking { scroll.scrollTo(0) }
            composeRule.waitForIdle()
            // Titre de la section en haut de l'écran (à la place de l'introduction de la page).
            val start = (y(title) - y(intro)).roundToInt().coerceAtLeast(0)
            var position = start
            var page = 1
            while (true) {
                runBlocking { scroll.scrollTo(position) }
                save("084-i-methode-natation-${variant.tag}-%02d.png".format(page))
                if (scroll.value >= scroll.maxValue || page >= MAX_PAGES) break
                position = scroll.value + (scroll.viewportSize * PAGE_STEP).roundToInt()
                page++
            }
        }
    }

    private companion object {
        /** Recouvrement d'un écran au suivant (15 %), pour ne couper aucune ligne entre deux captures. */
        const val PAGE_STEP = 0.85f
        const val MAX_PAGES = 30
    }
}

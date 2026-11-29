package app.fuel.feature.products

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductType
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 032 (`docs/captures/032-*.png`, non versionnées) : grille d'icônes et de couleurs de l'éditeur,
 * en clair et en sombre. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ProductIconCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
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

    @Test
    fun `icon grid in light and dark themes`() {
        val dark = mutableStateOf(false)
        val form = ProductForm(name = "Gel café", type = ProductType.GEL, accent = ProductAccent.GREEN)
        composeRule.setContent {
            FuelTheme(darkTheme = dark.value) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(LocalFuelPalette.current.surface)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    ProductIconFields(form, onEdit = {})
                    ProductIconFields(form.copy(accent = ProductAccent.OCHRE), onEdit = {})
                }
            }
        }
        save("032-icones-clair.png")
        dark.value = true
        save("032-icones-sombre.png")
    }
}

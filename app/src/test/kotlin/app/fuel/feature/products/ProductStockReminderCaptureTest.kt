package app.fuel.feature.products

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.model.ProductType
import app.fuel.feature.home.windowRootViews
import app.fuel.ui.theme.FuelTheme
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
 * Captures du ticket 052 (`docs/captures/052-rappel-stock-*.png`, non versionnées) : dialogue « Stock non renseigné »
 * par-dessus l'éditeur d'un nouveau gel, en clair et en sombre. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ProductStockReminderCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    /** Éditeur (fenêtre de l'activité), voile du dialogue, puis le dialogue centré (sa propre fenêtre). */
    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val activity = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(activity.width, activity.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        activity.draw(canvas)
        canvas.drawColor(Color.argb(0x99, 0, 0, 0))
        windowRootViews().filter { it !== activity && it.width > 0 }.forEach { dialog ->
            canvas.save()
            canvas.translate((activity.width - dialog.width) / 2f, (activity.height - dialog.height) / 2f)
            dialog.draw(canvas)
            canvas.restore()
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `stock reminder dialog in light and dark themes`() {
        val dark = mutableStateOf(false)
        val form = ProductForm(name = "Gel citron", type = ProductType.GEL, carbsText = "25", sodiumText = "50")
        composeRule.setContent {
            FuelTheme(darkTheme = dark.value) {
                ProductEditorContent(
                    state = ProductEditorUiState(form = form, savedForm = form, stockReminder = true),
                    onEdit = {},
                    onSave = {},
                    onDuplicate = {},
                    onDelete = {},
                    onBack = {}
                )
            }
        }
        save("052-rappel-stock-clair.png")
        dark.value = true
        save("052-rappel-stock-sombre.png")
    }
}

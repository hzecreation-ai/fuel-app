package app.fuel.feature.products

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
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
 * Captures du ticket 049 (`docs/captures/049-*.png`, non versionnées) : liste avec stock, « Stock bas » et « Épuisé »,
 * section « Stock » de l'éditeur ; en clair et en sombre. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ProductStockCaptureTest {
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

    @Composable
    private fun themed(dark: Boolean, content: @Composable () -> Unit) {
        FuelTheme(darkTheme = dark) {
            CompositionLocalProvider(LocalContentColor provides LocalFuelPalette.current.onSurface) {
                Box(Modifier.fillMaxSize().background(LocalFuelPalette.current.background)) { content() }
            }
        }
    }

    private val products = listOf(
        ProductEntity(
            1,
            "Gel citron",
            ProductType.GEL,
            25.0,
            sodiumMg = 50.0,
            isFavorite = true,
            stock = 12.0,
            stockAlertThreshold = 4.0
        ),
        ProductEntity(
            2,
            "Gel caféine",
            ProductType.GEL,
            25.0,
            caffeineMg = 75.0,
            isFavorite = true,
            icon = ProductIcon.CAFFEINE,
            accent = ProductAccent.TEAL,
            stock = 3.0,
            stockAlertThreshold = 4.0
        ),
        ProductEntity(3, "Barre amande", ProductType.BAR, 40.0, stock = 0.0, stockAlertThreshold = 2.0),
        ProductEntity(
            4,
            "Boisson iso 500",
            ProductType.DRINK,
            30.0,
            sodiumMg = 300.0,
            volumeMl = 500.0,
            stock = 6.5
        ),
        ProductEntity(5, "Pastilles de sel", ProductType.SALT_TABLET, 0.0, sodiumMg = 215.0)
    )

    @Test
    fun `list with stock and low stock badges in light and dark themes`() {
        val dark = mutableStateOf(false)
        val state = ProductListUiState.of(products)
        composeRule.setContent {
            themed(dark.value) {
                ProductListContent(state, onAdd = { _, _ -> }, onOpen = {}, onFavoriteChange = { _, _ -> })
            }
        }
        save("049-liste-clair.png")
        dark.value = true
        save("049-liste-sombre.png")
    }

    @Test
    fun `editor stock section in light and dark themes`() {
        val dark = mutableStateOf(false)
        val form = ProductForm.from(products[1])
        composeRule.setContent {
            themed(dark.value) {
                ProductEditorContent(
                    state = ProductEditorUiState(mode = EditorMode.EDIT, form = form, savedForm = form),
                    onEdit = {},
                    onSave = {},
                    onDuplicate = {},
                    onDelete = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText("Seuil d'alerte — facultatif").performScrollTo()
        save("049-editeur-clair.png")
        dark.value = true
        composeRule.onNodeWithText("Seuil d'alerte — facultatif").performScrollTo()
        save("049-editeur-sombre.png")
    }
}

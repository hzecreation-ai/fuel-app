package app.fuel.feature.products

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductType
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
import org.robolectric.shadows.ShadowDialog

/**
 * Captures du ticket 073 (`docs/captures/073-*.png`, non versionnées) : liste complète, « Mes produits » vide et
 * choix du type, en clair et en sombre, police à 100 % et 200 %, sur 360 dp de large. Le suffixe vient de
 * `FUEL_CAPTURES_SUFFIX` (« avant », « apres »). Données inventées. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi")
class ProductListCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val suffix: String = System.getenv("FUEL_CAPTURES_SUFFIX") ?: "apres"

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

    private val models = listOf(
        ProductEntity(101, "Gel 25 g", ProductType.GEL, carbsG = 25.0, isBuiltIn = true),
        ProductEntity(102, "Barre 40 g", ProductType.BAR, carbsG = 40.0, isBuiltIn = true),
        ProductEntity(
            103,
            "Bidon 500 mL boisson 60 g/L",
            ProductType.DRINK,
            carbsG = 30.0,
            volumeMl = 500.0,
            isBuiltIn = true
        ),
        ProductEntity(
            104,
            "Pastille de sel 200 mg",
            ProductType.SALT_TABLET,
            carbsG = 0.0,
            sodiumMg = 200.0,
            isBuiltIn = true
        )
    )

    private val own = listOf(
        ProductEntity(
            1,
            "Boisson iso maison",
            ProductType.DRINK,
            carbsG = 40.0,
            sodiumMg = 350.5,
            volumeMl = 500.0,
            fructoseRatio = 0.8,
            isFavorite = true,
            accent = ProductAccent.TEAL
        ),
        ProductEntity(2, "Gel citron", ProductType.GEL, carbsG = 25.0, isFavorite = true, stock = 12.0),
        ProductEntity(
            3,
            "Gel caféine",
            ProductType.GEL,
            carbsG = 25.0,
            sodiumMg = 50.0,
            caffeineMg = 75.0,
            stock = 2.0,
            stockAlertThreshold = 3.0,
            accent = ProductAccent.PLUM
        ),
        ProductEntity(4, "Barre amande", ProductType.BAR, carbsG = 40.0, stock = 0.0),
        ProductEntity(5, "Pastille de sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 215.0),
        ProductEntity(6, "Gourde 1 L", ProductType.DRINK, carbsG = 80.0, sodiumMg = 1000.0, volumeMl = 1000.0)
    )

    private fun capture(scene: String, content: @Composable () -> Unit) {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) { Surface { content() } }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            save("073-$scene-${variant.tag}-$suffix.png")
        }
    }

    /** Vue de l'activité, puis la fenêtre du dialogue ouvert (s'il y en a un) par-dessus, à sa place. */
    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        val dialog: Dialog? = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }
        dialog?.window?.decorView?.let { dialogView ->
            canvas.drawARGB(SCRIM_ALPHA, 0, 0, 0)
            canvas.save()
            canvas.translate(
                ((view.width - dialogView.width) / 2).toFloat(),
                ((view.height - dialogView.height) / 2).toFloat()
            )
            dialogView.draw(canvas)
            canvas.restore()
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `full list`() = capture("liste") {
        ProductListContent(
            state = ProductListUiState.of(own + models),
            onAdd = { _, _ -> },
            onOpen = {},
            onFavoriteChange = { _, _ -> }
        )
    }

    @Test
    fun `my products empty`() = capture("vide") {
        ProductListContent(
            state = ProductListUiState.of(models),
            onAdd = { _, _ -> },
            onOpen = {},
            onFavoriteChange = { _, _ -> }
        )
    }

    @Test
    fun `type choice`() = capture("choix-type") {
        ProductListContent(
            state = ProductListUiState.of(own + models),
            onAdd = { _, _ -> },
            onOpen = {},
            onFavoriteChange = { _, _ -> },
            typeChoiceRequested = true
        )
    }

    private companion object {
        const val SCRIM_ALPHA = 0x80
    }
}

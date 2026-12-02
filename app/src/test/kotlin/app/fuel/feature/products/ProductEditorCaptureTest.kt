package app.fuel.feature.products

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductType
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 074 (`docs/captures/074-*.png`, non versionnées) : création d'un gel, modification avec une
 * erreur de borne, choix de l'icône (grille amenée à l'écran), en clair et en sombre, police à 100 % et 200 %, sur un
 * écran de 360 × 780 dp. Suffixe `FUEL_CAPTURES_SUFFIX` (« avant », « apres ») ; n'utilise que l'API de l'écran
 * commune avant et après le ticket. Données inventées. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class ProductEditorCaptureTest {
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

    private fun capture(scene: String, state: ProductEditorUiState, scrollToIcons: Boolean = false) {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) {
                    Surface {
                        ProductEditorContent(
                            state = state,
                            onEdit = {},
                            onSave = {},
                            onDuplicate = {},
                            onDelete = {},
                            onBack = {}
                        )
                    }
                }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            if (scrollToIcons) {
                val app = RuntimeEnvironment.getApplication()
                val cell = app.getString(
                    R.string.product_icon_choice,
                    app.getString(R.string.product_icon_candy)
                )
                composeRule.onNodeWithContentDescription(cell).performScrollTo()
            }
            save("074-$scene-${variant.tag}-$suffix.png")
        }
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
    fun `creating a gel`() = capture(
        "creation-gel",
        ProductEditorUiState(
            mode = EditorMode.CREATE,
            form = ProductForm(name = "Gel citron", type = ProductType.GEL, carbsText = "25", sodiumText = "50")
        )
    )

    @Test
    fun `editing with a range error`() {
        val saved = ProductForm(
            name = "Boisson iso maison",
            type = ProductType.DRINK,
            carbsText = "40",
            sodiumText = "350,5",
            volumeText = "500",
            accent = ProductAccent.TEAL
        )
        capture(
            "modif-erreur",
            ProductEditorUiState(
                mode = EditorMode.EDIT,
                form = saved.copy(carbsText = "600"),
                savedForm = saved,
                editedId = 1,
                plannedSessionsUsing = 2
            )
        )
    }

    @Test
    fun `choosing the icon`() = capture(
        "icone",
        ProductEditorUiState(
            mode = EditorMode.CREATE,
            form = ProductForm(
                name = "Pastille de sel",
                type = ProductType.SALT_TABLET,
                sodiumText = "215",
                icon = ProductIcon.CANDY,
                accent = ProductAccent.PLUM
            )
        ),
        scrollToIcons = true
    )
}

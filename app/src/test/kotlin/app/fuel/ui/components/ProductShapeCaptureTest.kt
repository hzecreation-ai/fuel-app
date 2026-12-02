package app.fuel.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.composition.CompositionTargets
import app.fuel.feature.fueling.FuelingContent
import app.fuel.feature.fueling.FuelingUiState
import app.fuel.feature.fueling.PlanItem
import app.fuel.feature.products.ProductListContent
import app.fuel.feature.products.ProductListUiState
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
 * Captures avant / après du ticket 059 (`docs/captures/059-produits-*.png`, `059-ravito-*.png`, non versionnées) :
 * la pastille d'un produit prend la forme de son nutriment principal (arche pour une boisson, gemme pour une
 * pastille de sel, fleur sinon). Le suffixe vient de `FUEL_CAPTURES_SUFFIX` (« avant », « apres »). Données
 * inventées. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ProductShapeCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val suffix: String = System.getenv("FUEL_CAPTURES_SUFFIX") ?: "apres"

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private val products = listOf(
        ProductEntity(1, "Gel citron", ProductType.GEL, carbsG = 25.0, isFavorite = true),
        ProductEntity(
            2,
            "Boisson iso",
            ProductType.DRINK,
            carbsG = 40.0,
            sodiumMg = 350.0,
            volumeMl = 500.0,
            accent = ProductAccent.TEAL
        ),
        ProductEntity(3, "Pastille de sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 300.0),
        ProductEntity(4, "Barre amande", ProductType.BAR, carbsG = 40.0, accent = ProductAccent.PLUM),
        ProductEntity(5, "Eau plate", ProductType.DRINK, carbsG = 0.0, volumeMl = 500.0, icon = ProductIcon.BOTTLE),
        ProductEntity(6, "Capsule de sel", ProductType.OTHER, carbsG = 0.0, sodiumMg = 200.0)
    )

    private val session = SessionEntity(
        id = 1,
        sport = Sport.CYCLING,
        plannedStartAt = 0L,
        durationMin = 150,
        intensityMode = IntensityMode.RPE,
        status = SessionStatus.PLANNED,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 75.0,
        targetCarbsTotalG = 188.0,
        targetWaterMlph = 0.0,
        targetSodiumMgph = 0.0,
        calcDetailsJson = "{}"
    )

    private fun capture(screen: String, content: @Composable () -> Unit) {
        val dark = mutableStateOf(false)
        composeRule.setContent { FuelTheme(darkTheme = dark.value) { Surface { content() } } }
        save("059-$screen-clair-$suffix.png")
        dark.value = true
        save("059-$screen-sombre-$suffix.png")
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
    fun `product list`() = capture("produits") {
        ProductListContent(
            state = ProductListUiState.of(products),
            onAdd = { _, _ -> },
            onOpen = {},
            onFavoriteChange = { _, _ -> }
        )
    }

    @Test
    fun `fueling plan`() {
        val lines = products.take(4).mapIndexed { index, product ->
            PlanItem("p$index", product.id, ProductSnapshot.of(product), 2.0)
        }
        capture("ravito") {
            FuelingContent(
                state = FuelingUiState(
                    loading = false,
                    session = session,
                    targets = CompositionTargets(durationHours = 2.5, carbsGramsPerHour = 75.0),
                    lines = lines,
                    savedLines = lines,
                    library = products
                ),
                onBack = {},
                onPropose = {},
                onAdjust = { _, _ -> },
                onAddProduct = {},
                onSave = {},
                onSaveTemplate = {},
                onApplyTemplate = {},
                onMessageShown = {}
            )
        }
    }
}

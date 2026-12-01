package app.fuel.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelDimens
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
 * Catalogue du ticket 059 (`docs/captures/059-kit-*.png`, non versionnées) : formes de 16 à 116 dp, badges dans
 * chaque variante et taille, jauges dans chaque état, pastilles de produit par type. En clair, en sombre, à 100 % et
 * 200 % de police, plus 130 % en clair (écran de 360 dp). Données inventées. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2600dp-xxhdpi")
class NutrientKitCaptureTest {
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
        DARK_200("sombre-200", true, 2f),

        // QA 059 : dernière échelle où le chiffre reste dans la forme (débords contre les bords de la forme).
        LIGHT_130("clair-130", false, 1.3f)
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
    fun `kit catalogue`() {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) { Surface { Catalogue() } }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            save("059-kit-${variant.tag}.png")
        }
    }

    @Composable
    private fun Title(text: String) =
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))

    @Composable
    private fun Catalogue() {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Title("Formes (16 à 116 dp)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                Nutrient.entries.forEach { nutrient ->
                    listOf(16.dp, 36.dp, 56.dp).forEach { side ->
                        Box(
                            Modifier
                                .size(side)
                                .clip(NutrientShape.of(nutrient))
                                .background(LocalFuelPalette.current.primaryContainer)
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Nutrient.entries.forEach { nutrient ->
                    Box(
                        Modifier
                            .size(FuelDimens.nutrientBadgeXLarge)
                            .clip(NutrientShape.of(nutrient))
                            .background(LocalFuelPalette.current.primaryContainer)
                    )
                }
            }

            Title("Badges : Tonal, Hero, OnAmber")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NutrientBadge(Nutrient.CARBS, size = NutrientBadgeSize.Large, value = "75", unit = "g/h")
                NutrientBadge(Nutrient.WATER, size = NutrientBadgeSize.Large, value = "600", unit = "mL/h")
                NutrientBadge(Nutrient.SODIUM, size = NutrientBadgeSize.Large, value = "500", unit = "mg/h")
                NutrientBadge(
                    Nutrient.CARBS,
                    variant = NutrientBadgeVariant.Hero,
                    size = NutrientBadgeSize.XLarge,
                    value = "75",
                    unit = "g/h",
                    caption = "188 g au total"
                )
                NutrientBadge(
                    Nutrient.WATER,
                    variant = NutrientBadgeVariant.Tonal,
                    size = NutrientBadgeSize.XLarge,
                    value = "1 500",
                    unit = "mL"
                )
            }
            Surface(color = LocalFuelPalette.current.tertiary, contentColor = LocalFuelPalette.current.onTertiary) {
                FlowRow(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Nutrient.entries.forEach {
                        NutrientBadge(it, variant = NutrientBadgeVariant.OnAmber, size = NutrientBadgeSize.Small)
                    }
                    NutrientBadge(
                        Nutrient.CARBS,
                        variant = NutrientBadgeVariant.OnAmber,
                        size = NutrientBadgeSize.XSmall
                    )
                    NutrientBadge(
                        Nutrient.SODIUM,
                        variant = NutrientBadgeVariant.OnAmber,
                        size = NutrientBadgeSize.Medium
                    )
                }
            }

            Title("Badges d'état")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NutrientBadge(Nutrient.CARBS, variant = NutrientBadgeVariant.State, state = GaugeState.InTarget)
                NutrientBadge(Nutrient.WATER, variant = NutrientBadgeVariant.State, state = GaugeState.Below)
                NutrientBadge(Nutrient.SODIUM, variant = NutrientBadgeVariant.State, state = GaugeState.Above)
                NutrientBadge(
                    Nutrient.SODIUM,
                    variant = NutrientBadgeVariant.State,
                    state = GaugeState.Above,
                    size = NutrientBadgeSize.Large,
                    value = "1 400",
                    unit = "mg"
                )
            }

            Title("Jauges")
            val gauges: @Composable () -> Unit = {
                ShapeGauge(Nutrient.CARBS, 180.0, 188.0, GaugeState.InTarget, "180", "188", "g", "Dans la cible")
                ShapeGauge(
                    Nutrient.WATER,
                    1_000.0,
                    1_500.0,
                    GaugeState.Below,
                    "1 000",
                    "1 500",
                    "mL",
                    "Manque 500 mL"
                )
                ShapeGauge(
                    Nutrient.SODIUM,
                    1_400.0,
                    1_250.0,
                    GaugeState.Above,
                    "1 400",
                    "1 250",
                    "mg",
                    "150 mg de trop"
                )
            }
            if (LocalDensity.current.fontScale > NutrientKit.INLINE_FONT_SCALE) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { gauges() }
            } else {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) { gauges() }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShapeGauge(Nutrient.WATER, 0.0, 1_500.0, GaugeState.Empty, "0", "1 500", "mL", "Rien de prévu")
                ShapeGauge(Nutrient.CARBS, 60.0, 188.0, GaugeState.Below, "60", "188", "g", "Manque 128 g")
            }

            Title("Pastilles de produit")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(
                    ProductSnapshot("Gel", ProductType.GEL, carbsG = 25.0),
                    ProductSnapshot("Barre", ProductType.BAR, carbsG = 40.0, accentName = ProductAccent.PLUM.name),
                    ProductSnapshot("Boisson", ProductType.DRINK, carbsG = 40.0, accentName = ProductAccent.TEAL.name),
                    ProductSnapshot("Sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 300.0),
                    ProductSnapshot("Capsule", ProductType.OTHER, carbsG = 0.0, sodiumMg = 200.0),
                    ProductSnapshot("Compote", ProductType.FOOD, carbsG = 20.0, accentName = ProductAccent.SLATE.name)
                ).forEach { ProductIconBadge(it, size = 48.dp) }
            }
        }
    }
}

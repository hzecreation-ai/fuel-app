package app.fuel.feature.fueling

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.domain.PlanItem
import app.fuel.testing.TimelineFixtures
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
 * Captures de BUG-138 (`docs/captures/BUG-138-*.png`) : barre du haut de « Composer le ravito » et de « Horaires des
 * prises », avant (sans croix) et après (croix « Fermer »), clair et sombre, police à 100 % et 200 % sur 360 dp.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xxhdpi")
class CloseFlowCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val dark = mutableStateOf(false)
    private val fontScale = mutableFloatStateOf(1f)
    private val withClose = mutableStateOf(false)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun show(screen: @Composable (onClose: (() -> Unit)?) -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.floatValue)) {
                FuelTheme(darkTheme = dark.value) { screen(if (withClose.value) ({}) else null) }
            }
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

    /** Avant / après, clair et sombre, à 100 % et 200 %. */
    private fun saveAll(name: String) {
        for ((close, moment) in listOf(false to "avant", true to "apres")) {
            withClose.value = close
            for ((scale, label) in listOf(1f to "100", 2f to "200")) {
                fontScale.floatValue = scale
                dark.value = false
                save("BUG-138-$name-$moment-$label-clair.png")
                dark.value = true
                save("BUG-138-$name-$moment-$label-sombre.png")
            }
        }
    }

    @Test
    fun `fueling top bar`() {
        val gel = PlanItem("p1", 1L, ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0), 3.0)
        val state = FuelingUiState(loading = false, lines = listOf(gel), savedLines = listOf(gel))
        show { onClose ->
            FuelingContent(
                state = state,
                onBack = {},
                onPropose = {},
                onAdjust = { _, _ -> },
                onAddProduct = {},
                onSave = {},
                onSaveTemplate = {},
                onApplyTemplate = {},
                onMessageShown = {},
                onClose = onClose
            )
        }
        saveAll("ravito")
    }

    @Test
    fun `schedule top bar`() {
        val state = TimelineFixtures.state()
        show { onClose -> ScheduleContent(state, ScheduleActions(onClose = onClose)) }
        saveAll("horaires")
    }
}

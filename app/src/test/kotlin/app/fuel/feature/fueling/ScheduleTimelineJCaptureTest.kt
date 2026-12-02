package app.fuel.feature.fueling

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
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
 * Captures du ticket 070 (`docs/captures/070-*.png`) : frise J d'une sortie de 2 h 30 à 6 prises avec boisson
 * continue (deux bidons), sans prise choisie puis avec la prise de 1:00 choisie ; clair et sombre, police à 100 % et
 * 150 % (bascule en liste). Suffixe facultatif `FUEL_CAPTURES_SUFFIX` (ex. « -avant »). Ignoré sans
 * `FUEL_CAPTURES_DIR`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1600dp-xxhdpi")
class ScheduleTimelineJCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val suffix: String = System.getenv("FUEL_CAPTURES_SUFFIX").orEmpty()
    private val dark = mutableStateOf(false)
    private val fontScale = mutableFloatStateOf(1f)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    /** Six prises sur 2 h 30 (gels, gel caféiné, barre) et deux bidons bus en continu. */
    private fun sixIntakes(): ScheduleUiState = with(TimelineFixtures) {
        state(lines = listOf(gel, caffeine, bar.copy(quantity = 1.0), drink), durationMin = 150)
    }

    private fun show(state: ScheduleUiState) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.floatValue)) {
                FuelTheme(darkTheme = dark.value) { ScheduleContent(state, ScheduleActions()) }
            }
        }
    }

    private fun save(name: String) {
        val file = File(outDir, "$name$suffix.png")
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Clair et sombre à 100 %, puis à 150 %. */
    private fun saveAll(name: String) {
        for ((scale, label) in listOf(1f to "100", 1.5f to "150")) {
            fontScale.floatValue = scale
            dark.value = false
            save("070-$name-$label-clair")
            dark.value = true
            save("070-$name-$label-sombre")
        }
        fontScale.floatValue = 1f
        dark.value = false
    }

    @Test
    fun `timeline of six intakes with continuous drink`() {
        show(sixIntakes())
        saveAll("frise")
    }

    @Test
    fun `intake chosen on the timeline`() {
        show(sixIntakes())
        composeRule.onNodeWithContentDescription("Prise à 1:00", substring = true).performScrollTo().performClick()
        saveAll("prise-choisie")
    }
}

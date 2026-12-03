package app.fuel.feature.session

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
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 065 (`docs/captures/065-*.png`) : résultat manuel, résultat avec avertissement de chaleur,
 * résultat Intervals.icu et détail du calcul, en clair et en sombre, police à 100 % et 200 %, sur 360 × 780 dp.
 * Suffixe tiré de `FUEL_CAPTURES_SUFFIX` (« avant », « apres »). Données inventées, aucun appel réseau.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class ResultCaptureTest {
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

    private fun calculation(temperature: Double): SessionCalculation {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 150.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = temperature,
                relativeHumidityPercent = 50.0
            )
        )
        return (outcome as SessionOutcome.Success).calculation
    }

    private fun captureAll(screen: String, content: @Composable () -> Unit) {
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
            save("065-$screen-${variant.tag}-$suffix.png")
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
    fun `manual result`() {
        val calc = calculation(20.0)
        captureAll("resultat") {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {}, onDetail = {}, onSave = {})
        }
    }

    @Test
    fun `result with heat warning`() {
        val calc = calculation(33.0)
        captureAll("resultat-chaleur") {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {}, onDetail = {}, onSave = {})
        }
    }

    @Test
    fun `saved result`() {
        val calc = calculation(20.0)
        captureAll("resultat-enregistre") {
            ResultContent(
                calc,
                SaveStatus.SAVED,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                onCompose = {}
            )
        }
    }

    @Test
    fun `intervals result`() {
        val calc = calculation(20.0)
        val start = LocalDateTime.parse("2030-06-01T09:30:00").atZone(ZoneId.systemDefault()).toInstant()
        val source = ResultSource("Sortie longue des cols", start.toEpochMilli(), WeatherSource.NONE)
        captureAll("resultat-intervals") {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source)
        }
    }

    @Test
    fun `intervals result with heat`() {
        val calc = calculation(33.0)
        val start = LocalDateTime.parse("2030-06-01T09:30:00").atZone(ZoneId.systemDefault()).toInstant()
        val source = ResultSource("Sortie longue des cols", start.toEpochMilli(), WeatherSource.AUTO)
        captureAll("resultat-intervals-chaleur") {
            ResultContent(calc, SaveStatus.NEW, saving = false, onBack = {
            }, onDetail = {}, onSave = {}, source = source)
        }
    }

    @Test
    fun `calculation detail`() {
        val calc = calculation(20.0)
        captureAll("detail") { DetailContent(calc, onBack = {}) }
    }
}

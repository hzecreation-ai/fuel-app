package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import app.fuel.data.model.IntensityMode
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.ui.theme.FuelTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures de contrôle du ticket 084-f (`084-f-*.png`), même mécanisme que celles du 084-e : résultat et détail du
 * calcul d'une séance de natation en piscine, en eau libre sans ravitaillement (1 h 15, et 2 h 30 en eau chaude) et en
 * eau libre avec ravitaillement (3 h, exemple de la maquette 084-a) ; en clair et en sombre, police à 100 % et 200 %,
 * sur 360 × 780 dp, haut puis bas de l'écran. Données inventées. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SwimmingResultCaptureTest {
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
        DARK_200("sombre-200", true, 2f)
    }

    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private fun swim(
        minutes: Double,
        venue: WaterVenue,
        feedSupport: Boolean = false,
        waterTemperature: Double? = null,
        wetsuit: Boolean = false,
        level: IntensityLevel = IntensityLevel.TEMPO
    ): SessionCalculation = (
        SessionCalculator().calculate(
            SessionRequest(
                sport = waterSport,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = minutes,
                level = level,
                bodyMassKg = 70.0,
                waterVenue = venue,
                waterTemperatureCelsius = waterTemperature,
                wetsuit = wetsuit,
                feedSupport = feedSupport
            )
        ) as SessionOutcome.Success
        ).calculation

    /**
     * Captures haut et bas ; avec [middleText], aussi une capture « milieu » centrée sur la ligne qui contient ce
     * texte (partie centrale du détail, revue du 084-f).
     */
    private fun captureAll(screen: String, middleText: String? = null, content: @Composable (ScrollState) -> Unit) {
        val current = mutableStateOf(Variant.LIGHT)
        val scroll = ScrollState(0)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) { Surface { content(scroll) } }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            runBlocking { scroll.scrollTo(0) }
            save("084-f-$screen-${variant.tag}-haut.png")
            runBlocking { scroll.scrollTo(scroll.maxValue) }
            save("084-f-$screen-${variant.tag}-bas.png")
            if (middleText != null) {
                runBlocking { scroll.scrollTo(0) }
                composeRule.onNodeWithText(middleText, substring = true).performScrollTo()
                // La ligne arrive en bas de l'écran : la remonter vers le milieu.
                val third = composeRule.activity.window.decorView.height / 3f
                runBlocking { scroll.scrollBy(third) }
                save("084-f-$screen-${variant.tag}-milieu.png")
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

    private fun result(screen: String, calculation: SessionCalculation, saveStatus: SaveStatus = SaveStatus.NEW) =
        captureAll(screen) { scroll ->
            ResultContent(
                calculation,
                saveStatus,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                onCompose = {},
                scrollState = scroll
            )
        }

    private fun detail(screen: String, calculation: SessionCalculation, middleText: String? = null) =
        captureAll(screen, middleText) { scroll -> DetailContent(calculation, onBack = {}, scrollState = scroll) }

    @Test
    fun `pool 1 h`() = result("piscine", swim(60.0, WaterVenue.POOL))

    @Test
    fun `pool 1 h saved`() = result("piscine-enregistree", swim(60.0, WaterVenue.POOL), SaveStatus.SAVED)

    @Test
    fun `pool 1 h detail`() = detail("piscine-detail", swim(60.0, WaterVenue.POOL))

    @Test
    fun `open water 1 h 15 without feed support`() = result("eau-libre-sans-ravito", swim(75.0, WaterVenue.OPEN_WATER))

    @Test
    fun `open water 2 h 30 without feed support, warm water`() = result(
        "eau-libre-sans-ravito-chaude",
        swim(150.0, WaterVenue.OPEN_WATER, waterTemperature = 27.0, wetsuit = true)
    )

    @Test
    fun `open water 3 h with feed support`() = result(
        "eau-libre-ravito",
        swim(
            180.0,
            WaterVenue.OPEN_WATER,
            feedSupport = true,
            waterTemperature = 22.0,
            level = IntensityLevel.THRESHOLD
        )
    )

    @Test
    fun `open water 3 h with feed support detail`() = detail(
        "eau-libre-ravito-detail",
        swim(
            180.0,
            WaterVenue.OPEN_WATER,
            feedSupport = true,
            waterTemperature = 22.0,
            level = IntensityLevel.THRESHOLD
        ),
        middleText = PLAFOND_EAU
    )

    /** Eau à 30 °C sur 4 h : l'eau conseillée est ramenée au plafond d'eau de la natation (« Appliqué », CA4). */
    @Test
    fun `open water 4 h with feed support in warm water detail, water cap applied`() = detail(
        "eau-libre-ravito-chaude-detail",
        swim(240.0, WaterVenue.OPEN_WATER, feedSupport = true, waterTemperature = 30.0),
        middleText = PLAFOND_EAU
    )

    private companion object {
        /** Libellé de la ligne « Plafond d'eau du sport » (`detail_sport_water_cap`). */
        const val PLAFOND_EAU = "Plafond d'eau du sport"
    }
}

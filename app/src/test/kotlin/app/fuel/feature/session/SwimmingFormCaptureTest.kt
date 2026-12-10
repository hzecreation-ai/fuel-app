package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.UserProfile
import app.fuel.domain.SessionForm
import app.fuel.domain.StartDay
import app.fuel.engine.InputError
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
 * Captures de contrôle du ticket 084-e (`084-e-*.png`), même mécanisme que celles du 075 : saisie d'une séance de
 * natation en piscine, en eau libre avec ravitaillement (eau réglée, bloc replié) et avec une température hors bornes
 * (bloc déplié, erreur du moteur) ; en clair et en sombre, police à 100 % et 200 %, sur 360 × 780 dp, haut puis bas de
 * l'écran. Données inventées, aucun appel réseau. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SwimmingFormCaptureTest {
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

    private val pool = SessionForm(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        level = IntensityLevel.EASY,
        startDay = StartDay.TOMORROW,
        startTimeText = "07:00",
        durationHoursText = "1",
        durationMinutesText = "0",
        waterVenue = WaterVenue.POOL
    )

    /** Exemple de la maquette 084-a : « Tour du lac », eau libre 3 h, Tempo, eau 22 °C, ravitaillement prévu. */
    private val openWater = pool.copy(
        level = IntensityLevel.TEMPO,
        startTimeText = "08:00",
        durationHoursText = "3",
        waterVenue = WaterVenue.OPEN_WATER,
        waterTemperatureText = "22",
        feedSupport = true
    )

    private fun state(form: SessionForm, transform: (NewSessionUiState) -> NewSessionUiState = { it }) = transform(
        NewSessionUiState(
            profile = UserProfile(ftpW = 210),
            form = form,
            pristineForm = form,
            weatherAvailable = true,
            intervals = IntervalsUi(available = true)
        )
    )

    private fun captureAll(screen: String, state: NewSessionUiState) {
        val current = mutableStateOf(Variant.LIGHT)
        val scroll = ScrollState(0)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) {
                    Surface {
                        SessionFormContent(
                            state = state,
                            onEdit = {},
                            onSport = {},
                            onCalculate = {},
                            onBack = {},
                            scrollState = scroll
                        )
                    }
                }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            runBlocking { scroll.scrollTo(0) }
            save("084-e-$screen-${variant.tag}-haut.png")
            runBlocking { scroll.scrollTo(scroll.maxValue) }
            save("084-e-$screen-${variant.tag}-bas.png")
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
    fun `swimming pool`() = captureAll("piscine", state(pool))

    @Test
    fun `open water with feed support`() = captureAll("eau-libre-ravitaillement", state(openWater))

    @Test
    fun `water temperature out of range`() = captureAll(
        "eau-hors-bornes",
        state(openWater.copy(waterTemperatureText = "45", wetsuit = true)) {
            it.copy(showErrors = true, engineErrors = listOf(InputError.WATER_TEMPERATURE_OUT_OF_RANGE))
        }
    )
}

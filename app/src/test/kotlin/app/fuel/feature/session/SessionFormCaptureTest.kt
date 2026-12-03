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
import app.fuel.domain.SavedSessionRecord
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionRequest
import app.fuel.domain.StartDay
import app.fuel.engine.InputError
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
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
 * Captures du ticket 075 (`docs/captures/075-*.png`) : nouvelle séance (vélo avec IF, course au ressenti, trail avec
 * distance et D+), erreur de saisie, météo hors ligne et modification d'une séance ; en clair et en sombre, police à
 * 100 % et 200 %, sur 360 × 780 dp, haut puis bas de l'écran. Suffixe tiré de `FUEL_CAPTURES_SUFFIX` (« avant »,
 * « apres »). Données inventées, aucun appel réseau. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SessionFormCaptureTest {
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

    private val profile = UserProfile(ftpW = 210)

    private fun state(form: SessionForm, transform: (NewSessionUiState) -> NewSessionUiState = { it }) = transform(
        NewSessionUiState(
            profile = profile,
            form = form,
            pristineForm = form,
            weatherAvailable = true,
            intervals = IntervalsUi(available = true)
        )
    )

    private fun captureAll(screen: String, state: NewSessionUiState, deletable: Boolean = false) {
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
                            scrollState = scroll,
                            onDelete = if (deletable) ({}) else null
                        )
                    }
                }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            runBlocking { scroll.scrollTo(0) }
            save("075-$screen-${variant.tag}-haut-$suffix.png")
            runBlocking { scroll.scrollTo(scroll.maxValue) }
            save("075-$screen-${variant.tag}-bas-$suffix.png")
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

    private val ride = SessionForm(
        sport = Sport.CYCLING,
        intensityMode = IntensityMode.IF,
        startDay = StartDay.TOMORROW,
        startTimeText = "08:30",
        durationHoursText = "2",
        durationMinutesText = "30",
        intensityFactorText = "0,70"
    )

    @Test
    fun `ride with IF`() = captureAll("velo-if", state(ride))

    @Test
    fun `run with perceived effort`() = captureAll(
        "course-ressenti",
        state(
            SessionForm(
                sport = Sport.RUNNING,
                intensityMode = IntensityMode.RPE,
                rpe = 6,
                startTimeText = "18:15",
                durationHoursText = "1",
                durationMinutesText = "10",
                temperatureText = "24",
                humidityText = "60"
            )
        )
    )

    @Test
    fun `trail with distance and elevation`() = captureAll(
        "trail",
        state(
            SessionForm(
                sport = Sport.TRAIL,
                intensityMode = IntensityMode.LEVEL,
                level = IntensityLevel.TEMPO,
                startTimeText = "07:00",
                distanceText = "32",
                elevationText = "1800"
            )
        )
    )

    @Test
    fun `input error`() = captureAll(
        "erreur",
        state(ride.copy(durationHoursText = "", durationMinutesText = "", intensityFactorText = "3")) {
            it.copy(
                showErrors = true,
                engineErrors = listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE)
            )
        }
    )

    @Test
    fun `weather offline`() = captureAll(
        "meteo-hors-ligne",
        state(ride) { it.copy(weather = WeatherFetch.Failed(WeatherFailure.NO_NETWORK)) }
    )

    @Test
    fun `weather loading`() = captureAll("meteo-chargement", state(ride) { it.copy(weather = WeatherFetch.Loading) })

    @Test
    fun `edit a saved session`() {
        val request = SessionRequest(
            sport = Sport.CYCLING,
            intensityMode = IntensityMode.IF,
            durationMinutes = 150.0,
            ftpWatts = 210.0,
            intensityFactor = 0.7
        )
        captureAll(
            "modification",
            state(ride) {
                it.copy(
                    edit = SessionEditUi(sessionId = 7),
                    savedRecord = SavedSessionRecord(7, request, 0L),
                    intervals = IntervalsUi()
                )
            },
            deletable = true
        )
    }
}

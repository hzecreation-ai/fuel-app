package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Capture de BUG-033 (`docs/captures/BUG-033-meteo-fenetre.png`) : « Météo prévue de 10:00 à 12:30 : 18–24 °C,
 * 58 % » sous les champs météo. Prévision simulée, aucun appel réseau. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class WeatherWindowCaptureTest {
    // Pas de MainDispatcherRule : la capture attend une vraie frame sur le looper principal de Robolectric.
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()
    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private lateinit var db: FuelDatabase
    private val profiles = inMemoryProfileRepository()
    private val paris = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), paris)
    private val defaultZone = TimeZone.getDefault()

    private object Forecast : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"

        override suspend fun forecastAt(latitude: Double, longitude: Double, startAt: Instant) = NetworkResult.Success(
            WeatherForecast(21.2, 58.0, startAt, minTemperatureCelsius = 18.0, peakTemperatureCelsius = 24.0)
        )
    }

    private object Here : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(48.86, 2.35)
    }

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
        TimeZone.setDefault(TimeZone.getTimeZone(paris))
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        kotlinx.coroutines.runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(defaultZone)
        viewModels.stopAll()
        if (::db.isInitialized) db.close()
    }

    @Test
    fun `forecast window under the weather fields`() {
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                SessionRepository(db.sessionDao()),
                clock,
                savedState = SavedStateHandle(),
                weatherProvider = Forecast,
                locationProvider = Here
            )
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        composeRule.waitForIdle()
        vm.edit {
            it.copy(
                startTimeText = "10:00",
                durationHoursText = "2",
                durationMinutesText = "30",
                intensityMode = IntensityMode.LEVEL,
                level = IntensityLevel.TEMPO
            )
        }
        vm.fetchWeather()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Météo prévue de 10:00 à 12:30", substring = true).performScrollTo()
        composeRule.waitForIdle()

        val file = File(outDir, "BUG-033-meteo-fenetre.png")
        file.parentFile?.mkdirs()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

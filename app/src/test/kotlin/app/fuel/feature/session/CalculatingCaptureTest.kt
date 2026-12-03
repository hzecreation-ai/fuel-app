package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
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
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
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
 * Captures de BUG-054 (`docs/captures/BUG-054-*.png`) : écran « Nouvelle séance » pendant un calcul qui attend la
 * nouvelle prévision (indicateur à la place de « Calculer », champs grisés). Prévision simulée, aucun appel réseau.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class CalculatingCaptureTest {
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
    private val gate = CompletableDeferred<Unit>()

    /** Première prévision immédiate ; la suivante (départ déplacé) reste en attente : calcul en cours. */
    private inner class PendingWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        var calls = 0

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            if (calls++ > 0) gate.await()
            return NetworkResult.Success(
                WeatherForecast(21.2, 58.0, startAt, minTemperatureCelsius = 18.0, peakTemperatureCelsius = 24.0)
            )
        }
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
        gate.complete(Unit)
        viewModels.stopAll()
        if (::db.isInitialized) db.close()
    }

    @Test
    fun `calculation in progress locks the form`() {
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                SessionRepository(db.sessionDao()),
                clock,
                savedState = SavedStateHandle(),
                weatherProvider = PendingWeather(),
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
        vm.edit { it.copy(startTimeText = "14:00") }
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitForIdle()
        // Indicateur animé : quelques images pour que l'arc soit visible sur la capture.
        composeRule.mainClock.advanceTimeBy(INDICATOR_FRAME_MS)
        capture("BUG-054-calcul-en-cours.png")

        composeRule.onNodeWithText(text(R.string.session_temperature)).performScrollTo()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(INDICATOR_FRAME_MS)
        capture("BUG-054-calcul-en-cours-meteo.png")
    }

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun capture(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

private const val INDICATOR_FRAME_MS = 700L

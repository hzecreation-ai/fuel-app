package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.toPrefill
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.IntervalsSportTypes
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.repository.PlannedWorkoutSource
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures de contrôle du ticket 084-h (`084-h-*.png`) : liste « Choisir une séance Intervals.icu » avec une séance
 * `Swim` et une `OpenWaterSwim`, puis formulaire pré-rempli d'une séance en eau libre (haut et bas, clair et sombre).
 * Données inventées, aucun appel réseau. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SwimmingIntervalsCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()
    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private lateinit var db: FuelDatabase
    private val profiles = inMemoryProfileRepository()
    private val zone = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-12-09T08:00:00Z"), zone)
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 250, weightKg = 70.0)

    private fun swim(id: String, name: String, venue: WaterVenue, start: String, minutes: Int, level: IntensityLevel) =
        PlannedWorkout(
            id = id, name = name, category = "WORKOUT", typeLabel = IntervalsSportTypes.typeOf(venue),
            sport = IntervalsSportTypes.sportOf(IntervalsSportTypes.typeOf(venue)),
            start = LocalDateTime.parse(start), durationMinutes = minutes, intensityFactor = null, level = level,
            ftpWatts = null, plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
            missing = emptySet(), waterVenue = venue
        )

    private val pool =
        swim("83000001", "Natation technique", WaterVenue.POOL, "2026-12-10T12:15:00", 45, IntensityLevel.EASY)
    private val lake =
        swim("83000002", "Traversée du lac", WaterVenue.OPEN_WATER, "2026-12-12T09:00:00", 90, IntensityLevel.TEMPO)
    private val ride = PlannedWorkout(
        id = "83000004", name = "Sortie longue Z2", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.parse("2026-12-11T09:30:00"), durationMinutes = 150, intensityFactor = 0.72,
        level = IntensityLevel.EASY, ftpWatts = 250, plannedWorkJoules = null, distanceKm = null, trainingLoad = null,
        carbsPerHour = null, missing = emptySet()
    )

    private class FixtureSource(private val list: List<PlannedWorkout>) : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)

        override suspend fun week() = NetworkResult.Success(list)
    }

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        runBlocking { profiles.update { profile } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        if (::db.isInitialized) db.close()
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

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun `list with swims`() {
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                SessionRepository(db.sessionDao()),
                clock,
                savedState = SavedStateHandle(),
                upcomingWorkouts = UpcomingWorkoutsRepository(FixtureSource(listOf(pool, ride, lake)))
            )
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        composeRule.onNodeWithText(text(R.string.intervals_pick)).performClick()
        composeRule.waitFor {
            shadowOf(Looper.getMainLooper()).idle()
            vm.upcoming.value.available
        }
        composeRule.waitForIdle()
        save("084-h-liste-natation.png")
    }

    @Test
    fun `prefilled open water form`() {
        val now = clock.instant()
        val form = SessionForm.initial(profile, now, zone).prefilled(lake.toPrefill(profile, zone), profile, now, zone)
        val state = NewSessionUiState(
            profile = profile,
            form = form,
            pristineForm = form,
            weatherAvailable = true,
            intervals = IntervalsUi(available = true, applied = lake)
        )
        val dark = mutableStateOf(false)
        val scroll = ScrollState(0)
        composeRule.setContent {
            FuelTheme(darkTheme = dark.value) {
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
        listOf(false to "clair", true to "sombre").forEach { (isDark, tag) ->
            dark.value = isDark
            composeRule.waitForIdle()
            runBlocking { scroll.scrollTo(0) }
            save("084-h-eau-libre-preremplie-$tag-haut.png")
            runBlocking { scroll.scrollTo(scroll.maxValue) }
            save("084-h-eau-libre-preremplie-$tag-bas.png")
        }
    }
}

package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.settings.IntervalsSettingsContent
import app.fuel.feature.settings.IntervalsSettingsState
import app.fuel.feature.settings.IntervalsStatus
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.MissingField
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
 * Captures du ticket 018 (`docs/captures/018-*.png`) rendues par Robolectric avec les séances de la fixture
 * `network/src/test/resources/intervals/events_week.json` : aucune vraie clé, aucun appel réseau.
 * Ignoré sauf si la variable d'environnement `FUEL_CAPTURES_DIR` est définie (dossier de sortie).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class IntervalsCaptureTest {
    // Pas de MainDispatcherRule : la capture attend une vraie frame sur le looper principal de Robolectric.
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private lateinit var db: FuelDatabase
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    private val week = listOf(
        PlannedWorkout(
            "81000001", "Sweet spot 3x15", "WORKOUT", "Ride", Sport.CYCLING,
            LocalDateTime.parse("2026-11-26T09:30:00"), 90, 0.724, IntensityLevel.EASY, 250, 918_000.0, null, 79, 70,
            emptySet()
        ),
        PlannedWorkout(
            "81000002", "Footing 10 km", "WORKOUT", "Run", Sport.RUNNING,
            LocalDateTime.parse("2026-11-27T07:00:00"), 60, null, IntensityLevel.EASY, null, null, 10.0, 61, null,
            emptySet()
        ),
        PlannedWorkout(
            "81000005", "Natation technique", "WORKOUT", "Swim", null,
            LocalDateTime.parse(
                "2026-11-28T12:15:00"
            ),
            30, null, IntensityLevel.VERY_EASY, null, null, null, null, null,
            setOf(MissingField.SPORT)
        ),
        PlannedWorkout(
            "81000003", "Trail des Crêtes", "RACE_A", "TrailRun", Sport.TRAIL,
            LocalDateTime.parse("2026-11-30T08:00:00"), null, null, null, null, null, 25.0, null, null,
            setOf(MissingField.DURATION, MissingField.INTENSITY)
        )
    )

    private class FixtureSource(private val list: List<PlannedWorkout>) : PlannedWorkoutSource {
        override val connected = MutableStateFlow(true)

        override suspend fun week() = NetworkResult.Success(list)
    }

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        kotlinx.coroutines.runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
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
        // Rendu direct de la vue racine (captureToImage attend une frame que Robolectric ne produit pas ici).
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Test
    fun `settings, list and prefilled form`() {
        composeRule.setContent {
            FuelTheme {
                IntervalsSettingsContent(
                    state = IntervalsSettingsState(
                        connected = true,
                        athleteId = "0",
                        status = IntervalsStatus.Connected
                    ),
                    onSave = { _, _ -> },
                    onTest = {},
                    onDisconnect = {},
                    onBack = {}
                )
            }
        }
        save("018-reglages-intervals.png")
    }

    @Test
    fun `list then prefilled form`() {
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                SessionRepository(db.sessionDao()),
                clock,
                savedState = SavedStateHandle(),
                upcomingWorkouts = UpcomingWorkoutsRepository(FixtureSource(week))
            )
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        // BUG-147 : sans `MainDispatcherRule`, la valeur combinée avec Room n'arrive que si le looper principal tourne ;
        // `waitUntil` seul ne le pompe pas ici : on le fait avancer dans la condition.
        composeRule.onNodeWithText(text(R.string.intervals_pick)).performClick()
        composeRule.waitFor {
            shadowOf(Looper.getMainLooper()).idle()
            vm.upcoming.value.available
        }
        composeRule.waitForIdle()
        save("018-liste-seances.png")

        composeRule.onNodeWithContentDescription("Sweet spot 3x15", substring = true).performScrollTo().performClick()
        composeRule.waitForIdle()
        save("018-seance-preremplie.png")
    }
}

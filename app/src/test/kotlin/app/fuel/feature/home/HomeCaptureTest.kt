package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.session.NewSessionRoute
import app.fuel.feature.session.NewSessionViewModel
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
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
 * Captures du ticket 022 (`docs/captures/022-*.png`), rendues par Robolectric avec des séances inventées : aucune
 * clé, aucun appel réseau. Ignoré sauf si la variable d'environnement `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class HomeCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private lateinit var db: FuelDatabase
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-28T08:07:00Z"), ZoneId.of("Europe/Paris"))

    private fun workout(
        id: String,
        name: String,
        start: String,
        sport: Sport,
        duration: Int?,
        intensityFactor: Double?,
        level: IntensityLevel?,
        category: String = "WORKOUT",
        missing: Set<MissingField> = emptySet()
    ) = PlannedWorkout(
        id, name, category, "Ride", sport, LocalDateTime.parse(start), duration, intensityFactor, level, 250, null,
        null, null, null, missing
    )

    private val longRide = workout(
        "1",
        "Sortie longue Z2",
        "2026-11-29T09:30:00",
        Sport.CYCLING,
        150,
        0.72,
        IntensityLevel.EASY
    )

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        kotlinx.coroutines.runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 230) } }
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

    @Test
    fun `home with upcoming sessions, then direct result`() {
        val items = listOf(
            UpcomingItem(longRide, savedSessionId = null, needsInput = false),
            UpcomingItem(
                workout("2", "Seuil 3 × 12 min", "2026-11-29T18:00:00", Sport.CYCLING, 75, 0.85, IntensityLevel.TEMPO),
                savedSessionId = 7L,
                needsInput = false
            ),
            UpcomingItem(
                workout(
                    "3",
                    "Trail des Monts",
                    "2026-11-30T08:00:00",
                    Sport.TRAIL,
                    250,
                    null,
                    IntensityLevel.TEMPO,
                    category = "RACE_A"
                ),
                savedSessionId = null,
                needsInput = false
            ),
            UpcomingItem(
                workout(
                    "4",
                    "Footing récup",
                    "2026-11-30T17:30:00",
                    Sport.RUNNING,
                    null,
                    null,
                    null,
                    missing = setOf(MissingField.DURATION, MissingField.INTENSITY)
                ),
                savedSessionId = null,
                needsInput = true
            )
        )
        val showResult = mutableStateOf(false)
        val vm = viewModels.track(
            newSessionViewModel(
                profiles,
                SessionRepository(db.sessionDao()),
                clock,
                savedState = SavedStateHandle(),
                intervalsWorkout = longRide
            )
        )
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                if (showResult.value) {
                    NewSessionRoute(vm, onExit = {})
                } else {
                    HomeScreen(
                        upcoming = UpcomingUi(available = true, connected = true, loaded = true, items = items),
                        today = LocalDate.parse("2026-11-28"),
                        clock = clock
                    )
                }
            }
        }
        save("022-accueil-clair.png")

        showResult.value = true
        composeRule.waitFor { vm.state.value.calculation != null }
        save("022-resultat-intervals.png")
    }
}

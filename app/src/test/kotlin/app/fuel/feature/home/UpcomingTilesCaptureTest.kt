package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.engine.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.testing.TestClocks
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 026 (`docs/captures/026-*.png`, non versionnées) : bandeau de l'accueil (clair) et semaine
 * (sombre), séances inventées, aucun appel réseau. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class UpcomingTilesCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val today = LocalDate.parse("2026-11-28")

    // Ticket 100 : horloge de l'accueil, midi du jour affiché.
    private val clock = TestClocks.noonOf(today)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun item(
        id: String,
        name: String,
        start: String,
        sport: Sport,
        minutes: Int,
        segments: List<WorkoutSegment>,
        saved: Long? = null
    ) = UpcomingItem(
        PlannedWorkout(
            id, name, "WORKOUT", null, sport, LocalDateTime.parse(start), minutes, null, null, null, null, null,
            null, null, emptySet(), segments
        ),
        savedSessionId = saved,
        needsInput = false
    )

    private fun s(minutes: Int, start: Double?, end: Double? = start) = WorkoutSegment(minutes * 60.0, start, end)

    private val sweetSpot = listOf(s(10, 50.0, 75.0)) +
        List(3) { listOf(s(15, 90.0), s(5, 55.0)) }.flatten() + listOf(s(10, 70.0, 45.0))
    private val vo2 = listOf(s(15, 55.0, 80.0)) + List(5) { listOf(s(3, 118.0), s(3, 50.0)) }.flatten() +
        listOf(s(15, 60.0))
    private val endurance = listOf(s(20, 60.0), s(40, 70.0), s(2, 125.0), s(40, 70.0), s(2, 125.0), s(20, 60.0))

    private val items = listOf(
        item("1", "Sweet spot 3 × 15", "2026-11-28T18:00:00", Sport.CYCLING, 90, sweetSpot),
        item("2", "VO2 5 × 3 min", "2026-11-29T07:00:00", Sport.RUNNING, 60, vo2, saved = 4L),
        item("3", "Sortie longue", "2026-11-30T09:00:00", Sport.CYCLING, 124, endurance),
        item("4", "Trail des Crêtes", "2026-12-01T08:00:00", Sport.TRAIL, 180, emptyList()),
        item("5", "Footing", "2026-12-03T12:15:00", Sport.RUNNING, 45, listOf(s(45, 68.0)))
    )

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
    fun `strip on home (light) and week (dark)`() {
        val ui = UpcomingUi(available = true, connected = true, loaded = true, items = items)
        val week = androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            if (week.value) {
                FuelTheme(darkTheme = true) { UpcomingDaysHost(ui, today, onOpen = {}) }
            } else {
                FuelTheme(darkTheme = false) { HomeScreen(upcoming = ui, today = today, clock = clock) }
            }
        }
        save("026-bandeau.png")
        week.value = true
        save("026-semaine.png")
    }
}

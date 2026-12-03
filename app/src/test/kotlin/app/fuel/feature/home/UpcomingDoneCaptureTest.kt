package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.engine.Sport
import app.fuel.feature.session.IntervalsListContent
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
 * Captures du ticket 045 (`docs/captures/045-*.png`, non versionnées) : pastilles « Terminée » et « Enregistrée » sur
 * l'accueil (clair, sombre), « Tout voir » et la liste de Nouvelle séance. Séances inventées, aucun appel réseau.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class UpcomingDoneCaptureTest {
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
        saved: Long? = null,
        done: Boolean = false
    ) = UpcomingItem(
        PlannedWorkout(
            id, name, "WORKOUT", null, sport, LocalDateTime.parse(start), minutes, null, null, null, null, null,
            null, null, emptySet(), segments
        ),
        savedSessionId = saved,
        needsInput = false,
        done = done
    )

    private fun s(minutes: Int, start: Double?, end: Double? = start) = WorkoutSegment(minutes * 60.0, start, end)

    private val items = listOf(
        item("1", "Footing matinal", "2026-11-28T07:00:00", Sport.RUNNING, 45, listOf(s(45, 68.0)), 3L, done = true),
        item(
            "2",
            "Sweet spot 3 × 15",
            "2026-11-28T18:00:00",
            Sport.CYCLING,
            90,
            listOf(s(10, 50.0, 75.0)) + List(3) { listOf(s(15, 90.0), s(5, 55.0)) }.flatten(),
            saved = 4L
        ),
        item("3", "Sortie longue", "2026-11-29T09:00:00", Sport.CYCLING, 180, listOf(s(180, 68.0))),
        item("4", "Footing", "2026-12-01T12:15:00", Sport.RUNNING, 45, listOf(s(45, 68.0)))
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
    fun `done and saved badges on home, week and new session list`() {
        val ui = UpcomingUi(available = true, connected = true, loaded = true, items = items)
        val screen = mutableIntStateOf(0)
        composeRule.setContent {
            when (screen.intValue) {
                0 -> FuelTheme(darkTheme = false) { HomeScreen(upcoming = ui, today = today, clock = clock) }

                1 -> FuelTheme(darkTheme = true) { HomeScreen(upcoming = ui, today = today, clock = clock) }

                2 -> FuelTheme(darkTheme = false) { UpcomingDaysHost(ui, today, onOpen = {}) }

                else -> FuelTheme(darkTheme = true) {
                    IntervalsListContent(ui, today, onPick = {}, onRetry = {}, onConnect = {}, onBack = {})
                }
            }
        }
        save("045-accueil-clair.png")
        screen.intValue = 1
        save("045-accueil-sombre.png")
        screen.intValue = 2
        save("045-tout-voir-clair.png")
        screen.intValue = 3
        save("045-nouvelle-seance-sombre.png")
    }
}

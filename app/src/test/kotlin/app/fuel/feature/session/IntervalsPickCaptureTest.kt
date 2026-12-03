package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.domain.needsInput
import app.fuel.engine.Sport
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingUi
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.repository.UpcomingError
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
 * Captures du ticket 036 (`docs/captures/036-*.png`) : liste « Choisir une séance Intervals.icu » présentée comme sur
 * l'accueil (clair et sombre), et ses états hors ligne et non connecté. Séances inventées, aucun appel réseau.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class IntervalsPickCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val today = LocalDate.parse("2026-11-28")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun s(minutes: Int, start: Double?, end: Double? = start) = WorkoutSegment(minutes * 60.0, start, end)

    private fun item(
        id: String,
        name: String,
        start: String,
        sport: Sport?,
        minutes: Int?,
        segments: List<WorkoutSegment>,
        saved: Long? = null,
        category: String = "WORKOUT",
        missing: Set<MissingField> = emptySet()
    ) = UpcomingItem(
        PlannedWorkout(
            id, name, category, null, sport, LocalDateTime.parse(start), minutes, null, null, null, null, null,
            null, null, missing, segments
        ),
        savedSessionId = saved,
        needsInput = missing.isNotEmpty()
    )

    private val sweetSpot = listOf(s(10, 50.0, 75.0)) +
        List(3) { listOf(s(15, 90.0), s(5, 55.0)) }.flatten() + listOf(s(10, 70.0, 45.0))
    private val vo2 = listOf(s(15, 55.0, 80.0)) + List(5) { listOf(s(3, 118.0), s(3, 50.0)) }.flatten() +
        listOf(s(15, 60.0))

    private val items = listOf(
        item("1", "Sweet spot 3 × 15", "2026-11-28T18:00:00", Sport.CYCLING, 90, sweetSpot, saved = 4L),
        item("2", "VO2 5 × 3 min", "2026-11-29T07:00:00", Sport.RUNNING, 60, vo2),
        item("3", "Sortie longue", "2026-11-29T14:00:00", Sport.CYCLING, 180, listOf(s(180, 68.0))),
        item(
            "4",
            "Trail des Crêtes",
            "2026-12-01T08:00:00",
            Sport.TRAIL,
            null,
            emptyList(),
            category = "RACE_A",
            missing = setOf(MissingField.DURATION, MissingField.INTENSITY)
        ),
        item("5", "Footing", "2026-12-03T12:15:00", Sport.RUNNING, 45, listOf(s(45, 68.0)))
    )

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

    @Test
    fun `list light and dark, offline and not connected`() {
        val loaded = UpcomingUi(available = true, connected = true, loaded = true, items = items)
        val screen = mutableStateOf(loaded to false)
        composeRule.setContent {
            val (ui, dark) = screen.value
            FuelTheme(darkTheme = dark) {
                IntervalsListContent(ui, today, onPick = {}, onRetry = {}, onConnect = {}, onBack = {})
            }
        }
        save("036-liste-clair.png")
        screen.value = loaded to true
        save("036-liste-sombre.png")
        screen.value = UpcomingUi(available = true, connected = true, error = UpcomingError.OFFLINE) to false
        save("036-hors-ligne-clair.png")
        screen.value = UpcomingUi(available = true) to true
        save("036-non-connecte-sombre.png")
    }
}

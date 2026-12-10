package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.model.UserProfile
import app.fuel.domain.needsInput
import app.fuel.engine.Sport
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingUi
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.repository.UpcomingError
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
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
 * Captures du ticket 076 (`docs/captures/076-*.png`) : liste « Choisir une séance Intervals.icu » (clair, sombre,
 * police 200 %), états vide, clé refusée et chargement, et ligne de choix du formulaire (seule et avec la séance
 * appliquée). Séances inventées, aucun appel réseau. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp-xxhdpi")
class IntervalsPickJCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val today = LocalDate.parse("2026-12-02")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun s(minutes: Int, start: Double?, end: Double? = start) = WorkoutSegment(minutes * 60.0, start, end)

    private fun workout(
        id: String,
        name: String,
        start: String,
        sport: Sport?,
        minutes: Int?,
        segments: List<WorkoutSegment> = emptyList(),
        category: String = "WORKOUT",
        missing: Set<MissingField> = emptySet()
    ) = PlannedWorkout(
        id, name, category, null, sport, LocalDateTime.parse(start), minutes, null, null, null, null, null,
        null, null, missing, segments
    )

    private fun item(workout: PlannedWorkout, saved: Long? = null, done: Boolean = false) = UpcomingItem(
        workout,
        savedSessionId = saved,
        needsInput = workout.missing.isNotEmpty(),
        done = done
    )

    private val sweetSpot = listOf(s(10, 50.0, 75.0)) +
        List(3) { listOf(s(15, 90.0), s(5, 55.0)) }.flatten() + listOf(s(10, 70.0, 45.0))

    private val items = listOf(
        item(workout("1", "Sweet spot 3 × 15", "2026-12-02T18:00:00", Sport.CYCLING, 90, sweetSpot), saved = 4L),
        // BUG-127 : reçue avant la séance de 07:00 du même jour, rangée après (heure inconnue).
        item(workout("2", "Rando de minuit", "2026-12-03T00:00:00", Sport.TRAIL, 120)),
        item(workout("3", "VO2 5 × 3 min", "2026-12-03T07:00:00", Sport.RUNNING, 60, listOf(s(60, 95.0)))),
        item(
            workout(
                "4",
                "Trail des Crêtes",
                "2026-12-05T08:00:00",
                Sport.TRAIL,
                null,
                category = "RACE_A",
                missing = setOf(MissingField.DURATION, MissingField.INTENSITY)
            )
        ),
        item(workout("5", "Footing", "2026-12-07T12:15:00", Sport.RUNNING, 45, listOf(s(45, 68.0))))
    )

    private val applied = workout("6", "Sweet spot 3 × 15", "2026-12-04T09:30:00", Sport.CYCLING, 90, sweetSpot)
        .copy(ftpWatts = 250, carbsPerHour = 70, missing = setOf(MissingField.INTENSITY))

    private data class Shot(val dark: Boolean, val scale: Float, val content: @Composable () -> Unit)

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Composable
    private fun ListScreen(ui: UpcomingUi) =
        IntervalsListContent(ui, today, onPick = {}, onRetry = {}, onConnect = {}, onBack = {})

    @Composable
    private fun Form(intervals: IntervalsUi) {
        Column(
            Modifier
                .fillMaxSize()
                .background(LocalFuelPalette.current.background)
                .padding(FuelDimens.screenMargin)
        ) {
            IntervalsFormSection(intervals, UserProfile(), IntervalsActions())
        }
    }

    @Test
    fun `list, states and form row`() {
        val loaded = UpcomingUi(available = true, connected = true, loaded = true, items = items)
        val shot = mutableStateOf(Shot(false, 1f) { ListScreen(loaded) })
        composeRule.setContent {
            val current = shot.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, current.scale)) {
                FuelTheme(darkTheme = current.dark) { current.content() }
            }
        }
        fun take(name: String, dark: Boolean, scale: Float = 1f, content: @Composable () -> Unit) {
            shot.value = Shot(dark, scale, content)
            save(name)
        }
        take("076-liste-clair.png", dark = false) { ListScreen(loaded) }
        take("076-liste-sombre.png", dark = true) { ListScreen(loaded) }
        take("076-liste-200.png", dark = false, scale = 2f) { ListScreen(loaded) }
        val empty = UpcomingUi(available = true, connected = true, loaded = true)
        take("076-vide-clair.png", dark = false) { ListScreen(empty) }
        take("076-vide-sombre.png", dark = true) { ListScreen(empty) }
        val refused = UpcomingUi(available = true, connected = true, error = UpcomingError.UNAUTHORIZED)
        take("076-erreur-cle-clair.png", dark = false) { ListScreen(refused) }
        take("076-erreur-cle-sombre.png", dark = true) { ListScreen(refused) }
        val loading = UpcomingUi(available = true, connected = true)
        take("076-chargement-clair.png", dark = false) { ListScreen(loading) }
        take("076-chargement-sombre.png", dark = true) { ListScreen(loading) }
        take("076-formulaire-clair.png", dark = false) { Form(IntervalsUi(available = true)) }
        take("076-formulaire-applique-clair.png", dark = false) {
            Form(IntervalsUi(available = true, applied = applied))
        }
        take("076-formulaire-applique-sombre.png", dark = true) {
            Form(IntervalsUi(available = true, applied = applied))
        }
        take("076-formulaire-applique-200.png", dark = false, scale = 2f) {
            Form(IntervalsUi(available = true, applied = applied))
        }
    }
}

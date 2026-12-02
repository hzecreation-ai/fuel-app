package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures de BUG-137 et BUG-139 (`docs/captures/BUG-137-139-<étape>-<rendu>.png`) : accueil avec une séance
 * enregistrée depuis Intervals.icu (« À composer », avec étapes), une séance prête (bouton « Démarrer » de ligne) et
 * une séance Intervals.icu non enregistrée, en clair, en sombre et police à 200 %, 360 dp. `FUEL_CAPTURES_STAGE=avant`
 * sur le code d'avant. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1800dp-xxhdpi")
class HomeWeekRowsFixCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val stage: String = System.getenv("FUEL_CAPTURES_STAGE") ?: "apres"
    private val zone = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.of(2026, 12, 2)
    private val clock = Clock.fixed(today.atTime(6, 0).atZone(zone).toInstant(), zone)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun ms(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()

    private val gel = ProductSnapshot("Gel citron", ProductType.GEL, carbsG = 25.0)

    private val strides = listOf(
        WorkoutSegment(900.0, 55.0, 70.0),
        WorkoutSegment(1800.0, 68.0, 68.0),
        WorkoutSegment(20.0, 130.0, 130.0),
        WorkoutSegment(60.0, 50.0, 50.0),
        WorkoutSegment(20.0, 130.0, 130.0),
        WorkoutSegment(60.0, 50.0, 50.0),
        WorkoutSegment(400.0, 55.0, 55.0)
    )

    private val tempo = listOf(
        WorkoutSegment(900.0, 60.0, 60.0),
        WorkoutSegment(1200.0, 90.0, 90.0),
        WorkoutSegment(600.0, 55.0, 55.0)
    )

    private fun session(id: Long, at: LocalDateTime, name: String?, ready: Boolean) = plannedFixture(id).let {
        it.copy(
            session = it.session.copy(
                plannedStartAt = ms(at),
                sport = if (name == null) Sport.RUNNING else Sport.CYCLING,
                durationMin = 55,
                origin = if (name != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
                originExternalId = name?.let { "e$id" },
                originName = name
            ),
            hasPlan = ready,
            hasSchedule = ready,
            plan = if (ready) listOf(PlanPreviewItem("p1", gel, 2.0)) else emptyList()
        )
    }

    private val planned = listOf(
        session(1, today.atTime(18, 0), null, ready = false),
        session(2, today.plusDays(1).atTime(9, 0), "Endurance + Strides 55min", ready = false),
        session(3, today.plusDays(2).atTime(7, 30), "Tempo 20 min", ready = true)
    )

    private fun event(id: String, saved: Long?, name: String, at: LocalDateTime, steps: List<WorkoutSegment>) =
        UpcomingItem(
            PlannedWorkout(
                id, name, "WORKOUT", null, Sport.CYCLING, at, 55, null, null, null, null, null, null, null,
                emptySet(), segments = steps
            ),
            savedSessionId = saved,
            needsInput = false
        )

    private val upcoming = UpcomingUi(
        available = true,
        connected = true,
        loaded = true,
        items = listOf(
            event("e2", 2, "Endurance + Strides 55min", today.plusDays(1).atTime(9, 0), strides),
            event("e3", 3, "Tempo 20 min", today.plusDays(2).atTime(7, 30), tempo),
            event("e4", null, "Seuil 3 × 8 min", today.plusDays(3).atTime(18, 0), tempo)
        )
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
    fun `home rows in light, dark and 200 percent font`() {
        val dark = mutableStateOf(false)
        val scale = mutableStateOf(1f)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.value)) {
                FuelTheme(darkTheme = dark.value) {
                    Surface {
                        HomeScreen(planned = planned, upcoming = upcoming, today = today, clock = clock)
                    }
                }
            }
        }
        save("BUG-137-139-$stage-clair.png")
        dark.value = true
        save("BUG-137-139-$stage-sombre.png")
        dark.value = false
        scale.value = 2f
        save("BUG-137-139-$stage-200.png")
    }
}

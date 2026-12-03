package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.repository.UpcomingError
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
 * Captures du ticket 064 (`docs/captures/064-<étape>-<état>-<rendu>.png`) : accueil complet (semaine chargée, vide,
 * hors ligne) et « Tout voir », en clair, en sombre et police à 200 %, 360 dp de large (fenêtre haute pour tout
 * montrer). [STAGE] vaut `apres` par défaut ; `FUEL_CAPTURES_STAGE=avant` sur le code d'avant le ticket. Données
 * inventées, horloge fixe. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2200dp-xxhdpi")
class HomeWeekCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val stage: String = System.getenv("FUEL_CAPTURES_STAGE") ?: "apres"
    private val zone = ZoneId.systemDefault()

    /** Mercredi 2 décembre 2026, 07:30. */
    private val now = LocalDateTime.parse("2026-12-02T07:30:00")
    private val clock = Clock.fixed(now.atZone(zone).toInstant(), zone)
    private val today: LocalDate = now.toLocalDate()

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun session(id: Long, start: String, sport: Sport, minutes: Int, name: String? = null) = SessionEntity(
        id = id,
        sport = sport,
        plannedStartAt = LocalDateTime.parse(start).atZone(zone).toInstant().toEpochMilli(),
        durationMin = minutes,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = SessionStatus.PLANNED,
        origin = if (name != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
        originExternalId = name?.let { "x$id" },
        originName = name,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 75.0,
        targetCarbsTotalG = 188.0,
        targetWaterMlph = 600.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    private val planned = listOf(
        PlannedSession(
            session(1, "2026-12-02T18:00:00", Sport.CYCLING, 90, "Sortie tempo"),
            hasPlan = true,
            hasSchedule = true,
            intakeCount = 4
        ),
        PlannedSession(session(2, "2026-12-04T12:15:00", Sport.RUNNING, 75), hasPlan = false),
        PlannedSession(session(3, "2026-12-05T09:00:00", Sport.CYCLING, 180), hasPlan = true)
    )

    private fun workout(
        id: String,
        name: String,
        start: String,
        sport: Sport,
        minutes: Int,
        category: String = "WORKOUT",
        defaulted: Boolean = false,
        segments: List<WorkoutSegment> = emptyList()
    ) = PlannedWorkout(
        id, name, category, null, sport, LocalDateTime.parse(start), minutes, null, null, null, null, null, null, null,
        emptySet(), segments = segments, startTimeDefaulted = defaulted
    )

    private val steps = listOf(
        WorkoutSegment(900.0, 60.0, 60.0),
        WorkoutSegment(600.0, 95.0, 95.0),
        WorkoutSegment(300.0, 60.0, 60.0),
        WorkoutSegment(600.0, 100.0, 100.0),
        WorkoutSegment(600.0, 55.0, 55.0)
    )

    private val items = listOf(
        UpcomingItem(
            workout("a", "Seuil 2 × 10 min", "2026-12-03T18:30:00", Sport.CYCLING, 60, segments = steps),
            savedSessionId = null,
            needsInput = false
        ),
        UpcomingItem(
            workout(
                "b",
                "Sortie longue des cols du Galibier et du Télégraphe",
                "2026-12-05T09:00:00",
                Sport.CYCLING,
                300,
                defaulted = true
            ),
            savedSessionId = null,
            needsInput = true
        ),
        UpcomingItem(
            workout("c", "Trail des crêtes", "2026-12-06T09:00:00", Sport.TRAIL, 180, category = "RACE_B"),
            savedSessionId = null,
            needsInput = false
        ),
        UpcomingItem(
            workout("d", "Footing", "2026-12-02T06:30:00", Sport.RUNNING, 45),
            savedSessionId = 9,
            needsInput = false,
            done = true
        )
    )

    private val templates = listOf(
        PlanTemplateWithItems(PlanTemplateEntity(1, "Gels du dimanche", Sport.CYCLING, 180, 0), emptyList())
    )

    private val loaded =
        UpcomingUi(available = true, connected = true, loaded = true, items = items, lastUpdateMillis = clock.millis())

    /** États capturés : nom de fichier → contenu. */
    private val states: List<Pair<String, @Composable () -> Unit>> = listOf(
        "semaine" to { Home(planned, loaded, templates) },
        "vide" to { Home(emptyList(), UpcomingUi(available = true, connected = true, loaded = true)) },
        "hors-ligne" to { Home(planned, loaded.copy(error = UpcomingError.OFFLINE)) },
        "tout-voir" to { UpcomingDaysHost(loaded, today, onOpen = {}) }
    )

    @Composable
    private fun Home(
        planned: List<PlannedSession>,
        upcoming: UpcomingUi,
        templates: List<PlanTemplateWithItems> = emptyList()
    ) {
        HomeScreen(
            planned = planned,
            upcoming = upcoming,
            templates = templates,
            today = today,
            clock = clock,
            onNewSession = {},
            onStartSession = {}
        )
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
    fun `home week in light, dark and 200 percent font`() {
        val dark = mutableStateOf(false)
        val scale = mutableStateOf(1f)
        val index = mutableStateOf(0)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale.value)) {
                FuelTheme(darkTheme = dark.value) {
                    Surface { states[index.value].second() }
                }
            }
        }
        states.forEachIndexed { i, (name, _) ->
            index.value = i
            dark.value = false
            scale.value = 1f
            save("064-$stage-$name-clair.png")
            dark.value = true
            save("064-$stage-$name-sombre.png")
            dark.value = false
            scale.value = 2f
            save("064-$stage-$name-200.png")
        }
    }
}

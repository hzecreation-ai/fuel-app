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
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Clock
import java.time.Instant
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
 * Captures du ticket 063 (`docs/captures/063-apres-*.png`) : haut de l'accueil J (titre en phrase, bloc héros) pour
 * une séance prête, ravito à faire, horaires à faire, séance Intervals.icu non enregistrée, séance en cours, aucune
 * séance ; en clair, en sombre et police à 200 %, sur 360 × 780 dp. Données inventées, horloge fixe.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class HomeHeroCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val zone = ZoneId.systemDefault()

    /** Mardi 1er décembre 2026, 11:18. */
    private val now = LocalDateTime.parse("2026-12-01T11:18:00")
    private val clock = Clock.fixed(now.atZone(zone).toInstant(), zone)
    private val today: LocalDate = now.toLocalDate()

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun session(status: SessionStatus = SessionStatus.PLANNED) = SessionEntity(
        id = 1,
        sport = Sport.CYCLING,
        plannedStartAt = LocalDateTime.parse("2026-12-02T08:30:00").atZone(zone).toInstant().toEpochMilli(),
        durationMin = 150,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = status,
        origin = SessionOrigin.INTERVALS,
        originExternalId = "9",
        originName = "Sortie longue des cols",
        startedAt = if (status == SessionStatus.RUNNING) clock.millis() - 72 * 60_000L else null,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 75.0,
        targetCarbsTotalG = 188.0,
        targetWaterMlph = 600.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    private val intervals = UpcomingItem(
        PlannedWorkout(
            "e1", "Seuil 3 × 10 min", "WORKOUT", null, Sport.RUNNING, LocalDateTime.parse("2026-12-01T18:00:00"),
            60, null, null, null, null, null, null, null, emptySet()
        ),
        savedSessionId = null,
        needsInput = false
    )

    /** États capturés : nom de fichier → contenu de l'accueil. */
    private val states: List<Pair<String, @Composable () -> Unit>> = listOf(
        "prete" to { Home(listOf(PlannedSession(session(), true, hasSchedule = true, intakeCount = 6))) },
        "ravito" to { Home(listOf(PlannedSession(session(), hasPlan = false))) },
        "horaires" to { Home(listOf(PlannedSession(session(), hasPlan = true))) },
        "intervals" to {
            Home(upcoming = UpcomingUi(available = true, connected = true, loaded = true, items = listOf(intervals)))
        },
        "en-cours" to { Home(active = session(SessionStatus.RUNNING)) },
        "vide" to { Home() }
    )

    @Composable
    private fun Home(
        planned: List<PlannedSession> = emptyList(),
        upcoming: UpcomingUi = UpcomingUi(),
        active: SessionEntity? = null
    ) {
        HomeScreen(
            planned = planned,
            upcoming = upcoming,
            active = active,
            today = today,
            clock = clock,
            onNewSession = {}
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
    fun `home top in light, dark and 200 percent font`() {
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
            save("063-apres-$name-clair.png")
            dark.value = true
            save("063-apres-$name-sombre.png")
            dark.value = false
            scale.value = 2f
            save("063-apres-$name-200.png")
        }
    }
}

package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.live.LiveScreenActions
import app.fuel.feature.live.LiveSessionContent
import app.fuel.feature.live.LiveSessionUi
import app.fuel.testing.LiveFixtures
import app.fuel.testing.TestClocks
import app.fuel.ui.theme.FuelTheme
import java.io.File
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
 * Captures du ticket 040 (`docs/captures/040-*.png`) : « Séances prévues » avec l'icône « lecture » sur les séances
 * avec un plan (l'une venue d'Intervals.icu, logo dans la ligne d'information, l'autre créée à la main) et sans
 * icône sur la séance sans plan ; clair, sombre et 360 dp ; puis l'écran Séance en cours en mode « prête » ouvert par
 * ▶. Données inventées. Ignoré sans `FUEL_CAPTURES_DIR`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h1100dp-xxhdpi")
class HomeStartCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val today = LocalDate.parse("2026-11-30")

    // Ticket 100 : horloge de l'accueil, midi du jour affiché.
    private val clock = TestClocks.noonOf(today)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun session(id: Long, start: String, minutes: Int, sport: Sport, origin: SessionOrigin, name: String?) =
        SessionEntity(
            id = id,
            sport = sport,
            plannedStartAt = LocalDateTime.parse(start).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            durationMin = minutes,
            intensityMode = IntensityMode.LEVEL,
            intensityLevel = IntensityLevel.TEMPO,
            status = SessionStatus.PLANNED,
            origin = origin,
            originExternalId = if (origin == SessionOrigin.INTERVALS) "9" else null,
            originName = name,
            inputsJson = "{}",
            engineVersion = 1,
            paramsJson = "{}",
            targetCarbsGph = 80.0,
            targetCarbsTotalG = 320.0,
            targetWaterMlph = 600.0,
            targetSodiumMgph = 600.0,
            calcDetailsJson = "{}"
        )

    private fun product(name: String, type: ProductType, icon: String?, accent: String?, volumeMl: Double? = null) =
        ProductSnapshot(name, type, carbsG = 25.0, volumeMl = volumeMl, iconName = icon, accentName = accent)

    private val planned = listOf(
        PlannedSession(
            session(1, "2026-11-30T17:30:00", 180, Sport.CYCLING, SessionOrigin.INTERVALS, "Sortie longue des cols"),
            hasPlan = true,
            hasSchedule = true,
            plan = listOf(
                PlanPreviewItem("p1", product("Gel citron", ProductType.GEL, "GEL", null), 4.0),
                PlanPreviewItem("p2", product("Boisson iso", ProductType.DRINK, "BOTTLE", "SLATE", 500.0), 2.0),
                PlanPreviewItem("p3", product("Pastille sel", ProductType.SALT_TABLET, "TABLET", "SLATE"), 2.0)
            )
        ),
        PlannedSession(
            session(2, "2026-12-01T07:00:00", 75, Sport.RUNNING, SessionOrigin.MANUAL, null),
            hasPlan = true,
            hasSchedule = true,
            plan = listOf(PlanPreviewItem("p1", product("Gel citron", ProductType.GEL, "GEL", null), 2.0))
        ),
        PlannedSession(
            session(3, "2026-12-02T12:15:00", 90, Sport.TRAIL, SessionOrigin.MANUAL, null),
            hasPlan = false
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
    fun `planned sessions with the play icon in light and dark themes`() {
        val dark = mutableStateOf(false)
        composeRule.setContent {
            FuelTheme(darkTheme = dark.value) {
                Surface { HomeScreen(planned = planned, today = today, clock = clock) }
            }
        }
        save("040-accueil-lecture-clair.png")

        dark.value = true
        save("040-accueil-lecture-sombre.png")
    }

    @Test
    @Config(qualifiers = "w360dp-h1100dp-xxhdpi")
    fun `planned sessions with the play icon on a 360 dp screen`() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                Surface { HomeScreen(planned = planned, today = today, clock = clock) }
            }
        }
        save("040-accueil-lecture-360dp.png")
    }

    /** Écran Séance en cours en mode « prête », ouvert par ▶ (décision du porteur du 30/11). */
    @Test
    @Config(qualifiers = "w360dp-h1000dp-xxhdpi")
    fun `ready screen opened by the play icon`() {
        val gel = ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0)
        val ui = LiveSessionUi(
            loading = false,
            session = LiveFixtures.session(status = SessionStatus.PLANNED, startedAt = null, durationMin = 180)
                .copy(originName = "Sortie longue des cols", targetCarbsGph = 80.0, targetSodiumMgph = 350.0),
            intakes = (1L..8L).map {
                LiveFixtures.intake(it, 20 * it.toInt(), label = "Gel 25 g").copy(sessionItemId = 1)
            },
            products = mapOf(1L to gel)
        )
        val now = LocalDateTime.parse("2026-11-30T17:25:00").atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        composeRule.setContent {
            FuelTheme(darkTheme = false) { LiveSessionContent(ui, now, LiveScreenActions()) }
        }
        save("040-ecran-pret.png")
    }
}

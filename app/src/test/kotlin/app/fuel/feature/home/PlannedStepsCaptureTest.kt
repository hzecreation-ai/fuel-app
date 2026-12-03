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
 * Captures du ticket 047 (`docs/captures/047-*.png`) : trois cartes « Séances prévues » (sans plan, plan sans
 * horaires, complète avec ▶), boutons « Ravito » et « Horaires » avec leur état ; clair, sombre, 360 dp et 360 dp à
 * 200 % de police. Données inventées. Ignoré sans `FUEL_CAPTURES_DIR`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp-xxhdpi")
class PlannedStepsCaptureTest {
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
    fun `step buttons in light and dark themes`() {
        val dark = mutableStateOf(false)
        composeRule.setContent {
            FuelTheme(darkTheme = dark.value) {
                Surface { HomeScreen(planned = planned, today = today, onStartSession = {}, clock = clock) }
            }
        }
        save("047-carte-etapes-clair.png")

        dark.value = true
        save("047-carte-etapes-sombre.png")
    }

    @Test
    @Config(qualifiers = "w360dp-h1300dp-xxhdpi")
    fun `step buttons on a 360 dp screen`() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                Surface { HomeScreen(planned = planned, today = today, onStartSession = {}, clock = clock) }
            }
        }
        save("047-carte-etapes-360dp.png")
    }

    /** BUG-076 / BUG-077 : police à 200 %, 360 dp : icône au-dessus du libellé, actions l'une sous l'autre. */
    @Test
    @Config(qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
    fun `step buttons on a 360 dp screen at 200 percent font size`() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                Surface { HomeScreen(planned = planned, today = today, onStartSession = {}, clock = clock) }
            }
        }
        save("047-carte-etapes-360dp-police-200.png")
    }
}

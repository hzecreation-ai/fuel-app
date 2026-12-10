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
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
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
 * Captures du ticket 031 (`docs/captures/031-accueil-*.png`) : accueil réaliste en clair et en sombre, 2 séances
 * Intervals.icu en vignettes, 2 séances prévues (l'une avec un plan de 6 produits, l'autre sans plan),
 * « Nouvelle séance ».
 * Données inventées, aucun appel réseau. L'écran réel est posé dans une `Surface` (barre du bas) : idem ici.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h1400dp-xxhdpi")
class HomeRedesignCaptureTest {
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

    private fun s(minutes: Int, start: Double?, end: Double? = start) = WorkoutSegment(minutes * 60.0, start, end)

    private fun tile(
        id: String,
        name: String,
        start: String,
        sport: Sport,
        minutes: Int,
        segments: List<WorkoutSegment>
    ) = UpcomingItem(
        PlannedWorkout(
            id, name, "WORKOUT", null, sport, LocalDateTime.parse(start), minutes, null, null, null, null, null,
            null, null, emptySet(), segments
        ),
        savedSessionId = null,
        needsInput = false
    )

    private val upcoming = UpcomingUi(
        available = true,
        connected = true,
        loaded = true,
        items = listOf(
            tile(
                "1",
                "Sweet spot 3 × 15",
                "2026-11-28T18:00:00",
                Sport.CYCLING,
                90,
                listOf(s(10, 50.0, 75.0)) + List(3) { listOf(s(15, 90.0), s(5, 55.0)) }.flatten() + listOf(s(10, 60.0))
            ),
            tile(
                "2",
                "VO2 5 × 3 min",
                "2026-11-29T07:00:00",
                Sport.RUNNING,
                60,
                listOf(s(15, 55.0, 80.0)) + List(5) { listOf(s(3, 118.0), s(3, 50.0)) }.flatten() + listOf(s(15, 60.0))
            )
        )
    )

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

    private val plan = listOf(
        PlanPreviewItem("p1", product("Gel citron", ProductType.GEL, "GEL", null), 3.0),
        PlanPreviewItem("p2", product("Gel caféine", ProductType.GEL, "CAFFEINE", "RED"), 1.0),
        PlanPreviewItem("p3", product("Boisson iso", ProductType.DRINK, "BOTTLE", "SLATE", volumeMl = 500.0), 3.0),
        PlanPreviewItem("p4", product("Barre amande", ProductType.BAR, "BAR", "OCHRE"), 2.0),
        PlanPreviewItem("p5", product("Pastille sel", ProductType.SALT_TABLET, "TABLET", "SLATE"), 2.0),
        PlanPreviewItem("p6", product("Banane", ProductType.FOOD, "BANANA", "OCHRE"), 1.0)
    )

    private val planned = listOf(
        PlannedSession(
            session(1, "2026-11-30T08:00:00", 240, Sport.CYCLING, SessionOrigin.INTERVALS, "Sortie longue des cols"),
            hasPlan = true,
            plan = plan
        ),
        PlannedSession(
            session(2, "2026-12-02T12:15:00", 75, Sport.RUNNING, SessionOrigin.MANUAL, null),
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
    fun `realistic home in light and dark themes`() {
        val dark = mutableStateOf(false)
        composeRule.setContent {
            FuelTheme(darkTheme = dark.value) {
                Surface {
                    HomeScreen(planned = planned, upcoming = upcoming, today = today, clock = clock)
                }
            }
        }
        save("031-accueil-clair.png")

        dark.value = true
        save("031-accueil-sombre.png")
    }

    /** BUG-035 : écran étroit (360 dp), la pastille « +N » reste sur la ligne des icônes. */
    @Test
    @Config(qualifiers = "w360dp-h1400dp-xxhdpi")
    fun `realistic home on a 360 dp screen`() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                Surface {
                    HomeScreen(planned = planned, upcoming = upcoming, today = today, clock = clock)
                }
            }
        }
        save("031-accueil-360dp.png")
    }

    /** Ticket 043 : badge « ×1 » sous « Gel caféine » (« Banane », 6ᵉ produit, est dans « +1 »), clair et sombre. */
    @Test
    fun `043 quantity x1 always shown`() {
        val dark = mutableStateOf(false)
        composeRule.setContent {
            FuelTheme(darkTheme = dark.value) {
                Surface {
                    HomeScreen(planned = planned, upcoming = upcoming, today = today, clock = clock)
                }
            }
        }
        save("043-accueil-clair.png")

        dark.value = true
        save("043-accueil-sombre.png")
    }

    /** Ticket 043 (CA2) : à 360 dp, badges « ×1 » compris, la rangée et « +N » restent sur une ligne. */
    @Test
    @Config(qualifiers = "w360dp-h1400dp-xxhdpi")
    fun `043 quantity x1 always shown on a 360 dp screen`() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                Surface {
                    HomeScreen(planned = planned, upcoming = upcoming, today = today, clock = clock)
                }
            }
        }
        save("043-accueil-360dp.png")
    }
}

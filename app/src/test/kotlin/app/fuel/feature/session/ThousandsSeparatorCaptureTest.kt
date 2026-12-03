package app.fuel.feature.session

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.home.HomeAgenda
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.HomeSessionsFixtures
import app.fuel.feature.home.HomeTab
import app.fuel.feature.home.PlanPreviewItem
import app.fuel.feature.home.PlannedSession
import app.fuel.feature.live.LiveScreenActions
import app.fuel.feature.live.LiveSessionContent
import app.fuel.feature.live.LiveSessionUi
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures de BUG-101 (`docs/captures/BUG-101-*.png`) : « 1 500 mL » de l'accueil (boisson 500 mL × 3), total d'eau
 * du résultat (≥ 1 000 mL) et cumuls de la séance en cours (seul écran où l'avant diffère : ses nombres n'avaient aucun
 * séparateur), en clair et en sombre, police à 100 % et 200 %, 360 dp de large. Ignoré sauf si
 * `FUEL_CAPTURES_DIR` est définie ; `FUEL_CAPTURES_PREFIX` (« avant » ou « apres ») préfixe les noms.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp-xxhdpi")
class ThousandsSeparatorCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val prefix: String = System.getenv("FUEL_CAPTURES_PREFIX") ?: "apres"
    private val dark = mutableStateOf(false)
    private val fontScale = mutableFloatStateOf(1f)

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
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

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale.floatValue)) {
                FuelTheme(darkTheme = dark.value) { Surface { content() } }
            }
        }
    }

    /** Clair et sombre, à 100 % et 200 %. */
    private fun all(name: String) {
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            dark.value = false
            save("BUG-101-$prefix-$name-$label-clair.png")
            dark.value = true
            save("BUG-101-$prefix-$name-$label-sombre.png")
        }
    }

    @Test
    fun home() {
        val drink = ProductSnapshot("Boisson iso", ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)
        val planned = PlannedSession(
            HomeSessionsFixtures.session(10, HomeSessionsFixtures.today, 10, 0, 180, "Sortie longue"),
            hasPlan = true,
            hasSchedule = true,
            plan = listOf(PlanPreviewItem("p1", drink, 3.0))
        )
        show {
            HomeScreen(
                planned = listOf(planned),
                agenda = HomeAgenda(sessions = listOf(planned), items = emptyList()),
                today = HomeSessionsFixtures.today,
                clock = HomeSessionsFixtures.clock,
                tab = HomeTab.LIST,
                showPlanProducts = true
            )
        }
        all("accueil")
    }

    @Test
    fun result() {
        val calc = longRide()
        val start = java.time.Instant.parse("2030-06-01T07:30:00Z").toEpochMilli()
        show {
            ResultContent(
                calc,
                SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                source = ResultSource("Sortie longue", start, WeatherSource.NONE)
            )
        }
        all("resultat")
    }

    /** Séance en cours à 2 h 30 : cumuls d'eau et de sodium au-delà de 1 000 (sans `widenThousands`). */
    @Test
    fun live() {
        val min = 60_000L
        val ui = LiveSessionUi(
            loading = false,
            session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0, durationMin = 240)
                .copy(originName = "Sortie longue", targetWaterMlph = 800.0, targetSodiumMgph = 1_200.0),
            intakes = listOf(20, 40, 60, 80, 100, 120, 140, 160).mapIndexed { index, offset ->
                LiveFixtures.intake(
                    index + 1L,
                    offset,
                    if (offset <= 140) IntakeStatus.TAKEN else IntakeStatus.PENDING,
                    "Gel + sel"
                ).copy(sodiumMg = 1_100.0, waterMl = 150.0)
            },
            products = emptyMap()
        )
        show { LiveSessionContent(ui, 150 * min + 1, LiveScreenActions()) }
        all("seance")
    }

    private fun longRide() = (
        SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 240.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = 20.0,
                relativeHumidityPercent = 50.0
            )
        ) as SessionOutcome.Success
        ).calculation
}

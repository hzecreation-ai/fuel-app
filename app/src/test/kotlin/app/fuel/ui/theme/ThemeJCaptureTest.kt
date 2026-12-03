package app.fuel.ui.theme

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
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.PlanPreviewItem
import app.fuel.feature.home.PlannedSession
import app.fuel.feature.live.LiveScreenActions
import app.fuel.feature.live.LiveSessionContent
import app.fuel.feature.live.LiveSessionUi
import app.fuel.feature.session.ResultContent
import app.fuel.feature.session.SaveStatus
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.settings.SettingsScreen
import app.fuel.testing.LiveFixtures
import app.fuel.testing.TestClocks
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
 * Captures du ticket 057 (`docs/captures/057-*.png`) : accueil, résultat, séance en cours et réglages, en clair, en
 * sombre et avec la police du téléphone à 200 %, pour comparer avant / après la typographie de la direction J.
 * Le suffixe vient de `FUEL_CAPTURES_SUFFIX` (« avant », « apres »). Données inventées, aucun appel réseau.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h1100dp-xxhdpi")
class ThemeJCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val suffix: String = System.getenv("FUEL_CAPTURES_SUFFIX") ?: "apres"

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    /** Variante d'affichage : thème et taille de police du téléphone. */
    private enum class Variant(val tag: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("clair", false, 1f),
        DARK("sombre", true, 1f),
        LIGHT_200("clair-200", false, 2f)
    }

    private fun captureAll(screen: String, content: @Composable () -> Unit) {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) { Surface { content() } }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            save("057-$screen-${variant.tag}-$suffix.png")
        }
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

    private fun session(id: Long, start: String, minutes: Int, sport: Sport, name: String?) = SessionEntity(
        id = id,
        sport = sport,
        plannedStartAt = LocalDateTime.parse(start).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        durationMin = minutes,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.TEMPO,
        status = SessionStatus.PLANNED,
        origin = SessionOrigin.MANUAL,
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

    private fun product(name: String, type: ProductType, icon: String, volumeMl: Double? = null) =
        ProductSnapshot(name, type, carbsG = 25.0, volumeMl = volumeMl, iconName = icon)

    @Test
    fun `home screen`() {
        val planned = listOf(
            PlannedSession(
                session(1, "2026-11-30T08:00:00", 240, Sport.CYCLING, "Sortie longue des cols"),
                hasPlan = true,
                plan = listOf(
                    PlanPreviewItem("p1", product("Gel citron", ProductType.GEL, "GEL"), 3.0),
                    PlanPreviewItem("p2", product("Boisson iso", ProductType.DRINK, "BOTTLE", 500.0), 3.0),
                    PlanPreviewItem("p3", product("Barre amande", ProductType.BAR, "BAR"), 2.0)
                )
            ),
            PlannedSession(session(2, "2026-12-02T12:15:00", 75, Sport.RUNNING, null), hasPlan = false)
        )
        captureAll("accueil") {
            HomeScreen(
                planned = planned,
                today = LocalDate.parse("2026-11-28"),
                clock = TestClocks.noonOf(LocalDate.parse("2026-11-28"))
            )
        }
    }

    @Test
    fun `result screen`() {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 150.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = 22.0,
                relativeHumidityPercent = 60.0
            )
        )
        val calculation = (outcome as SessionOutcome.Success).calculation
        captureAll("resultat") {
            ResultContent(
                calculation = calculation,
                saveStatus = SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                onCompose = {}
            )
        }
    }

    @Test
    fun `live session`() {
        val gel = ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0)
        val ui = LiveSessionUi(
            loading = false,
            session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0, durationMin = 150)
                .copy(originName = "Sortie longue Z2", targetCarbsGph = 80.0),
            intakes = listOf(
                LiveFixtures.intake(1, 20, IntakeStatus.TAKEN).copy(sessionItemId = 1),
                LiveFixtures.intake(2, 40, IntakeStatus.MISSED).copy(sessionItemId = 1),
                LiveFixtures.intake(3, 60).copy(sessionItemId = 1),
                LiveFixtures.intake(4, 80).copy(sessionItemId = 1)
            ),
            products = mapOf(1L to gel),
            hydration = null
        )
        captureAll("seance-en-cours") { LiveSessionContent(ui, 45 * 60_000L, LiveScreenActions()) }
    }

    @Test
    fun `settings screen`() = captureAll("reglages") { SettingsScreen(onOpenProfile = {}, onOpenAbout = {}) }
}

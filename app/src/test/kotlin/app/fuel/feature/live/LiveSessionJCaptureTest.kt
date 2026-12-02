package app.fuel.feature.live

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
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
 * Captures du ticket 067 (`docs/captures/067-*.png`) : séance en cours en attente, prise due, pause, rappels
 * dégradés et mode « prête », à 360 dp, police à 100 % et à 200 %, thème clair et sombre de l'appli (l'écran reste
 * noir dans les deux). Préfixe des fichiers : variable `FUEL_CAPTURES_PREFIX` (« 067-apres » par défaut).
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xxhdpi")
class LiveSessionJCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val prefix: String = System.getenv("FUEL_CAPTURES_PREFIX") ?: "067-apres"
    private val min = 60_000L

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun save(name: String) {
        val file = File(outDir, "$prefix-$name.png")
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val gel = ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")

    private fun ui(
        status: SessionStatus = SessionStatus.RUNNING,
        statuses: List<IntakeStatus> = listOf(IntakeStatus.TAKEN, IntakeStatus.TAKEN, IntakeStatus.TAKEN),
        degraded: Boolean = false
    ) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = if (status == SessionStatus.PLANNED) null else 0,
            pausedAt = if (status == SessionStatus.PAUSED) 72 * min else null,
            durationMin = 150
        ).copy(originName = "Sortie longue des cols", targetCarbsGph = 80.0, targetSodiumMgph = 350.0),
        intakes = listOf(20, 40, 60, 80, 100).mapIndexed { index, offset ->
            LiveFixtures.intake(index + 1L, offset, statuses.getOrElse(index) { IntakeStatus.PENDING }, "Gel + boire")
                .copy(sessionItemId = 1, sodiumMg = 100.0, waterMl = 150.0)
        },
        products = mapOf(1L to gel),
        degraded = degraded
    )

    private fun all(scale: String, dark: Boolean) {
        val theme = if (dark) "sombre" else "clair"
        val state = androidx.compose.runtime.mutableStateOf(ui())
        val now = androidx.compose.runtime.mutableLongStateOf((72 * 60 + 45) * 1_000L + 1)
        composeRule.setContent {
            FuelTheme(darkTheme = dark) { LiveSessionContent(state.value, now.longValue, LiveScreenActions()) }
        }
        save("attente-$theme-$scale")
        val t = IntakeStatus.TAKEN
        state.value = ui(statuses = listOf(t, t, t, IntakeStatus.FIRED, IntakeStatus.FIRED))
        now.longValue = (101 * 60 + 10) * 1_000L
        save("prise-due-$theme-$scale")
        state.value = ui(SessionStatus.PAUSED)
        now.longValue = 75 * min + 10_000
        save("pause-$theme-$scale")
        state.value = ui(degraded = true)
        now.longValue = (72 * 60 + 45) * 1_000L
        save("rappels-degrades-$theme-$scale")
        state.value = ui(SessionStatus.PLANNED, statuses = emptyList())
        now.longValue = 0
        save("prete-$theme-$scale")
    }

    @Test
    fun `live session states at 100 percent, light app theme`() = all("100", dark = false)

    @Test
    fun `live session states at 100 percent, dark app theme`() = all("100", dark = true)

    @Test
    @Config(qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
    fun `live session states at 200 percent`() = all("200", dark = true)
}

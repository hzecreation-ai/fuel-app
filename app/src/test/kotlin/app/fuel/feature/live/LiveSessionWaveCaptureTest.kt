package app.fuel.feature.live

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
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
 * Captures du ticket 068 (`docs/captures/068-apres-*.png`) : frise et cumuls au début, au milieu (prises faites et
 * sautées), en pause et en mode « prête », à 360 dp, police 100 % (thème clair et sombre de l'appli) et 200 %.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xxhdpi")
class LiveSessionWaveCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val min = 60_000L

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun save(name: String) {
        val file = File(outDir, "068-apres-$name.png")
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val gel = ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0, iconName = "FLASK")

    private fun ui(status: SessionStatus, statuses: List<IntakeStatus>) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = if (status == SessionStatus.PLANNED) null else 0,
            pausedAt = if (status == SessionStatus.PAUSED) 72 * min else null,
            durationMin = 150
        ).copy(originName = "Sortie longue des cols", targetCarbsGph = 80.0, targetSodiumMgph = 350.0),
        intakes = listOf(20, 40, 60, 80, 100, 120).mapIndexed { index, offset ->
            LiveFixtures.intake(index + 1L, offset, statuses.getOrElse(index) { IntakeStatus.PENDING }, "Gel + boire")
                .copy(sessionItemId = 1, sodiumMg = 100.0, waterMl = 150.0)
        },
        products = mapOf(1L to gel)
    )

    private fun all(scale: String, dark: Boolean) {
        val theme = if (dark) "sombre" else "clair"
        val t = IntakeStatus.TAKEN
        val state = mutableStateOf(ui(SessionStatus.RUNNING, emptyList()))
        val now = mutableLongStateOf(8 * min)
        composeRule.setContent {
            FuelTheme(darkTheme = dark) { LiveSessionContent(state.value, now.longValue, LiveScreenActions()) }
        }
        save("debut-$theme-$scale")
        state.value = ui(SessionStatus.RUNNING, listOf(t, IntakeStatus.SKIPPED, t))
        now.longValue = (72 * 60 + 45) * 1_000L
        save("milieu-$theme-$scale")
        state.value = ui(SessionStatus.PAUSED, listOf(t, IntakeStatus.SKIPPED, t))
        now.longValue = 75 * min + 10_000
        save("pause-$theme-$scale")
        state.value = ui(SessionStatus.PLANNED, emptyList())
        now.longValue = 0
        save("prete-$theme-$scale")
    }

    @Test
    fun `wave and cumuls at 100 percent, light app theme`() = all("100", dark = false)

    @Test
    fun `wave and cumuls at 100 percent, dark app theme`() = all("100", dark = true)

    @Test
    @Config(qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
    fun `wave and cumuls at 200 percent`() = all("200", dark = true)
}

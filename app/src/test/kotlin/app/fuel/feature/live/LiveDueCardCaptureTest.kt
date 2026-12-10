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
 * Captures du ticket 037 (`docs/captures/037-*.png`) : carte en attente, « À prendre » à −2:10, puis plusieurs prises
 * sans réponse (« +N en attente »). Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1000dp-xxhdpi")
class LiveDueCardCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val min = 60_000L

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

    private val gel = ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0)

    private fun ui(vararg statuses: IntakeStatus) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0, durationMin = 150)
            .copy(originName = "Sortie longue Z2", targetCarbsGph = 80.0, targetSodiumMgph = 350.0),
        intakes = listOf(20, 40, 60, 80, 100).mapIndexed { index, offset ->
            LiveFixtures.intake(index + 1L, offset, statuses.getOrElse(index) { IntakeStatus.PENDING }, "Gel + boire")
                .copy(sessionItemId = 1, sodiumMg = 120.0)
        },
        products = mapOf(1L to gel)
    )

    @Test
    fun `waiting, due and several unanswered`() {
        val t = IntakeStatus.TAKEN
        val f = IntakeStatus.FIRED
        val state = mutableStateOf(ui(t, t, t))
        val now = mutableLongStateOf((72 * 60 + 45) * 1_000L + 1)
        composeRule.setContent {
            FuelTheme(darkTheme = false) { LiveSessionContent(state.value, now.longValue, LiveScreenActions()) }
        }
        save("037-attente.png")
        state.value = ui(t, t, t, f)
        now.longValue = (82 * 60 + 10) * 1_000L
        save("037-a-prendre.png")
        state.value = ui(t, t, f, f, f)
        now.longValue = (100 * 60 + 35) * 1_000L
        save("037-en-attente.png")
    }
}

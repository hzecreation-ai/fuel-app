package app.fuel.feature.live

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.feature.settings.ReminderDiagnostics
import app.fuel.feature.settings.RemindersSettingsActions
import app.fuel.feature.settings.RemindersSettingsContent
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
 * Captures du ticket 015 (`docs/captures/015-*.png`) : séance en cours, en pause, et écran « Rappels & batterie »
 * en mode dégradé, à 360 dp de large (largeur de la maquette). Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1000dp-xxhdpi")
class LiveSessionCaptureTest {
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

    private fun ui(status: SessionStatus) = LiveSessionUi(
        loading = false,
        session = LiveFixtures.session(
            status = status,
            startedAt = 0,
            pausedAt = if (status == SessionStatus.PAUSED) 72 * min else null,
            durationMin = 150
        ).copy(originName = "Sortie longue Z2", targetCarbsGph = 80.0, targetSodiumMgph = 350.0),
        intakes = listOf(
            LiveFixtures.intake(1, 20, IntakeStatus.TAKEN).copy(sessionItemId = 1),
            LiveFixtures.intake(2, 40, IntakeStatus.TAKEN).copy(sessionItemId = 1),
            LiveFixtures.intake(3, 60, IntakeStatus.TAKEN).copy(sessionItemId = 1, sodiumMg = 120.0),
            LiveFixtures.intake(4, 80, label = "Gel + boire").copy(sessionItemId = 1, sodiumMg = 120.0),
            LiveFixtures.intake(5, 100).copy(sessionItemId = 1)
        ),
        products = mapOf(1L to gel),
        hydration = null
    )

    @Test
    fun `live session running and paused`() {
        val state = androidx.compose.runtime.mutableStateOf(ui(SessionStatus.RUNNING))
        val now = androidx.compose.runtime.mutableLongStateOf((72 * 60 + 45) * 1_000L + 1)
        composeRule.setContent {
            FuelTheme(darkTheme = false) { LiveSessionContent(state.value, now.longValue, LiveScreenActions()) }
        }
        save("015-en-cours.png")
        state.value = ui(SessionStatus.PAUSED)
        now.longValue = 75 * min + 10_000
        save("015-pause.png")
    }

    @Test
    fun `reminders and battery screen in degraded mode`() {
        composeRule.setContent {
            FuelTheme(darkTheme = false) {
                Surface {
                    RemindersSettingsContent(
                        diagnostics = ReminderDiagnostics(
                            notifications = true,
                            exactAlarms = false,
                            batteryUnrestricted = false,
                            samsung = true
                        ),
                        testMessage = null,
                        actions = RemindersSettingsActions()
                    )
                }
            }
        }
        save("015-rappels-batterie.png")
    }
}

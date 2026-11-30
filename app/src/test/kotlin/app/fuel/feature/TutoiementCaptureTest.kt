package app.fuel.feature

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.feature.live.LiveScreenActions
import app.fuel.feature.live.LiveSessionContent
import app.fuel.feature.live.LiveSessionUi
import app.fuel.feature.onboarding.OnboardingActions
import app.fuel.feature.onboarding.OnboardingContent
import app.fuel.feature.onboarding.OnboardingStep
import app.fuel.feature.onboarding.OnboardingUiState
import app.fuel.feature.settings.WatchHelpScreen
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
 * Captures du ticket 041 (`docs/captures/041-*.png`) : écrans riches en consignes, pour comparer avant / après le
 * passage au tutoiement, à 360 dp de large. Le suffixe vient de `FUEL_CAPTURES_SUFFIX` (« avant », « apres »).
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1400dp-xxhdpi")
class TutoiementCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val suffix: String = System.getenv("FUEL_CAPTURES_SUFFIX") ?: "apres"
    private val min = 60_000L

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        composeRule.setContent { FuelTheme(darkTheme = false) { Surface { content() } } }
        val file = File(outDir, "041-$name-$suffix.png")
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `health disclaimer`() = capture("avertissement") {
        OnboardingContent(OnboardingUiState(step = OnboardingStep.DISCLAIMER), OnboardingActions())
    }

    @Test
    fun `onboarding sport step`() = capture("accueil-sport") {
        OnboardingContent(OnboardingUiState(step = OnboardingStep.SPORT), OnboardingActions())
    }

    @Test
    fun `watch help`() = capture("aide-montre") { WatchHelpScreen(onBack = {}, onOpenNotificationSettings = {}) }

    @Test
    fun `live session with missed intakes`() {
        val gel = ProductSnapshot("Gel 25 g", ProductType.GEL, carbsG = 25.0)
        val ui = LiveSessionUi(
            loading = false,
            session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0, durationMin = 150)
                .copy(originName = "Sortie longue Z2", targetCarbsGph = 80.0),
            intakes = listOf(
                LiveFixtures.intake(1, 20, IntakeStatus.MISSED).copy(sessionItemId = 1),
                LiveFixtures.intake(2, 40, IntakeStatus.MISSED).copy(sessionItemId = 1),
                LiveFixtures.intake(3, 60).copy(sessionItemId = 1),
                LiveFixtures.intake(4, 80).copy(sessionItemId = 1)
            ),
            products = mapOf(1L to gel),
            hydration = null
        )
        capture("seance-en-cours") { LiveSessionContent(ui, 45 * min, LiveScreenActions()) }
    }
}

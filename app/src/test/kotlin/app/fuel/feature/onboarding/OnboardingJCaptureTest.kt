package app.fuel.feature.onboarding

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
import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
import app.fuel.feature.profile.ProfileForm
import app.fuel.feature.settings.ProfileContent
import app.fuel.feature.settings.ProfileUiState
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
 * Captures du ticket 077 (`docs/captures/077-*.png`) : chaque étape du premier lancement (avertissement non accepté,
 * sport, précisions, erreur de saisie) et le profil des réglages (mêmes champs) ; en clair et en sombre, police à
 * 100 % et 200 %, 360 × 780 dp. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie ; `FUEL_CAPTURES_PREFIX` (« avant » ou
 * « apres ») préfixe les noms. N'utilise que `OnboardingContent` et `ProfileContent` (mêmes signatures avant et après).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class OnboardingJCaptureTest {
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

    private fun all(name: String) {
        for ((scale, label) in listOf(1f to "100", 2f to "200")) {
            fontScale.floatValue = scale
            dark.value = false
            save("077-$prefix-$name-$label-clair.png")
            dark.value = true
            save("077-$prefix-$name-$label-sombre.png")
        }
    }

    private fun onboarding(state: OnboardingUiState) = show { OnboardingContent(state, OnboardingActions()) }

    @Test
    fun `disclaimer not accepted`() {
        onboarding(OnboardingUiState(step = OnboardingStep.DISCLAIMER))
        all("1-avertissement")
    }

    @Test
    fun `disclaimer accepted`() {
        onboarding(OnboardingUiState(step = OnboardingStep.DISCLAIMER, disclaimerChecked = true))
        all("1-avertissement-coche")
    }

    @Test
    fun `sport step, nothing chosen`() {
        onboarding(OnboardingUiState(step = OnboardingStep.SPORT))
        all("2-sport-vide")
    }

    @Test
    fun `sport step, cycling chosen`() {
        val form = ProfileForm(mainSport = Sport.CYCLING, otherSports = setOf(Sport.RUNNING))
        onboarding(OnboardingUiState(step = OnboardingStep.SPORT, form = form))
        all("2-sport")
    }

    @Test
    fun `details step`() {
        val form = ProfileForm(mainSport = Sport.CYCLING, ftpText = "250", weightText = "72,5")
        onboarding(OnboardingUiState(step = OnboardingStep.DETAILS, form = form))
        all("3-precisions")
    }

    @Test
    fun `details step with input errors`() {
        val form = ProfileForm(mainSport = Sport.CYCLING, ftpText = "700", weightText = "abc")
        onboarding(OnboardingUiState(step = OnboardingStep.DETAILS, form = form))
        all("3-precisions-erreur")
    }

    @Test
    fun `settings profile`() {
        val form = ProfileForm(
            mainSport = Sport.TRAIL,
            otherSports = setOf(Sport.RUNNING),
            ftpText = "",
            weightText = "68",
            sweatProfile = SweatProfile.HEAVY
        )
        show { ProfileContent(ProfileUiState(form = form, savedForm = form), onEdit = {}, onSave = {}, onBack = {}) }
        all("reglages-profil")
    }
}

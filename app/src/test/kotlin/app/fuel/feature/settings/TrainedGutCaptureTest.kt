package app.fuel.feature.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import app.fuel.data.model.Sport
import app.fuel.feature.profile.ProfileForm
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
 * Captures du ticket 097 (`docs/captures/097-*.png`, non versionnées) : bas de l'écran Profil (où se trouve le réglage
 * « intestin entraîné »), en clair et en sombre, police à 100 % et 200 %, sur 360 dp de large. Le test ne dépend que
 * d'API antérieures au 097 : il sert aussi aux captures « avant ». Suffixe : `FUEL_CAPTURES_SUFFIX` (« avant »,
 * « apres »). Ignoré sans `FUEL_CAPTURES_DIR`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class TrainedGutCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val suffix: String = System.getenv("FUEL_CAPTURES_SUFFIX") ?: "apres"

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private enum class Variant(val tag: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("clair", false, 1f),
        DARK("sombre", true, 1f),
        LIGHT_200("clair-200", false, 2f),
        DARK_200("sombre-200", true, 2f)
    }

    @Test
    fun `profile bottom`() {
        val form = ProfileForm(mainSport = Sport.CYCLING, ftpText = "250", weightText = "70")
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) {
                    Surface {
                        ProfileContent(state = ProfileUiState(form, form), onEdit = {}, onSave = {}, onBack = {})
                    }
                }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            // Bas de l'écran : plusieurs balayages vers le haut (jusqu'au bout du défilement).
            repeat(SWIPES) { composeRule.onNode(hasScrollAction()).performTouchInput { swipeUp() } }
            save("097-profil-bas-${variant.tag}-$suffix.png")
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

    private companion object {
        const val SWIPES = 12
    }
}

package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures du ticket 033 (`docs/captures/033-*.png`) : accueil avec le menu du bouton « + » ouvert, en clair et en
 * sombre. Le menu est une fenêtre à part (popup) : il est dessiné par-dessus l'écran à sa position réelle.
 * Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class HomeAddMenuCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun capture(dark: Boolean, name: String) {
        composeRule.setContent {
            FuelTheme(darkTheme = dark) {
                Surface { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED) }
            }
        }
        composeRule.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.home_add))
            .performClick()
        composeRule.waitForIdle()
        val root = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        root.draw(canvas)
        // Fenêtres posées au-dessus de l'activité (le menu), à leur position à l'écran.
        val rootPos = IntArray(2).also { root.getLocationOnScreen(it) }
        windowRootViews().filter { it !== root && it.isShown }.forEach { view: View ->
            val pos = IntArray(2).also { view.getLocationOnScreen(it) }
            canvas.save()
            canvas.translate((pos[0] - rootPos[0]).toFloat(), (pos[1] - rootPos[1]).toFloat())
            view.draw(canvas)
            canvas.restore()
        }
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `home add menu open in light theme`() = capture(dark = false, name = "033-accueil-menu-plus-clair.png")

    @Test
    fun `home add menu open in dark theme`() = capture(dark = true, name = "033-accueil-menu-plus-sombre.png")
}

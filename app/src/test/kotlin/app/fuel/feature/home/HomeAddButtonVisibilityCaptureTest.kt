package app.fuel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
 * Captures du ticket 038 (`docs/captures/038-*.png`) : haut de l'accueil avec le « + », bas de l'accueil avec
 * « Nouvelle séance » et sans le « + ». Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class HomeAddButtonVisibilityCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
    }

    private fun capture(scrollToEnd: Boolean, name: String) {
        composeRule.setContent {
            FuelTheme { Surface { HomeScreen(onNewSession = {}, planned = LONG_HOME_PLANNED) } }
        }
        if (scrollToEnd) repeat(5) { composeRule.onRoot().performTouchInput { swipeUp() } }
        composeRule.waitForIdle()
        val root = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `top of the home with the add button`() = capture(scrollToEnd = false, name = "038-accueil-haut-avec-plus.png")

    @Test
    fun `bottom of the home with new session and no add button`() =
        capture(scrollToEnd = true, name = "038-accueil-bas-sans-plus.png")
}

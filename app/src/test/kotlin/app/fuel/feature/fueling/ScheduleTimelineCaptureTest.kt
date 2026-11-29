package app.fuel.feature.fueling

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.testing.TimelineFixtures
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
 * Captures du ticket 030 (`docs/captures/030-*.png`) : écran « Horaires des prises » d'une sortie vélo de 3 h (gels,
 * gel caféiné, barre, pastille de sel, deux bidons), frise affichée et détail d'une prise ouvert, en clair et en
 * sombre, puis la liste derrière la bascule. L'écran réel (`SubScreen`) pose déjà une `Surface` : textes aux
 * couleurs du thème. Écran haut pour tout voir d'un coup. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h1300dp-xxhdpi")
class ScheduleTimelineCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")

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

    @Test
    fun `timeline of a 3 h ride in light and dark themes`() {
        val dark = mutableStateOf(false)
        val state = TimelineFixtures.state()
        composeRule.setContent {
            FuelTheme(darkTheme = dark.value) { ScheduleContent(state, ScheduleActions()) }
        }
        // Détail de la prise de 1:00 (barre + pastille de sel : pastille « +1 »).
        composeRule.onNodeWithContentDescription("Prise à 1:00", substring = true).performClick()
        save("030-frise-clair.png")
        dark.value = true
        save("030-frise-sombre.png")

        val app = composeRule.activity
        composeRule.onNodeWithText(app.getString(R.string.timeline_view_list)).performClick()
        dark.value = false
        save("030-liste-clair.png")
    }
}

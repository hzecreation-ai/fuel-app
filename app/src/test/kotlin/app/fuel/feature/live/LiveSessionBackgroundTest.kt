package app.fuel.feature.live

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.fuel.data.model.SessionStatus
import app.fuel.testing.LiveFixtures
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SEC-1 : l'écran « Séance en cours » est sur fond noir pur, même quand l'appli est en thème clair. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class LiveSessionBackgroundTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `background is pure black in the light theme`() {
        val ui = LiveSessionUi(
            loading = false,
            session = LiveFixtures.session(status = SessionStatus.RUNNING, startedAt = 0),
            intakes = listOf(LiveFixtures.intake(1, 20))
        )
        composeRule.setContent { FuelTheme(darkTheme = false) { LiveSessionContent(ui, 60_000L, LiveScreenActions()) } }
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        // Coins (marges de 16 dp, hors cartes et boutons) : noir opaque.
        assertEquals(0xFF000000.toInt(), bitmap.getPixel(4, view.height / 2))
        assertEquals(0xFF000000.toInt(), bitmap.getPixel(view.width - 4, 4))
    }
}

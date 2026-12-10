package app.fuel.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 057 (CA8, risque noté dans l'ADR 009) : Robolectric (graphisme natif) dessine-t-il Google Sans Flex avec
 * ses axes ? On compare les pixels du même texte : police embarquée contre police du système, graisse 400 contre
 * 800, arrondi 0 contre 100. Si `FUEL_CAPTURES_DIR` est définie, la planche est enregistrée
 * (`057-robolectric-police.png`) pour un contrôle à l'œil.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class FontRenderingTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sample = "Ravito 1 234 g/h"

    @Composable
    private fun Line(tag: String, family: FontFamily, weight: Int) {
        Text(
            sample,
            style = TextStyle(
                fontFamily = family,
                fontWeight = FontWeight(weight),
                fontSize = 40.sp,
                color = Color.Black
            ),
            modifier = Modifier.testTag(tag)
        )
    }

    private fun pixels(tag: String): IntArray {
        val bitmap = composeRule.onNodeWithTagImage(tag)
        return IntArray(bitmap.width * bitmap.height).also {
            bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        }
    }

    /** `captureToImage` n'aboutit pas sous Robolectric : on dessine la fenêtre puis on découpe le nœud. */
    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onNodeWithTagImage(tag: String): Bitmap {
        val bounds = onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
        val view = composeRule.activity.window.decorView
        val window = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(window))
        return Bitmap.createBitmap(
            window,
            bounds.left.toInt(),
            bounds.top.toInt(),
            bounds.width.toInt(),
            bounds.height.toInt()
        )
    }

    @Test
    fun `bundled font renders weight and roundness axes`() {
        composeRule.setContent {
            Column(Modifier.background(Color.White).padding(16.dp).testTag("board")) {
                Line("system", FontFamily.Default, 400)
                Line("text400", TextFontFamily, 400)
                Line("text800", TextFontFamily, 800)
                Line("round800", RoundedFontFamily, 800)
            }
        }
        composeRule.waitForIdle()

        val system = pixels("system")
        val text400 = pixels("text400")
        val text800 = pixels("text800")
        val round800 = pixels("round800")
        assertFalse("la police embarquée doit différer de celle du système", system.contentEquals(text400))
        assertFalse("la graisse 800 doit se voir", text400.contentEquals(text800))
        assertFalse("l'arrondi (ROND 100) doit se voir", text800.contentEquals(round800))

        System.getenv("FUEL_CAPTURES_DIR")?.let { dir ->
            val file = File(dir, "057-robolectric-police.png")
            file.parentFile?.mkdirs()
            val board = composeRule.onNodeWithTagImage("board")
            file.outputStream().use { board.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}

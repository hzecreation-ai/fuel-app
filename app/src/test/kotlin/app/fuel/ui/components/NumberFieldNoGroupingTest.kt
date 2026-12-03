package app.fuel.ui.components

import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** BUG-101, CA6 : pendant la frappe, un champ de nombre n'insère aucun séparateur des milliers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class NumberFieldNoGroupingTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `CA6 typing 1500 keeps 1500 in the field`() {
        var value by mutableStateOf("")
        composeRule.setContent {
            FuelTheme {
                Surface {
                    FuelNumberField(value = value, onValueChange = { value = it }, label = "Volume", unit = "mL")
                }
            }
        }
        composeRule.onNodeWithText("Volume").performTextInput("1500")
        composeRule.waitForIdle()
        assertEquals("1500", value)
        val shown = composeRule.onNodeWithText("Volume").fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text
        assertEquals("1500", shown)
    }
}

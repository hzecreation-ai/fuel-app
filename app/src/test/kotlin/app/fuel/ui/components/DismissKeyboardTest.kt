package app.fuel.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * BUG-055, piste A : un appui hors d'un champ ferme le clavier ; champs et boutons gardent leur appui.
 *
 * On vérifie quels appuis déclenchent la fermeture : sous Robolectric la vue n'est jamais en mode tactile, et
 * Compose y redonne aussitôt le focus au premier champ après `clearFocus()` (sur l'appareil, le focus est bien
 * retiré et le clavier se ferme).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DismissKeyboardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var outsideTaps = 0
    private var buttonClicks = 0

    private fun show() {
        composeRule.setContent {
            var value by remember { mutableStateOf("") }
            Column(Modifier.fillMaxSize().onTapOutside { outsideTaps++ }) {
                TextField(value = value, onValueChange = { value = it }, modifier = Modifier.testTag(FIELD))
                Text(PLAIN_TEXT)
                Button(onClick = { buttonClicks++ }) { Text(BUTTON) }
            }
        }
    }

    @Test
    fun `tap on a plain text - the keyboard is dismissed`() {
        show()
        composeRule.onNodeWithTag(FIELD).performClick().assertIsFocused()

        composeRule.onNodeWithText(PLAIN_TEXT).performClick()

        assertEquals(1, outsideTaps)
    }

    @Test
    fun `tap on the field - it keeps the focus, the keyboard stays`() {
        show()

        composeRule.onNodeWithTag(FIELD).performClick()
        composeRule.onNodeWithTag(FIELD).performClick()

        composeRule.onNodeWithTag(FIELD).assertIsFocused()
        assertEquals(0, outsideTaps)
    }

    @Test
    fun `tap on a button - the button gets its click, no dismiss from the container`() {
        show()
        composeRule.onNodeWithTag(FIELD).performClick()

        composeRule.onNodeWithText(BUTTON).performClick()

        assertEquals(1, buttonClicks)
        assertEquals(0, outsideTaps)
    }

    private companion object {
        const val FIELD = "field"
        const val PLAIN_TEXT = "Texte"
        const val BUTTON = "Bouton"
    }
}

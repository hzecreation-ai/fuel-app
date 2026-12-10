package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.DpRect
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 058, CA5 : l'action du bas ne masque jamais le dernier élément d'un contenu défilant, ni un champ amené à
 * l'écran (clavier ouvert ou non).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xxhdpi")
class FloatingBottomActionTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val rows = 40

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent { FuelTheme { Surface { content() } } }
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String): DpRect = composeRule.onNodeWithTag(tag).getBoundsInRoot()

    @Test
    fun `the last row of a lazy list ends above the fade and the action`() {
        var saved = 0
        show {
            FloatingBottomAction(
                action = {
                    ActionPair(primaryText = "Enregistrer", onPrimary = { saved++ }, secondaryText = "Modifier")
                },
                modifier = Modifier.fillMaxSize()
            ) { padding ->
                LazyColumn(contentPadding = padding, modifier = Modifier.testTag("list")) {
                    items(rows) { Text("Ligne $it", Modifier.padding(FuelDimens.blockPadding)) }
                }
            }
        }
        composeRule.onNodeWithTag("list").performScrollToIndex(rows - 1)
        composeRule.waitForIdle()
        val last = composeRule.onNodeWithText("Ligne ${rows - 1}").getBoundsInRoot()
        val fade = bounds(FloatingBottomActionTags.FADE)
        val action = bounds(FloatingBottomActionTags.ACTION)
        assertTrue("dernière ligne (${last.bottom}) au-dessus du dégradé (${fade.top})", last.bottom <= fade.top)
        assertTrue("dégradé collé à l'action", fade.bottom <= action.top)
        assertEquals(FuelDimens.floatingFade.value, (fade.bottom - fade.top).value, 0.5f)
        composeRule.onNodeWithText("Enregistrer").performClick()
        assertEquals(1, saved)
    }

    @Test
    fun `the last block of a scrolling column ends above the fade`() {
        val scroll = ScrollState(0)
        show {
            FloatingBottomAction(
                action = { FuelButton("Calculer", {}, size = FuelButtonSize.Giant) },
                modifier = Modifier.fillMaxSize()
            ) { padding ->
                Column(Modifier.verticalScroll(scroll).padding(padding)) {
                    repeat(rows) { Text("Bloc $it", Modifier.padding(FuelDimens.blockPadding)) }
                }
            }
        }
        // Fin du défilement : le dernier bloc s'arrête au-dessus du dégradé.
        composeRule.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
        composeRule.waitForIdle()
        val last = composeRule.onNodeWithText("Bloc ${rows - 1}").getBoundsInRoot()
        assertTrue(last.bottom <= bounds(FloatingBottomActionTags.FADE).top)
    }

    private fun fieldsForm(imeVisible: Boolean) {
        show {
            FloatingBottomActionLayout(
                imeVisible = imeVisible,
                action = { FuelButton("Calculer", {}, size = FuelButtonSize.Giant) },
                modifier = Modifier.fillMaxSize()
            ) { padding ->
                Column(Modifier.verticalScroll(rememberScrollState()).padding(padding)) {
                    repeat(12) { TextField("", {}, label = { Text("Champ $it") }, modifier = Modifier.testTag("f$it")) }
                }
            }
        }
    }

    @Test
    fun `a field brought into view is never under the action, keyboard closed`() {
        fieldsForm(imeVisible = false)
        composeRule.onNodeWithTag("f11").performScrollTo().performClick()
        composeRule.waitForIdle()
        val field = bounds("f11")
        assertTrue(
            "champ (${field.bottom}) au-dessus de l'action",
            field.bottom <= bounds(FloatingBottomActionTags.ACTION).top
        )
    }

    @Test
    fun `keyboard open, the fade disappears and the field stays above the action`() {
        fieldsForm(imeVisible = true)
        composeRule.onNodeWithTag(FloatingBottomActionTags.FADE).assertDoesNotExist()
        composeRule.onNodeWithTag("f11").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(bounds("f11").bottom <= bounds(FloatingBottomActionTags.ACTION).top)
    }
}

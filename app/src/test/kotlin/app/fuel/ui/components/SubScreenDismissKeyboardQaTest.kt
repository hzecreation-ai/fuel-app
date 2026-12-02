package app.fuel.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA de BUG-055 (piste A) sur le vrai `SubScreen` : seul un appui sur une zone non interactive ferme le clavier.
 * Boutons, puces, lignes de choix, curseur (RPE), appui long, champ et défilement gardent leur geste et ne ferment
 * pas le clavier. Le clavier est remplacé par un compteur (`LocalSoftwareKeyboardController`).
 */
@OptIn(ExperimentalFoundationApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SubScreenDismissKeyboardQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var hides = 0
    private var clicks = 0
    private var longClicks = 0
    private var chipSelected = false
    private var choice = false
    private var rpe = 5f
    private val scroll = ScrollState(0)

    private val keyboard = object : SoftwareKeyboardController {
        override fun show() = Unit

        override fun hide() {
            hides++
        }
    }

    private fun show() {
        composeRule.setContent {
            CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
                FuelTheme {
                    SubScreen(titleRes = R.string.profile_title, onBack = {}, scrollState = scroll) {
                        var value by remember { mutableStateOf("") }
                        var slider by remember { mutableFloatStateOf(rpe) }
                        var chip by remember { mutableStateOf(false) }
                        var row by remember { mutableStateOf(false) }
                        TextField(value = value, onValueChange = { value = it }, modifier = Modifier.testTag(FIELD))
                        Text(PLAIN_TEXT)
                        Button(onClick = { clicks++ }) { Text(BUTTON) }
                        FilterChip(
                            selected = chip,
                            onClick = {
                                chip = !chip
                                chipSelected = chip
                            },
                            label = { Text(CHIP) },
                            modifier = Modifier.testTag(CHIP)
                        )
                        // Ligne de choix du kit (089 : l'ancienne `ChoiceRow` du profil est supprimée).
                        ChoiceGroup(
                            options = listOf(ChoiceOption(true, CHOICE)),
                            selected = row.takeIf { it },
                            onSelect = {
                                row = true
                                choice = true
                            }
                        )
                        Slider(
                            value = slider,
                            onValueChange = {
                                slider = it
                                rpe = it
                            },
                            valueRange = 1f..10f,
                            steps = 8,
                            modifier = Modifier.fillMaxWidth().testTag(SLIDER)
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag(LONG)
                                .combinedClickable(onClick = {}, onLongClick = { longClicks++ })
                        )
                        // Contenu haut : le formulaire défile.
                        repeat(40) { Text("Ligne $it", Modifier.height(48.dp)) }
                    }
                }
            }
        }
        composeRule.onNodeWithTag(FIELD).performClick()
        composeRule.waitForIdle()
        hides = 0
    }

    @Test
    fun `tap on a plain text of the form - keyboard hidden`() {
        show()
        composeRule.onNodeWithText(PLAIN_TEXT).performClick()
        assertEquals(1, hides)
    }

    @Test
    fun `tap on the field - keyboard kept`() {
        show()
        composeRule.onNodeWithTag(FIELD).performClick()
        assertEquals(0, hides)
    }

    @Test
    fun `button, chip and choice row get their click - keyboard kept`() {
        show()
        composeRule.onNodeWithText(BUTTON).performClick()
        composeRule.onNodeWithTag(CHIP).performClick()
        composeRule.onNodeWithText(CHOICE).performClick()

        assertEquals(1, clicks)
        assertTrue(chipSelected)
        composeRule.onNodeWithTag(CHIP).assertIsSelected()
        assertTrue(choice)
        assertEquals(0, hides)
    }

    @Test
    fun `RPE slider dragged and tapped in the sub-screen - value changes, keyboard kept`() {
        show()
        // Glissés commencés dans le curseur : un départ pile sur son bord (`swipeRight()`) tombe hors de lui sous
        // Robolectric (marge horizontale du `SubScreen`), puis compte comme un appui hors champ.
        composeRule.onNodeWithTag(SLIDER).performTouchInput {
            swipe(percentOffset(0.3f, 0.5f), percentOffset(0.98f, 0.5f), durationMillis = 300)
        }
        assertEquals(10f, rpe, 0.01f)
        composeRule.onNodeWithTag(SLIDER).performTouchInput {
            swipe(percentOffset(0.7f, 0.5f), percentOffset(0.02f, 0.5f), durationMillis = 300)
        }
        assertEquals(1f, rpe, 0.01f)
        composeRule.onNodeWithTag(SLIDER).performTouchInput { click(percentOffset(0.8f, 0.5f)) }
        assertTrue("valeur vers 8 attendue, obtenu $rpe", rpe in 7f..9f)
        assertEquals(0, hides)
    }

    @Test
    fun `horizontal swipe started outside any control - counts as a tap outside (keyboard hidden)`() {
        // Comportement constaté (remarque de revue) : `detectTapGestures` n'annule pas l'appui sur un déplacement non
        // consommé ; un glissé horizontal sur une zone vide ferme donc le clavier. Sans gravité, documenté ici.
        show()
        composeRule.onNodeWithText(PLAIN_TEXT).performTouchInput { swipeRight() }
        assertEquals(1, hides)
    }

    @Test
    fun `long press on a long-clickable element - long click received, keyboard kept`() {
        show()
        composeRule.onNodeWithTag(LONG).performTouchInput { longClick() }
        assertEquals(1, longClicks)
        assertEquals(0, hides)
    }

    @Test
    fun `form scrolled by a swipe that starts on a text - it scrolls, keyboard kept`() {
        show()
        composeRule.onNodeWithText("Ligne 3").performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue("le formulaire doit défiler", scroll.value > 0)
        assertEquals(0, hides)
    }

    private companion object {
        const val FIELD = "field"
        const val PLAIN_TEXT = "Texte simple"
        const val BUTTON = "Bouton"
        const val CHIP = "Puce"
        const val CHOICE = "Choix"
        const val SLIDER = "slider"
        const val LONG = "long"
    }
}

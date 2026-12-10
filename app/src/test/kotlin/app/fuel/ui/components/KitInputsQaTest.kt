package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.fuel.ui.theme.FuelTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA du ticket 060 (§52 de `docs/tests.md`) : cas limites du kit de saisie non couverts par `KitInputsTest` —
 * aucune option choisie, groupe vide, clavier et action IME transmis par l'écran, texte indicatif, borne haute en
 * appui long, bande non interactive, jour d'aujourd'hui choisi, changement de mois.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class KitInputsQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent { FuelTheme(darkTheme = dark) { Surface { content() } } }
    }

    @Test
    fun `choice group - nothing selected means no option selected and no check`() {
        show { ChoiceGroup(KitInputsSamples.days, selected = null, onSelect = {}) }
        listOf("Aujourd'hui", "Demain", "Autre jour").forEach {
            composeRule.onNodeWithText(it).assertIsNotSelected()
        }
        composeRule.onAllNodes(hasTestTag(ChoiceGroupDefaults.CHECK_TAG), useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun `choice group - an empty list draws nothing and does not crash`() {
        show { ChoiceGroup(emptyList<ChoiceOption<String>>(), selected = null, onSelect = {}) }
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).assertCountEquals(0)
    }

    @Test
    fun `choice group - a selected but disabled option stays selected and disabled`() {
        var picked: String? = "other"
        show { ChoiceGroup(KitInputsSamples.days, selected = "other", onSelect = { picked = it }) }
        composeRule.onNodeWithText("Autre jour").assertIsSelected().assertIsNotEnabled()
        composeRule.onNodeWithText("Demain").assertIsNotSelected()
        assertEquals("other", picked)
    }

    @Test
    fun `field - the screen's keyboard options and IME action are passed through`() {
        var next = 0
        show {
            FuelNumberField(
                value = "210",
                onValueChange = {},
                label = "FTP",
                unit = "W",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { next++ })
            )
        }
        composeRule.onNodeWithText("FTP")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, ImeAction.Next))
            .performImeAction()
        assertEquals(1, next)
    }

    @Test
    fun `field - an empty field still has its label and shows the placeholder`() {
        show { FuelTextField(value = "", onValueChange = {}, label = "Nom du produit", placeholder = "Gel citron") }
        composeRule.onNodeWithText("Nom du produit").assertExists()
        composeRule.onNodeWithText("Gel citron", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `field - help text is replaced by the error, not shown together`() {
        show {
            FuelNumberField(
                value = "400",
                onValueChange = {},
                label = "Durée",
                supportingText = "En minutes",
                error = "Entre 10 et 360 minutes"
            )
        }
        composeRule.onAllNodes(androidx.compose.ui.test.hasText("En minutes", substring = true), true)
            .assertCountEquals(0)
        composeRule.onNodeWithText("Entre 10 et 360 minutes", substring = true).assertExists()
    }

    @Test
    fun `stepper - a long press on plus stops at the upper bound`() {
        var count by mutableIntStateOf(8)
        show {
            QuantityStepper(
                count = count,
                onDecrement = { count-- },
                onIncrement = { count++ },
                decrementDescription = "Retirer Bidon",
                incrementDescription = "Ajouter Bidon",
                incrementEnabled = count < 12
            )
        }
        val plus = composeRule.onNodeWithContentDescription("Ajouter Bidon")
        plus.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(5_000)
        plus.performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(12, count)
        composeRule.onNodeWithContentDescription("Ajouter Bidon").assertIsNotEnabled()
        composeRule.onNodeWithText("× 12").assertExists()
    }

    @Test
    fun `week strip - without onDayClick no day is a button`() {
        show { WeekStrip(KitInputsSamples.week, KitInputsSamples.today) }
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.OnClick))
            .assertCountEquals(0)
    }

    @Test
    fun `week strip - today selected is read as today and selected`() {
        var tapped: LocalDate? = null
        show {
            WeekStrip(
                days = KitInputsSamples.week,
                today = KitInputsSamples.today,
                modifier = Modifier.fillMaxWidth(),
                selected = KitInputsSamples.today,
                onDayClick = { tapped = it }
            )
        }
        composeRule.onNodeWithContentDescription("aujourd’hui, mardi 1er décembre, 1 séance")
            .assertIsSelected()
            .assertHasClickAction()
        // Ticket 082 : tout jour d'une bande interactive se choisit, même vide.
        composeRule.onNodeWithContentDescription("lundi 30 novembre, aucune séance").assertHasClickAction()
        assertEquals(null, tapped)
    }

    @Test
    fun `week strip - a week across two months reads each date in its month`() {
        val monday = LocalDate.parse("2026-12-28")
        val days = (0L until 7L).map { WeekStripDay(monday.plusDays(it), if (it == 4L) 1 else 0) }
        show { WeekStrip(days, today = LocalDate.parse("2026-12-31")) }
        composeRule.onNodeWithContentDescription("aujourd’hui, jeudi 31 décembre, aucune séance").assertExists()
        composeRule.onNodeWithContentDescription("vendredi 1er janvier, 1 séance").assertExists()
        composeRule.onNodeWithContentDescription("dimanche 3 janvier, aucune séance").assertExists()
        assertTrue(WeekStripModel.letter(LocalDate.parse("2027-01-03")) == "D")
    }
}

package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsProperties.SelectableGroup as SelectableGroupKey
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.fuel.testing.assertAccessible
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
 * Ticket 060 : sémantique et tailles du kit de saisie (CA1 à CA4). Les écrans repris aux tickets 063 à 079 gardent
 * leurs tests parce que ces composants exposent la même sémantique que les boutons radio, puces, boutons « − / + »
 * et `OutlinedTextField` qu'ils remplacent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class KitInputsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent { FuelTheme(darkTheme = dark) { Surface { content() } } }
    }

    // CA1 — ChoiceGroup

    @Test
    fun `choice group - options are radio buttons, selection follows the click`() {
        var picked by mutableStateOf(KitInputsSamples.Sport.Cycling)
        show {
            ChoiceGroup(
                KitInputsSamples.sports,
                picked,
                { picked = it },
                variant = ChoiceGroupVariant.Prominent
            )
        }
        composeRule.onNodeWithText("Vélo").assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        composeRule.onNodeWithText("Trail").assertIsNotSelected()

        composeRule.onNodeWithText("Trail").performClick()

        assertEquals(KitInputsSamples.Sport.Trail, picked)
        composeRule.onNodeWithText("Trail").assertIsSelected()
        composeRule.onNodeWithText("Vélo").assertIsNotSelected()
    }

    @Test
    fun `choice group - the container is a selectable group and options are at least 48 dp high`() {
        show { ChoiceGroup(KitInputsSamples.days, "tomorrow", {}, Modifier.fillMaxWidth()) }
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SelectableGroupKey)).onChildren().assertCountEquals(3)
        composeRule.onNodeWithText("Demain").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Aujourd'hui").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun `choice group - with an icon the option is 56 dp high`() {
        show { ChoiceGroup(KitInputsSamples.sports, KitInputsSamples.Sport.Running, {}, Modifier.fillMaxWidth()) }
        composeRule.onNodeWithText("Course à pied").assertHeightIsAtLeast(56.dp)
    }

    @Test
    fun `choice group - the selection is shown by a check mark, not only by color`() {
        // Une seule coche, dans l'option choisie ; elle suit la sélection.
        var picked by mutableStateOf("today")
        show { ChoiceGroup(KitInputsSamples.days, picked, { picked = it }) }
        val check = hasTestTag(ChoiceGroupDefaults.CHECK_TAG)
        composeRule.onAllNodes(check, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNode(
            isSelectable() and hasAnyDescendant(hasText("Aujourd'hui")) and hasAnyDescendant(check),
            useUnmergedTree = true
        )
            .assertExists()

        picked = "tomorrow"
        composeRule.waitForIdle()
        composeRule.onAllNodes(check, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNode(
            isSelectable() and hasAnyDescendant(hasText("Demain")) and hasAnyDescendant(check),
            useUnmergedTree = true
        )
            .assertExists()
    }

    @Test
    fun `choice group - a disabled option cannot be picked`() {
        var picked by mutableStateOf("today")
        show { ChoiceGroup(KitInputsSamples.days, picked, { picked = it }) }
        composeRule.onNodeWithText("Autre jour").assertIsNotEnabled().performClick()
        assertEquals("today", picked)
    }

    @Test
    fun `choice group - scrolling filters keep the same semantics`() {
        var picked by mutableStateOf("Tous")
        show { ChoiceGroup(KitInputsSamples.filters, picked, { picked = it }, layout = ChoiceGroupLayout.Scroll) }
        composeRule.onNodeWithText("Tous").assertIsSelected()
        composeRule.onNodeWithText("Vélo").performClick()
        composeRule.onNodeWithText("Vélo").assertIsSelected()
    }

    // CA2 — QuantityStepper

    @Composable
    private fun Stepper(initial: Int, onChange: (Int) -> Unit) {
        var count by remember { mutableIntStateOf(initial) }
        QuantityStepper(
            count = count,
            onDecrement = {
                count--
                onChange(count)
            },
            onIncrement = {
                count++
                onChange(count)
            },
            decrementDescription = "Retirer Gel 25 g",
            incrementDescription = "Ajouter Gel 25 g"
        )
    }

    @Test
    fun `stepper - one tap is plus or minus one, minus is disabled at zero`() {
        var last = -1
        show { Stepper(1) { last = it } }
        composeRule.onNodeWithText("× 1").assertExists()

        composeRule.onNodeWithContentDescription("Ajouter Gel 25 g").performClick()
        assertEquals(2, last)
        composeRule.onNodeWithText("× 2").assertExists()

        composeRule.onNodeWithContentDescription("Retirer Gel 25 g").performClick()
        composeRule.onNodeWithContentDescription("Retirer Gel 25 g").performClick()
        assertEquals(0, last)
        composeRule.onNodeWithContentDescription("Retirer Gel 25 g").assertIsNotEnabled()

        composeRule.onNodeWithContentDescription("Retirer Gel 25 g").performClick()
        assertEquals(0, last)
        composeRule.onNodeWithContentDescription("Ajouter Gel 25 g").assertIsEnabled()
    }

    @Test
    fun `stepper - a long press repeats until release`() {
        var last = 0
        show { Stepper(0) { last = it } }
        val plus = composeRule.onNodeWithContentDescription("Ajouter Gel 25 g")

        plus.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(
            QuantityStepperDefaults.REPEAT_DELAY_MS + 5 * QuantityStepperDefaults.REPEAT_INTERVAL_MS
        )
        plus.performTouchInput { up() }
        composeRule.waitForIdle()
        val afterRelease = last
        assertTrue("au moins 5 répétitions, obtenu $afterRelease", afterRelease >= 5)

        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals("plus rien après le relâcher", afterRelease, last)
    }

    @Test
    fun `stepper - a long press on minus stops at zero`() {
        var last = 3
        show { Stepper(3) { last = it } }
        val minus = composeRule.onNodeWithContentDescription("Retirer Gel 25 g")
        minus.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(3_000)
        minus.performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(0, last)
    }

    @Test
    fun `stepper - buttons are 48 by 48 dp with the description given by the screen`() {
        show { Stepper(2) {} }
        listOf("Retirer Gel 25 g", "Ajouter Gel 25 g").forEach {
            composeRule.onNodeWithContentDescription(it)
                .assertWidthIsEqualTo(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .assertHasClickAction()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        }
    }

    @Test
    fun `stepper - a bound error is written under the line`() {
        show {
            QuantityStepper(12, {
            }, {}, "Retirer Bidon", "Ajouter Bidon", incrementEnabled = false, error = "12 au plus")
        }
        composeRule.onNodeWithText("12 au plus").assertExists()
        composeRule.onNodeWithContentDescription("Ajouter Bidon").assertIsNotEnabled()
    }

    // CA3 — champs

    @Test
    fun `field - found by its label, takes the input, at least 56 dp high`() {
        var value by mutableStateOf("")
        show {
            FuelNumberField(value = value, onValueChange = { value = it }, label = "Poids", unit = "kg")
        }
        composeRule.onNodeWithText("Poids").assertHeightIsAtLeast(56.dp).performTextInput("72")
        assertEquals("72", value)
        composeRule.onNodeWithText("Poids").assertTextContains("72")
    }

    @Test
    fun `field - an error is a phrase, an icon and an error state`() {
        show {
            FuelNumberField(value = "400", onValueChange = {}, label = "Durée", error = "Entre 10 et 360 minutes")
        }
        composeRule.onNodeWithText("Durée")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, "Entre 10 et 360 minutes"))
        composeRule.onNodeWithText("Entre 10 et 360 minutes", substring = true).assertExists()
    }

    @Test
    fun `field - disabled field refuses the input`() {
        show { FuelTextField(value = "Gel", onValueChange = {}, label = "Nom", enabled = false) }
        composeRule.onNodeWithText("Nom").assertIsNotEnabled()
    }

    // CA4 — WeekStrip

    @Test
    fun `week strip - 7 days with their full description, today marked in words`() {
        show { WeekStrip(KitInputsSamples.week, KitInputsSamples.today) }
        val expected = listOf(
            "lundi 30 novembre, aucune séance",
            "aujourd’hui, mardi 1er décembre, 1 séance",
            "mercredi 2 décembre, 2 séances",
            "jeudi 3 décembre, aucune séance",
            "vendredi 4 décembre, 1 séance",
            "samedi 5 décembre, aucune séance",
            "dimanche 6 décembre, 1 séance"
        )
        expected.forEach { description ->
            composeRule.onNodeWithContentDescription(description)
                .assertWidthIsAtLeast(44.dp)
                .assertHeightIsAtLeast(52.dp)
                .assertHasNoClickAction()
        }
    }

    @Test
    fun `week strip - interactive, a tap on a day with sessions gives its date, targets at least 48 dp`() {
        var tapped: LocalDate? = null
        show {
            Column(Modifier.fillMaxWidth()) {
                WeekStrip(
                    days = KitInputsSamples.week,
                    today = KitInputsSamples.today,
                    selected = LocalDate.parse("2026-12-04"),
                    onDayClick = { tapped = it }
                )
            }
        }
        composeRule.onNodeWithContentDescription("mercredi 2 décembre, 2 séances")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(52.dp)
            .performClick()
        assertEquals(LocalDate.parse("2026-12-02"), tapped)
        composeRule.onNodeWithContentDescription("vendredi 4 décembre, 1 séance").assertIsSelected()
        // Ticket 082 : un jour vide se choisit aussi (la liste dit « Rien de prévu ce jour-là. »).
        composeRule.onNodeWithContentDescription(
            "jeudi 3 décembre, aucune séance"
        ).assertHasClickAction().performClick()
        assertEquals(LocalDate.parse("2026-12-03"), tapped)
    }

    @Test
    fun `catalogue passes the minimal accessibility audit, light and dark`() {
        var dark by mutableStateOf(false)
        composeRule.setContent { FuelTheme(darkTheme = dark) { Surface { KitInputsCatalog() } } }
        composeRule.assertAccessible("kit 060 clair", composeRule.density)
        dark = true
        composeRule.waitForIdle()
        composeRule.assertAccessible("kit 060 sombre", composeRule.density)
    }
}

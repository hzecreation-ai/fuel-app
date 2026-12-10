package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.ui.theme.LocalFuelPalette
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ticket 063 : ajouts au kit pour le bloc héros (descriptions de la paire d'actions, `SegmentedBlock`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class KitHomeHeroTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val host by lazy { KitTestHost(composeRule) }

    @Test
    fun `action pair descriptions replace the reading of ambiguous labels, the label stays findable`() {
        var primary = 0
        var secondary = 0
        host.show {
            ActionPair(
                primaryText = "Démarrer",
                onPrimary = { primary++ },
                primaryDescription = "Démarrer la séance : Vélo",
                secondaryText = "Voir le plan",
                onSecondary = { secondary++ },
                secondaryDescription = "Voir le plan : Vélo",
                placement = ActionPairPlacement.HeroBase
            )
        }

        composeRule.onNodeWithContentDescription("Démarrer la séance : Vélo").performClick()
        composeRule.onNodeWithContentDescription("Voir le plan : Vélo").performClick()
        composeRule.onNodeWithText("Démarrer").performClick()
        assertEquals(2, primary)
        assertEquals(1, secondary)
    }

    @Test
    fun `a ravito segmented block gives its content the amber content color`() {
        var content = Color.Unspecified
        var expected = Color.Unspecified
        host.show {
            expected = LocalFuelPalette.current.onTertiaryContainer
            SegmentedBlock(SegmentPosition.First, hero = true, tone = SegmentTone.Ravito) {
                content = LocalContentColor.current
                Text("Séance en cours · 1:12")
            }
        }

        composeRule.onNodeWithText("Séance en cours · 1:12").assertExists()
        assertEquals(expected, content)
    }
}

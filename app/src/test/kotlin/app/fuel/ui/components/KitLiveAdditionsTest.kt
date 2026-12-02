package app.fuel.ui.components

import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LiveSessionPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ajouts au kit du ticket 068 : variante `Neutral` et `NutrientBadge(showStateWord)`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class KitLiveAdditionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun badge(variant: NutrientBadgeVariant, state: GaugeState?, showStateWord: Boolean) {
        composeRule.setContent {
            FuelTheme {
                Surface {
                    NutrientBadge(
                        Nutrient.SODIUM,
                        variant = variant,
                        size = NutrientBadgeSize.XSmall,
                        state = state,
                        showName = false,
                        showStateWord = showStateWord
                    )
                }
            }
        }
    }

    @Test
    fun `state badge writes its state word by default`() {
        badge(NutrientBadgeVariant.State, GaugeState.Below, showStateWord = true)
        composeRule.onNodeWithText(text(R.string.gauge_state_below)).assertExists()
    }

    @Test
    fun `without its word the badge keeps the state icon`() {
        badge(NutrientBadgeVariant.State, GaugeState.InTarget, showStateWord = false)
        composeRule.onNodeWithText(text(R.string.gauge_state_in_target)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_in_target)).assertExists()
    }

    @Test
    fun `neutral badge shows a state icon without its color`() {
        badge(NutrientBadgeVariant.Neutral, GaugeState.Above, showStateWord = false)
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_above)).assertExists()
        val neutral = badgeColors(LiveSessionPalette, NutrientBadgeVariant.Neutral, GaugeState.Above)
        assertEquals(LiveSessionPalette.gaugeTrack, neutral.container)
        assertNotEquals(LiveSessionPalette.error, neutral.icon)
        assertEquals(neutral, badgeColors(LiveSessionPalette, NutrientBadgeVariant.Neutral, null))
    }

    @Test
    fun `neutral badge without state shows the nutrient pictogram`() {
        badge(NutrientBadgeVariant.Neutral, null, showStateWord = true)
        composeRule.onNodeWithContentDescription(text(R.string.gauge_state_above)).assertDoesNotExist()
    }
}

package app.fuel.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ajouts au kit du ticket 065 : `NutrientBadge(showName)`, `SegmentedBlock`, `SubScreen(floatingAction)`. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class KitResultAdditionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val carbs: String get() = RuntimeEnvironment.getApplication().getString(R.string.nutrient_name_carbs)

    private fun badge(fontScale: Float, showName: Boolean, value: String? = null) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme {
                    Surface {
                        NutrientBadge(
                            Nutrient.CARBS,
                            size = if (value != null) NutrientBadgeSize.Large else NutrientBadgeSize.XSmall,
                            value = value,
                            unit = value?.let { "g/h" },
                            showName = showName
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `badge shows the nutrient name by default`() {
        badge(1f, showName = true)
        composeRule.onNodeWithText(carbs).assertExists()
    }

    @Test
    fun `badge without name shows only the shape`() {
        badge(1f, showName = false)
        composeRule.onNodeWithText(carbs).assertDoesNotExist()
    }

    @Test
    fun `inline badge without name keeps its value`() {
        badge(2f, showName = false, value = "75")
        composeRule.onNodeWithText(carbs, substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("75", substring = true).assertExists()
    }

    @Test
    fun `segmented block shows its content`() {
        composeRule.setContent {
            FuelTheme { SegmentedGroup { SegmentedBlock(SegmentPosition.Single, hero = true) { Text("Totem") } } }
        }
        composeRule.onNodeWithText("Totem").assertExists()
    }

    @Test
    fun `floating action keeps the last content line above it and is clickable`() {
        var clicked = false
        composeRule.setContent {
            FuelTheme {
                SubScreen(
                    titleRes = R.string.result_title,
                    onBack = {},
                    floatingAction = { FuelButton("Action", onClick = { clicked = true }) }
                ) {
                    Column {
                        Spacer(Modifier.height(1200.dp))
                        Text("Dernière ligne")
                    }
                }
            }
        }
        composeRule.onNodeWithText("Dernière ligne").performScrollTo()
        val last = composeRule.onNodeWithText("Dernière ligne").getBoundsInRoot()
        val action = composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION).getBoundsInRoot()
        assertTrue("dernière ligne sous l'action", last.bottom <= action.top)
        composeRule.onNodeWithText("Action").performClick()
        assertTrue(clicked)
    }
}

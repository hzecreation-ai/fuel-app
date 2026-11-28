package app.fuel.ui

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.ui.theme.FuelTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Tests Compose exécutés sur la JVM via Robolectric. Libellés lus depuis les ressources : le test ne casse pas
// quand un texte change.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FuelAppTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Test
    fun firstLaunchShowsTheHealthDisclaimer() {
        composeRule.setContent { FuelTheme { FuelApp() } }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text(R.string.disclaimer_title)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.disclaimer_title)).assertIsDisplayed()
    }

    @Test
    fun startsOnHomeAndNavigatesBetweenTabs() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithText(text(R.string.home_title)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.tab_history)).performClick()
        composeRule.onNodeWithText(text(R.string.tab_history)).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.history_title)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.tab_products)).performClick()
        composeRule.onNodeWithText(text(R.string.products_title)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.tab_home)).performClick()
        composeRule.onNodeWithText(text(R.string.tab_home)).assertIsSelected()
    }

    @Test
    fun settingsOpensAboutWithTheDisclaimerAndGoesBack() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithText(text(R.string.tab_settings)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_units_summary)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_about)).performClick()

        composeRule.onNodeWithText(text(R.string.about_disclaimer_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.disclaimer_adults)).assertExists()
        composeRule.onNodeWithText(text(R.string.tab_settings)).assertIsSelected()

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_profile)).assertIsDisplayed()
    }
}

package app.fuel.ui

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.fuel.R
import app.fuel.testing.resetProductionProfile
import app.fuel.ui.theme.FuelTheme
import org.junit.Before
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

    // Ticket 020 : le DataStore du profil est partagé par toute la JVM de test ; on part d'un premier lancement.
    @Before
    fun startFromAFirstLaunch() = resetProductionProfile()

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
        // Ticket 016 : le titre de l'écran reprend « Historique » ; on vise l'onglet par son rôle.
        composeRule.onNode(hasText(text(R.string.tab_history)) and isSelectable()).assertIsSelected()
        waitForText(text(R.string.history_empty))
        composeRule.onNodeWithText(text(R.string.history_empty)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.tab_products)).performClick()
        composeRule.onNodeWithText(text(R.string.products_title)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.tab_home)).performClick()
        composeRule.onNodeWithText(text(R.string.tab_home)).assertIsSelected()
    }

    private fun waitForText(value: String) = composeRule.waitUntil(timeoutMillis = 5_000) {
        composeRule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun homeTabFromASubScreenReturnsToHome() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithText(text(R.string.home_new_session)).performClick()
        waitForText(text(R.string.session_title))
        composeRule.onNodeWithText(text(R.string.home_title)).assertDoesNotExist()

        // BUG-029 : sans modification, retour direct à la racine de l'onglet.
        composeRule.onNodeWithText(text(R.string.tab_home)).performClick()
        composeRule.onNodeWithText(text(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_title)).assertDoesNotExist()
    }

    @Test
    fun tabFromAnEditorWithChangesAsksBeforeLeaving() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.onNodeWithText(text(R.string.tab_products)).performClick()
        waitForText(text(R.string.products_add))
        composeRule.onNodeWithText(text(R.string.products_add)).performClick()
        // Ticket 029 : le type est choisi avant l'éditeur.
        composeRule.onNodeWithText(text(R.string.product_type_other)).performScrollTo().performClick()
        waitForText(text(R.string.product_name))
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("X")

        // Annuler : l'éditeur reste affiché.
        composeRule.onNodeWithText(text(R.string.tab_home)).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_title)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.product_name)).assertIsDisplayed()

        // Continuer : accueil ; l'éditeur abandonné n'est pas restauré en revenant sur Produits.
        composeRule.onNodeWithText(text(R.string.tab_home)).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_continue)).performClick()
        composeRule.onNodeWithText(text(R.string.home_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.tab_products)).performClick()
        waitForText(text(R.string.products_add))
        composeRule.onNodeWithText(text(R.string.product_name)).assertDoesNotExist()
    }

    @Test
    fun productsTabFromAnEditorWithChangesReturnsToTheListAfterConfirmation() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.onNodeWithText(text(R.string.tab_products)).performClick()
        waitForText(text(R.string.products_add))
        composeRule.onNodeWithText(text(R.string.products_add)).performClick()
        // Ticket 029 : le type est choisi avant l'éditeur.
        composeRule.onNodeWithText(text(R.string.product_type_other)).performScrollTo().performClick()
        waitForText(text(R.string.product_name))
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("X")

        composeRule.onNodeWithText(text(R.string.tab_products)).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_continue)).performClick()
        waitForText(text(R.string.products_add))
        composeRule.onNodeWithText(text(R.string.product_name)).assertDoesNotExist()
    }

    @Test
    fun settingsOpensAboutWithTheDisclaimerAndGoesBack() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithText(text(R.string.tab_settings)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_units_summary)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.settings_about)).performScrollTo().performClick()

        composeRule.onNodeWithText(text(R.string.about_disclaimer_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.disclaimer_adults)).assertExists()
        composeRule.onNodeWithText(text(R.string.tab_settings)).assertIsSelected()

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_profile)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsOpensTheMethodPageAndGoesBack() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithText(text(R.string.tab_settings)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_method)).performScrollTo().performClick()

        // Ticket 019 : la page s'ouvre dans l'onglet Réglages.
        composeRule.onNodeWithText(text(R.string.method_cycling_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.tab_settings)).assertIsSelected()

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_method_summary)).performScrollTo().assertIsDisplayed()
    }
}

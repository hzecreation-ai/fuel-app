package app.fuel.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import app.fuel.R
import app.fuel.feature.home.HomeTestTags
import app.fuel.testing.RealAppRule
import app.fuel.testing.resetProductionProfile
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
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
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int) = RuntimeEnvironment.getApplication().getString(id)

    // Ticket 020 : le DataStore du profil est partagé par toute la JVM de test ; on part d'un premier lancement.
    @Before
    fun startFromAFirstLaunch() = resetProductionProfile()

    @Test
    fun firstLaunchShowsTheHealthDisclaimer() {
        composeRule.setContent { FuelTheme { FuelApp() } }

        composeRule.waitFor {
            composeRule.onAllNodesWithText(text(R.string.disclaimer_title)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(text(R.string.disclaimer_title)).assertIsDisplayed()
    }

    @Test
    fun startsOnHomeAndNavigatesBetweenTabs() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithTag(HomeTestTags.HEADLINE).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.tab_history)).performClick()
        // Ticket 016 : le titre de l'écran reprend « Historique » ; on vise l'onglet par son rôle.
        composeRule.onNode(hasText(text(R.string.tab_history)) and isSelectable()).assertIsSelected()
        composeRule.waitForText(text(R.string.history_j_empty))
        composeRule.onNodeWithText(text(R.string.history_j_empty)).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.tab_products)).performClick()
        // Ticket 073 : le titre « Produits » reprend le libellé de l'onglet ; on vise le titre par son rôle.
        composeRule.onNode(hasText(text(R.string.products_title)) and isHeading()).assertIsDisplayed()

        composeRule.onNodeWithText(text(R.string.tab_home)).performClick()
        composeRule.onNodeWithText(text(R.string.tab_home)).assertIsSelected()
    }

    /**
     * Élément d'une liste d'écran racine : `performScrollTo` le rend visible au plus juste, parfois sous la barre
     * flottante (ticket 062) qui recevrait l'appui ; on déclenche donc son action de clic.
     */
    private fun clickInList(label: String) {
        composeRule.onNodeWithText(label).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun plusOnHomeOpensNewSessionWithoutTabBarAndBackReturnsHome() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        // Ticket 062 : « + » de la barre flottante (remplace le bouton « Nouvelle séance » de l'accueil).
        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.waitForText(text(R.string.session_title))
        composeRule.onNodeWithTag(HomeTestTags.HEADLINE).assertDoesNotExist()
        composeRule.onNode(hasText(text(R.string.tab_home)) and isSelectable()).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithTag(HomeTestTags.HEADLINE).assertIsDisplayed()
        composeRule.onNode(hasText(text(R.string.tab_home)) and isSelectable()).assertIsSelected()
    }

    @Test
    fun plusOnProductsOpensTheTypeChoiceThenTheEditor() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.onNodeWithText(text(R.string.tab_products)).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        // Liste chargée (base neuve : ligne « Crée ton premier produit ») avant le « + » : sinon les modèles arrivent
        // pendant que le choix du type est ouvert, ajoutent une ligne sous chaque type et déplacent « Autre » entre
        // `performScrollTo` et l'appui, qui tombe à côté (test instable en suite complète, constaté avec BUG-126).
        composeRule.waitForText(text(R.string.products_empty_own))

        // Ticket 062 (Q10) : dans l'onglet Produits, le « + » ajoute un produit (choix du type d'abord, ticket 029).
        composeRule.onNodeWithContentDescription(text(R.string.nav_add_product)).performClick()
        composeRule.onNodeWithText(text(R.string.product_type_other)).performScrollTo().performClick()
        composeRule.waitForText(text(R.string.product_name))
        composeRule.onNode(hasText(text(R.string.tab_products)) and isSelectable()).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        composeRule.onNode(hasText(text(R.string.tab_products)) and isSelectable()).assertIsSelected()
        // Le choix du type ne se rouvre pas tout seul au retour sur la liste.
        composeRule.onNodeWithText(text(R.string.product_type_choice_title)).assertDoesNotExist()
    }

    @Test
    fun settingsOpensAboutWithTheDisclaimerAndGoesBack() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithText(text(R.string.tab_settings)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_units_summary)).performScrollTo().assertIsDisplayed()
        clickInList(text(R.string.settings_about))

        composeRule.onNodeWithText(text(R.string.about_disclaimer_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.disclaimer_adults)).assertExists()
        // Ticket 062 : pas de barre d'onglets sur un sous-écran.
        composeRule.onNodeWithText(text(R.string.tab_settings)).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_profile)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsOpensTheMethodPageAndGoesBack() {
        composeRule.setContent { FuelTheme { MainScaffold() } }

        composeRule.onNodeWithText(text(R.string.tab_settings)).performClick()
        clickInList(text(R.string.settings_method))

        // Ticket 019 : la page s'ouvre dans l'onglet Réglages.
        composeRule.onNodeWithText(text(R.string.method_cycling_title)).performScrollTo().assertIsDisplayed()
        // Ticket 062 : pas de barre d'onglets sur un sous-écran.
        composeRule.onNodeWithText(text(R.string.tab_settings)).assertDoesNotExist()

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.settings_method_summary)).performScrollTo().assertIsDisplayed()
    }
}

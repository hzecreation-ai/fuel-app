package app.fuel.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * BUG-055, de bout en bout (appli réelle, `MainScaffold`, Robolectric) : onglets de la barre du bas après
 * « Dupliquer » dans l'éditeur de produit (copie enregistrée ou non, rotation, autres onglets).
 *
 * Base : celle du conteneur de l'appli (`MainScaffold` lit `FuelApplication.container`), neuve à chaque test
 * (Robolectric recrée l'application et son dossier de données). Aucun ViewModel n'est créé hors de l'écran ni
 * de base fermée par le test : rien à arrêter avant fermeture (règle BUG-036).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ProductDuplicateNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val products get() = app.container.data.productRepository

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val copyName = "$PRODUCT (copie)"

    @Before
    fun addPersonalProduct() {
        runBlocking { products.add(ProductEntity(name = PRODUCT, type = ProductType.GEL, carbsG = 25.0)) }
    }

    private fun waitUntil(condition: () -> Boolean) = composeRule.waitUntil(timeoutMillis = 10_000, condition)

    private fun waitForText(value: String) =
        waitUntil { composeRule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNoText(value: String) =
        waitUntil { composeRule.onAllNodesWithText(value).fetchSemanticsNodes().isEmpty() }

    private fun ownProductNames() = runBlocking { products.products.first().filter { !it.isBuiltIn }.map { it.name } }

    private fun tab(id: Int) = composeRule.onNode(hasText(text(id)) and isSelectable())

    private fun showProducts() {
        tab(R.string.tab_products).performClick()
        waitForText(PRODUCT)
    }

    /** Produits → produit personnel → « Dupliquer » : l'éditeur passe en création de la copie. */
    private fun openAndDuplicate() {
        showProducts()
        composeRule.onNodeWithText(PRODUCT).performScrollTo().performClick()
        waitForText(text(R.string.product_edit_title))
        composeRule.onNodeWithText(text(R.string.product_duplicate)).performScrollTo().performClick()
        waitForText(text(R.string.product_copy_title, PRODUCT))
    }

    /** « Créer le produit » : la copie est enregistrée et l'éditeur se ferme sur la liste. */
    private fun saveCopy() {
        composeRule.onNodeWithText(text(R.string.product_create)).performScrollTo().performClick()
        // Ticket 052 : la copie part sans stock ⇒ rappel, « Continuer » enregistre.
        composeRule.onNodeWithText(text(R.string.product_stock_reminder_continue)).performClick()
        waitForText(text(R.string.products_title))
        waitForNoText(text(R.string.product_copy_title, PRODUCT))
        assertEquals(listOf(PRODUCT, copyName).sorted(), ownProductNames().sorted())
    }

    private fun assertHome() {
        waitForText(text(R.string.home_title))
        composeRule.onNodeWithText(text(R.string.home_title)).assertIsDisplayed()
        tab(R.string.tab_home).assertIsSelected()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_title)).assertDoesNotExist()
    }

    @Test
    fun `duplicate, save the copy, then home tab - home is shown`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        saveCopy()

        tab(R.string.tab_home).performClick()

        assertHome()
    }

    @Test
    fun `duplicate without change, then home tab - home directly, the copy is kept in the products tab`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()

        // Copie non modifiée : simple consultation, pas de confirmation (ticket 027) ; la pile Produits est gardée.
        tab(R.string.tab_home).performClick()
        assertHome()
        assertEquals(listOf(PRODUCT), ownProductNames())

        tab(R.string.tab_products).performClick()
        waitForText(text(R.string.product_copy_title, PRODUCT))
        // Onglet courant retouché depuis l'éditeur : retour à la liste, puis Accueil.
        tab(R.string.tab_products).performClick()
        waitForText(text(R.string.products_title))
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `duplicate and edit, then home tab - dialog, cancel stays, continue goes home`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        composeRule.onNodeWithText(text(R.string.product_name)).performScrollTo().performTextInput("X")

        tab(R.string.tab_home).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_title)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.product_copy_title, PRODUCT)).assertIsDisplayed()

        tab(R.string.tab_home).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_continue)).performClick()
        assertHome()
        assertEquals(listOf(PRODUCT), ownProductNames())

        // La copie abandonnée n'est pas restaurée ; Accueil marche encore ensuite.
        showProducts()
        composeRule.onNodeWithText(text(R.string.product_copy_title, PRODUCT)).assertDoesNotExist()
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `copy saved, then a product reopened and closed - home tab still goes home`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        saveCopy()

        // La copie, puis l'original : ouverts puis fermés par la flèche de retour, sans modification.
        listOf(copyName, PRODUCT).forEach { name ->
            composeRule.onNodeWithText(name).performScrollTo().performClick()
            waitForText(text(R.string.product_edit_title))
            composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
            waitForNoText(text(R.string.product_edit_title))
        }

        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `copy saved then reopened, home tab from the editor - home is shown`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        saveCopy()
        composeRule.onNodeWithText(copyName).performScrollTo().performClick()
        waitForText(text(R.string.product_edit_title))

        tab(R.string.tab_home).performClick()

        assertHome()
    }

    @Test
    fun `after a duplicate, history and settings tabs work, then home`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        saveCopy()

        tab(R.string.tab_history).performClick()
        waitForText(text(R.string.history_empty))
        tab(R.string.tab_settings).performClick()
        waitForText(text(R.string.settings_profile))
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `duplicate and edit, then history tab - dialog, continue opens history, then home`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        composeRule.onNodeWithText(text(R.string.product_name)).performScrollTo().performTextInput("X")

        tab(R.string.tab_history).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_continue)).performClick()
        waitForText(text(R.string.history_empty))

        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `rotation after duplicate, then save and home tab - home is shown`() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()

        // Changement de configuration : composition recréée depuis l'état sauvegardé, ViewModels conservés.
        tester.emulateSavedInstanceStateRestore()
        waitForText(text(R.string.product_copy_title, PRODUCT))
        saveCopy()

        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `rotation after duplicate and edit - home tab still asks, continue goes home`() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        composeRule.onNodeWithText(text(R.string.product_name)).performScrollTo().performTextInput("X")

        tester.emulateSavedInstanceStateRestore()
        waitForText(text(R.string.product_copy_title, PRODUCT))

        tab(R.string.tab_home).performClick()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.leave_unsaved_continue)).performClick()
        assertHome()
    }

    @Test
    fun `rotation after the copy is saved - home tab goes home`() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        saveCopy()

        tester.emulateSavedInstanceStateRestore()
        waitForText(text(R.string.products_title))

        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `home sub-screen left for products, duplicate saved - home tab goes home at the first tap`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        // Sous-écran de l'accueil (« Nouvelle séance », sans modification) quitté par l'onglet Produits.
        composeRule.onNodeWithText(text(R.string.home_new_session)).performClick()
        waitForNoText(text(R.string.home_title))
        openAndDuplicate()
        saveCopy()

        // Décision du 30/11 : la pile de l'onglet Accueil n'est pas restaurée, l'accueil s'affiche dès le 1er appui.
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `home sub-screen left for products - home at the first tap, again after a return to products`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        composeRule.onNodeWithText(text(R.string.home_new_session)).performClick()
        waitForNoText(text(R.string.home_title))
        showProducts()

        tab(R.string.tab_home).performClick()
        assertHome()
        // L'onglet Produits garde sa pile : la liste revient, puis Accueil ramène encore à l'accueil.
        showProducts()
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `copy saved while the home tab is touched right after - home tab still works`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()

        // « Créer le produit », « Continuer » du rappel de stock (ticket 052) puis « Accueil » aussitôt, horloge Compose
        // arrêtée : l'écriture (fil de Room) se termine après l'appui, au plus près de la transition vers l'accueil
        // (moment exact non garanti sous Robolectric).
        composeRule.onNodeWithText(text(R.string.product_create)).performScrollTo().performClick()
        waitForText(text(R.string.product_stock_reminder_text))
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(text(R.string.product_stock_reminder_continue)).performClick()
        tab(R.string.tab_home).performClick()
        val deadline = System.currentTimeMillis() + 10_000
        while (ownProductNames().size < 2) {
            check(System.currentTimeMillis() < deadline) { "copie non enregistrée" }
            composeRule.mainClock.advanceTimeByFrame()
            Thread.sleep(5)
        }
        repeat(10) {
            composeRule.mainClock.advanceTimeByFrame()
            Thread.sleep(5)
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        tab(R.string.tab_home).performClick()
        assertHome()
        tab(R.string.tab_products).performClick()
        waitForText(copyName)
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    private companion object {
        const val PRODUCT = "Gel maison BUG055"
    }
}

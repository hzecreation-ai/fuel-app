package app.fuel.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.fuel.FuelApplication
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.feature.home.HomeTestTags
import app.fuel.feature.home.waitForHome
import app.fuel.testing.RealAppRule
import app.fuel.testing.assertHoldsFor
import app.fuel.testing.awaitCondition
import app.fuel.testing.waitForNoText
import app.fuel.testing.waitForText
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
 * BUG-055, de bout en bout (appli réelle, `MainScaffold`, Robolectric), revu au ticket 062 (pas de barre d'onglets sur
 * l'éditeur, sortie par le retour) : onglets de la barre flottante après
 * « Dupliquer » dans l'éditeur de produit (copie enregistrée ou non, rotation, autres onglets).
 *
 * Base : celle du conteneur de l'appli (`MainScaffold` lit `FuelApplication.container`), neuve à chaque test
 * (Robolectric recrée l'application et son dossier de données). Aucun ViewModel n'est créé hors de l'écran ni
 * de base fermée par le test : rien à arrêter avant fermeture (règle BUG-036).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ProductDuplicateNavigationTest {
    @get:Rule(order = 0)
    val realApp = RealAppRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication() as FuelApplication
    private val products get() = app.container.data.productRepository

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val copyName = "$PRODUCT (copie)"

    @Before
    fun addPersonalProduct() {
        runBlocking { products.add(ProductEntity(name = PRODUCT, type = ProductType.GEL, carbsG = 25.0)) }
    }

    private fun ownProductNames() = runBlocking { products.products.first().filter { !it.isBuiltIn }.map { it.name } }

    private fun tab(id: Int) = composeRule.onNode(hasText(text(id)) and isSelectable())

    private fun showProducts() {
        tab(R.string.tab_products).performClick()
        composeRule.waitForText(PRODUCT)
    }

    /** Produits → produit personnel → « Dupliquer » : l'éditeur passe en création de la copie. */
    private fun openAndDuplicate() {
        showProducts()
        composeRule.onNodeWithText(PRODUCT).performScrollTo().performClick()
        composeRule.waitForText(text(R.string.product_edit_title))
        composeRule.onNodeWithText(text(R.string.product_duplicate)).performScrollTo().performClick()
        composeRule.waitForText(text(R.string.product_copy_title, PRODUCT))
    }

    /** « Créer le produit » : la copie est enregistrée et l'éditeur se ferme sur la liste. */
    private fun saveCopy() {
        composeRule.onNodeWithText(text(R.string.product_create)).performClick()
        // Ticket 052 : la copie part sans stock ⇒ rappel, « Continuer » enregistre.
        composeRule.onNodeWithText(text(R.string.product_stock_reminder_continue)).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        composeRule.waitForNoText(text(R.string.product_copy_title, PRODUCT))
        assertEquals(listOf(PRODUCT, copyName).sorted(), ownProductNames().sorted())
    }

    private fun assertHome() {
        composeRule.waitForHome()
        composeRule.onNodeWithTag(HomeTestTags.HEADLINE).assertIsDisplayed()
        tab(R.string.tab_home).assertIsSelected()
    }

    private fun back() {
        composeRule.waitForIdle()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    /** Ticket 062 : l'éditeur n'a pas de barre d'onglets ; on en sort par le retour. */
    private fun assertNoTabBar() {
        assertEquals(
            0,
            composeRule.onAllNodes(hasText(text(R.string.tab_home)) and isSelectable()).fetchSemanticsNodes().size
        )
    }

    @Test
    fun `duplicate, save the copy, then home tab - home is shown`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        assertNoTabBar()
        saveCopy()

        tab(R.string.tab_home).performClick()

        assertHome()
    }

    @Test
    fun `duplicate without change, back - list directly, then home and products show the list`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()

        // Copie non modifiée : simple consultation, pas de confirmation (ticket 027).
        back()
        composeRule.waitForNoText(text(R.string.product_copy_title, PRODUCT))
        composeRule.waitForText(text(R.string.products_intro))
        assertEquals(listOf(PRODUCT), ownProductNames())

        tab(R.string.tab_home).performClick()
        assertHome()
        tab(R.string.tab_products).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        composeRule.onNodeWithText(text(R.string.product_copy_title, PRODUCT)).assertDoesNotExist()
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    /** Ticket 062, CA5 : la protection de l'éditeur au retour est inchangée. */
    @Test
    fun `duplicate and edit, then back - dialog, cancel stays, abandon returns to the list, then home`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        composeRule.onNodeWithText(text(R.string.product_name)).performScrollTo().performTextInput("X")

        back()
        composeRule.onNodeWithText(text(R.string.product_unsaved_title)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.product_cancel)).onLast().performClick()
        composeRule.onNodeWithText(text(R.string.product_unsaved_title)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.product_copy_title, PRODUCT)).assertIsDisplayed()

        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.product_unsaved_discard)).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        assertEquals(listOf(PRODUCT), ownProductNames())

        tab(R.string.tab_home).performClick()
        assertHome()
        showProducts()
        composeRule.onNodeWithText(text(R.string.product_copy_title, PRODUCT)).assertDoesNotExist()
    }

    @Test
    fun `copy saved, then a product reopened and closed - home tab still goes home`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        saveCopy()

        // La copie, puis l'original : ouverts puis fermés par la flèche de retour, sans modification.
        listOf(copyName, PRODUCT).forEach { name ->
            composeRule.onNodeWithText(name).performScrollTo().performClick()
            composeRule.waitForText(text(R.string.product_edit_title))
            assertNoTabBar()
            composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
            composeRule.waitForNoText(text(R.string.product_edit_title))
        }

        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `after a duplicate, history and settings tabs work, then home`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        saveCopy()

        tab(R.string.tab_history).performClick()
        composeRule.waitForText(text(R.string.history_j_empty))
        tab(R.string.tab_settings).performClick()
        composeRule.waitForText(text(R.string.settings_profile))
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
        composeRule.waitForText(text(R.string.product_copy_title, PRODUCT))
        assertNoTabBar()
        saveCopy()

        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `rotation after duplicate and edit - back still asks, abandon returns to the list`() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        composeRule.onNodeWithText(text(R.string.product_name)).performScrollTo().performTextInput("X")

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForText(text(R.string.product_copy_title, PRODUCT))

        back()
        composeRule.onNodeWithText(text(R.string.product_unsaved_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.product_unsaved_discard)).performClick()
        composeRule.waitForText(text(R.string.products_intro))
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `rotation after the copy is saved - home tab goes home`() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()
        saveCopy()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForText(text(R.string.products_intro))

        tab(R.string.tab_home).performClick()
        assertHome()
    }

    @Test
    fun `new session opened by plus then closed, duplicate saved - home tab goes home at the first tap`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        // Sous-écran de l'accueil (« Nouvelle séance » par le « + », sans modification), fermé par le retour.
        composeRule.onNodeWithContentDescription(text(R.string.home_add)).performClick()
        composeRule.waitForHome(present = false)
        back()
        assertHome()
        openAndDuplicate()
        saveCopy()

        // Décision du 30/11 : la pile de l'onglet Accueil n'est pas restaurée, l'accueil s'affiche dès le 1er appui.
        tab(R.string.tab_home).performClick()
        assertHome()
        // L'onglet Produits garde sa racine : la liste revient, puis Accueil ramène encore à l'accueil.
        showProducts()
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    /**
     * BUG-055 revu au ticket 062 : le retour système touché aussitôt après « Continuer » (écriture en cours) ferme
     * l'éditeur ; l'enregistrement qui finit ensuite ne dépile rien de plus (`popIfCurrent`) : la liste des produits
     * reste affichée, pas l'accueil.
     */
    @Test
    fun `copy saved while back is pressed right after - the products list stays, home tab still works`() {
        composeRule.setContent { FuelTheme { MainScaffold() } }
        openAndDuplicate()

        composeRule.onNodeWithText(text(R.string.product_create)).performClick()
        composeRule.waitForText(text(R.string.product_stock_reminder_text))
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(text(R.string.product_stock_reminder_continue)).performClick()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        // Image par image (horloge de Compose arrêtée) : la copie s'enregistre, puis la fin de l'enregistrement a
        // 50 ms pour revenir sur le fil principal sans créer de seconde copie.
        val nextFrame = { composeRule.mainClock.advanceTimeByFrame() }
        awaitCondition("copie enregistrée", between = nextFrame) { ownProductNames().size >= 2 }
        assertHoldsFor("une seule copie", durationMillis = 50, between = nextFrame) { ownProductNames().size == 2 }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.waitForText(copyName)
        tab(R.string.tab_products).assertIsSelected()
        tab(R.string.tab_home).performClick()
        assertHome()
        tab(R.string.tab_products).performClick()
        composeRule.waitForText(copyName)
        tab(R.string.tab_home).performClick()
        assertHome()
    }

    private companion object {
        const val PRODUCT = "Gel maison BUG055"
    }
}

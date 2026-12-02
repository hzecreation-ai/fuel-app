package app.fuel.feature.products

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.repository.ProductRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.ui.theme.FuelTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** Écrans de la bibliothèque (Compose sur Robolectric) : liste, favoris, création, suppression confirmée. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductsScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var repository: ProductRepository
    private val viewModels = ViewModelTracker()

    private fun editor(
        productId: Long? = null,
        copyFromId: Long? = null,
        savedState: SavedStateHandle = SavedStateHandle(),
        type: ProductType? = null
    ) = viewModels.track(ProductEditorViewModel(repository, productId, copyFromId, savedState, type))

    private fun list() = viewModels.track(ProductListViewModel(repository))

    // Sans argument : getString(id) (un « % » dans le texte ne passe pas par le formatage).
    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        repository = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun waitForText(value: String) = composeRule.waitUntil(timeoutMillis = 5_000) {
        composeRule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()
    }

    /** Ticket 029, CA1 et CA2 : section « Modèles » à part, sans étoile ; les favoris ne concernent que mes produits. */
    @Test
    fun `list shows models apart, without star, and toggles a favorite on own products`() {
        val viewModel = list()
        composeRule.setContent { FuelTheme { ProductListRoute(viewModel, onAdd = { _, _ -> }, onOpen = {}) } }

        composeRule.waitUntil(timeoutMillis = 5_000) { viewModel.state.value.loaded }
        val list = composeRule.onNodeWithTag(PRODUCT_LIST_TAG)
        list.performScrollToNode(hasText(text(R.string.products_empty_own)))
        composeRule.onNodeWithText(text(R.string.products_empty_own)).assertIsDisplayed()
        listOf(
            text(R.string.products_section_builtin),
            "Gel 25 g",
            "Barre 40 g",
            "Bidon 500 mL boisson 60 g/L",
            "Pastille de sel 200 mg"
        ).forEach {
            list.performScrollToNode(hasText(it))
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
        // Pas d'étoile sur un modèle.
        listOf(R.string.products_favorite_add, R.string.products_favorite_remove).forEach {
            val modelStar = text(it, "Barre 40 g")
            assertTrue(composeRule.onAllNodes(hasContentDescription(modelStar)).fetchSemanticsNodes().isEmpty())
        }

        runBlocking { repository.add(ProductEntity(name = "Ma barre", type = ProductType.BAR, carbsG = 38.0)) }
        // Ticket 073, CA1 : la description dit l'action selon l'état ; la bascule porte aussi l'état.
        val add = text(R.string.products_favorite_add, "Ma barre")
        val remove = text(R.string.products_favorite_remove, "Ma barre")
        composeRule.waitUntil(timeoutMillis = 5_000) { viewModel.state.value.own.isNotEmpty() }
        list.performScrollToNode(hasContentDescription(add))
        composeRule.onNodeWithContentDescription(add).assertIsOff().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { viewModel.state.value.favorites.isNotEmpty() }
        list.performScrollToNode(hasText(text(R.string.products_section_favorites)))
        composeRule.onNodeWithText(text(R.string.products_section_favorites)).assertIsDisplayed()
        list.performScrollToNode(hasContentDescription(remove))
        composeRule.onNodeWithContentDescription(remove).assertIsOn()
        assertTrue(composeRule.onAllNodes(hasContentDescription(add)).fetchSemanticsNodes().isEmpty())
        assertEquals(listOf("Ma barre"), runBlocking { repository.favorites.first() }.map { it.name })
    }

    /**
     * Ticket 029, CA3 : ajouter un produit demande d'abord le type, puis part du modèle de ce type. Ticket 073 : sans
     * barre (écran seul), on passe par la ligne « Crée ton premier produit » (le bouton « Ajouter un produit » est
     * retiré au profit du « + » de la barre, testé dans `FuelAppTest`).
     */
    @Test
    fun `adding a product asks for its type first and passes the model of that type`() {
        val viewModel = list()
        var picked: Pair<ProductType, ProductEntity?>? = null
        composeRule.setContent {
            FuelTheme { ProductListRoute(viewModel, onAdd = { type, model -> picked = type to model }, onOpen = {}) }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { viewModel.state.value.loaded }
        composeRule.onNodeWithText(text(R.string.products_empty_own)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_type_choice_title)).assertIsDisplayed()
        PRODUCT_TYPES.forEach { composeRule.onNodeWithText(text(it.labelRes())).performScrollTo().assertExists() }
        composeRule.onNodeWithText(text(R.string.product_type_drink)).performScrollTo().performClick()
        assertEquals(ProductType.DRINK, picked!!.first)
        assertEquals("Bidon 500 mL boisson 60 g/L", picked!!.second!!.name)

        composeRule.onNodeWithText(text(R.string.products_empty_own)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_type_other)).performScrollTo().performClick()
        assertEquals(ProductType.OTHER to null, picked)
    }

    /** Ticket 029, CA3 : une pastille de sel ne montre que le sodium (pas de glucides, de volume ni de ratio). */
    @Test
    fun `a salt tablet shows the sodium only`() {
        val viewModel = editor(type = ProductType.SALT_TABLET)
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }

        waitForText(text(R.string.product_sodium_required))
        listOf(R.string.product_carbs, R.string.product_volume, R.string.product_ratio, R.string.product_caffeine)
            .forEach { assertTrue(composeRule.onAllNodesWithText(text(it)).fetchSemanticsNodes().isEmpty()) }
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Mes pastilles")
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        // Sodium obligatoire.
        composeRule.onNodeWithText(text(R.string.product_error_required)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.product_sodium_required)).performScrollTo().performTextInput("215")
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        // Ticket 052 : stock laissé vide à la création ⇒ rappel, « Continuer » enregistre.
        composeRule.onNodeWithText(text(R.string.product_stock_reminder_continue)).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { exited }
        val saved = runBlocking { repository.products.first() }.single { !it.isBuiltIn }
        assertEquals(ProductType.SALT_TABLET, saved.type)
        assertEquals(0.0, saved.carbsG, 0.0)
        assertEquals(215.0, saved.sodiumMg!!, 0.0)
    }

    /** Ticket 029, CA3 : boisson saisie en g/L et mg/L, enregistrée par contenant. */
    @Test
    fun `a drink entered per liter is saved per container`() {
        val viewModel = editor(type = ProductType.DRINK)
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }

        waitForText(text(R.string.product_basis_per_liter))
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Iso maison")
        composeRule.onNodeWithText(text(R.string.product_volume_drink)).performScrollTo().performTextInput("750")
        composeRule.onNodeWithText(text(R.string.product_basis_per_liter)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_carbs_per_liter)).performScrollTo().performTextInput("60")
        composeRule.onNodeWithText(text(R.string.product_sodium_per_liter)).performScrollTo().performTextInput("800")
        composeRule.onNodeWithText(text(R.string.product_per_container_preview, "45", "600")).performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { exited }
        val saved = runBlocking { repository.products.first() }.single { !it.isBuiltIn }
        assertEquals(45.0, saved.carbsG, 0.0)
        assertEquals(600.0, saved.sodiumMg!!, 0.0)
        assertEquals(750.0, saved.volumeMl!!, 0.0)
    }

    @Test
    fun `my products title is hidden when all of them are favorites`() {
        runBlocking {
            repository.add(ProductEntity(name = "Perso", type = ProductType.GEL, carbsG = 20.0, isFavorite = true))
        }
        val viewModel = list()
        composeRule.setContent { FuelTheme { ProductListRoute(viewModel, onAdd = { _, _ -> }, onOpen = {}) } }

        composeRule.waitUntil(timeoutMillis = 5_000) { viewModel.state.value.loaded }
        composeRule.onNodeWithTag(PRODUCT_LIST_TAG).performScrollToNode(hasText("Perso"))
        assertTrue(composeRule.onAllNodesWithText(text(R.string.products_section_own)).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText(text(R.string.products_empty_own)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `a drink without volume flags the volume field after a save attempt`() {
        val viewModel = editor(savedState = SavedStateHandle())
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = {}) } }

        waitForText(text(R.string.product_name))
        // Rien en rouge à l'ouverture (BUG-017).
        assertTrue(composeRule.onAllNodesWithText(text(R.string.product_fix_errors)).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Iso")
        composeRule.onNodeWithText(text(R.string.product_type_drink)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_carbs_per_container)).performScrollTo().performTextInput("40")
        // Boisson : libellé sans « facultatif ».
        composeRule.onNodeWithText(text(R.string.product_volume_drink)).performScrollTo().assertExists()
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()

        composeRule.onNodeWithText(text(R.string.product_error_volume_drink)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.product_fix_errors)).assertExists()
        assertTrue(runBlocking { repository.products.first() }.all { it.isBuiltIn })
    }

    @Test
    fun `creating a product with a decimal comma`() {
        val viewModel = editor(savedState = SavedStateHandle())
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }

        waitForText(text(R.string.product_name))
        composeRule.onNodeWithText(text(R.string.product_name)).performTextInput("Boisson iso")
        composeRule.onNodeWithText(text(R.string.product_type_drink)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_carbs_per_container)).performScrollTo().performTextInput("40")
        composeRule.onNodeWithText(text(R.string.product_volume_drink)).performScrollTo().performTextInput("500")
        composeRule.onNodeWithText(
            text(R.string.product_sodium_per_container)
        ).performScrollTo().performTextInput("abc")
        composeRule.onNodeWithText(text(R.string.product_error_number)).assertExists()
        // Saisie invalide : « Enregistrer » ne ferme pas l'écran.
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(!exited)
        composeRule.onNodeWithText("abc").performTextReplacement("350,5")
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().assertIsEnabled().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) { exited }
        val saved = runBlocking { repository.products.first() }.single { !it.isBuiltIn }
        assertEquals("Boisson iso", saved.name)
        assertEquals(ProductType.DRINK, saved.type)
        assertEquals(350.5, saved.sodiumMg!!, 0.0)
        assertEquals(500.0, saved.volumeMl!!, 0.0)
    }

    @Test
    fun `deleting asks for confirmation`() {
        val id =
            runBlocking { repository.add(ProductEntity(name = "Barre perso", type = ProductType.BAR, carbsG = 35.0)) }
        val viewModel = editor(productId = id, savedState = SavedStateHandle())
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }

        waitForText("Barre perso")
        composeRule.onNodeWithText(text(R.string.product_delete)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_delete_title, "Barre perso")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.product_delete_text)).assertIsDisplayed()

        // Annuler : rien n'est supprimé.
        composeRule.onNodeWithText(text(R.string.product_cancel)).performClick()
        assertTrue(runBlocking { repository.products.first() }.any { it.id == id })

        composeRule.onNodeWithText(text(R.string.product_delete)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_delete_confirm)).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { exited }
        assertTrue(runBlocking { repository.products.first() }.none { it.id == id })
    }

    @Test
    fun `a generic product opens as a copy, without delete button`() {
        val gel = runBlocking { repository.products.first() }.first { it.name == "Gel 25 g" }
        val viewModel = editor(productId = gel.id, savedState = SavedStateHandle())
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = {}) } }

        waitForText(text(R.string.product_copy_info))
        // Ticket 027, CA2 et CA4 : titre, nom de copie à renommer, bouton « Créer le produit ».
        composeRule.onNodeWithText(text(R.string.product_copy_title, "Gel 25 g")).assertIsDisplayed()
        composeRule.onNodeWithText("Gel 25 g (copie)").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.product_name_help_copy)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.product_create)).performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText(text(R.string.product_delete)).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText(text(R.string.product_duplicate)).fetchSemanticsNodes().isEmpty())

        // CA3 : nom déjà pris ⇒ avertissement sur le champ Nom.
        composeRule.onNodeWithText("Gel 25 g (copie)").performTextReplacement("Gel 25 g")
        waitForText(text(R.string.product_name_taken))
    }

    @Test
    fun `a personal product is edited in place, or duplicated into a new product (ticket 027 CA4)`() {
        val id =
            runBlocking { repository.add(ProductEntity(name = "Gel perso", type = ProductType.GEL, carbsG = 20.0)) }
        val viewModel = editor(productId = id, savedState = SavedStateHandle())
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }

        waitForText(text(R.string.product_edit_title))
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.product_duplicate)).performScrollTo().performClick()

        composeRule.onNodeWithText(text(R.string.product_copy_title, "Gel perso")).assertIsDisplayed()
        composeRule.onNodeWithText("Gel perso (copie)").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText(text(R.string.product_delete)).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText(text(R.string.product_create)).performScrollTo().performClick()
        // Ticket 052 : stock laissé vide à la création ⇒ rappel, « Continuer » enregistre.
        composeRule.onNodeWithText(text(R.string.product_stock_reminder_continue)).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { exited }
        assertEquals(text(R.string.product_created), ShadowToast.getTextOfLatestToast())
        assertEquals(2, runBlocking { repository.products.first() }.count { it.name.startsWith("Gel perso") })
    }

    @Test
    fun `saving an edited personal product says it was modified (ticket 027 CA4)`() {
        val id =
            runBlocking { repository.add(ProductEntity(name = "Gel perso", type = ProductType.GEL, carbsG = 20.0)) }
        val viewModel = editor(productId = id, savedState = SavedStateHandle())
        var exited = false
        composeRule.setContent { FuelTheme { ProductEditorRoute(viewModel, onExit = { exited = true }) } }

        waitForText(text(R.string.product_edit_title))
        composeRule.onNodeWithText(text(R.string.product_save)).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { exited }
        assertEquals(text(R.string.product_updated), ShadowToast.getTextOfLatestToast())
    }
}

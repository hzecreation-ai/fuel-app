package app.fuel.feature.products

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import androidx.compose.ui.unit.dp
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.testing.TestScreens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ticket 049 (CA2–CA3, CA6) : stock dans la liste, badges écrits, boutons rapides de l'éditeur (≥ 48 dp). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductStockScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun product(id: Long, name: String, stock: Double?, threshold: Double? = null, builtIn: Boolean = false) =
        ProductEntity(
            id = id,
            name = name,
            type = ProductType.GEL,
            carbsG = 25.0,
            isBuiltIn = builtIn,
            builtInKey = if (builtIn) "generic_$id" else null,
            stock = stock,
            stockAlertThreshold = threshold
        )

    @Test
    fun `the list shows the stock under each own product, with low and empty badges in words`() {
        val state = ProductListUiState.of(
            listOf(
                product(1, "Gel citron", stock = 12.0, threshold = 3.0),
                product(2, "Gel caféine", stock = 2.0, threshold = 3.0),
                product(3, "Barre amande", stock = 0.0),
                product(4, "Gel sans suivi", stock = null),
                product(5, "Gel moyen", stock = null, builtIn = true)
            )
        )
        composeRule.setContent {
            FuelTheme { ProductListContent(state, onAdd = { _, _ -> }, onOpen = {}, onFavoriteChange = { _, _ -> }) }
        }

        for (text in listOf("12 en stock", "2 en stock", "Stock bas", "0 en stock", "Épuisé")) {
            composeRule.onNodeWithTag(PRODUCT_LIST_TAG).performScrollToNode(hasText(text))
            composeRule.onNodeWithText(text).assertIsDisplayed()
        }
        // Un seul badge « Stock bas » : 12 est au-dessus du seuil de 3.
        assertEquals(1, composeRule.onAllNodesWithText("Stock bas").fetchSemanticsNodes().size)
    }

    @Test
    fun `no stock line for a product not tracked nor for a model, even a model with a stale stock`() {
        val state = ProductListUiState.of(
            listOf(
                product(4, "Gel sans suivi", stock = null, threshold = 2.0),
                product(5, "Gel moyen", stock = 3.0, builtIn = true)
            )
        )
        composeRule.setContent {
            FuelTheme { ProductListContent(state, onAdd = { _, _ -> }, onOpen = {}, onFavoriteChange = { _, _ -> }) }
        }
        composeRule.onNodeWithTag(PRODUCT_LIST_TAG).performScrollToNode(hasText("Gel moyen"))
        assertEquals(0, composeRule.onAllNodesWithText("en stock", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Stock bas").fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = TestScreens.DIALOG_WITH_FIELD) // piège du dialogue à champ (BUG-198)
    fun `quick buttons and the purchase dialog change the stock field`() {
        var form by mutableStateOf(ProductForm(name = "Gel", type = ProductType.GEL, carbsText = "25", stockText = "4"))
        composeRule.setContent {
            FuelTheme {
                ProductEditorContent(
                    state = ProductEditorUiState(mode = EditorMode.EDIT, form = form, savedForm = form),
                    onEdit = { transform -> form = transform(form) },
                    onSave = {},
                    onDuplicate = {},
                    onDelete = {},
                    onBack = {}
                )
            }
        }

        val plus = composeRule.onNodeWithContentDescription("Ajouter une unité au stock")
        plus.performScrollTo().assertHeightIsAtLeast(48.dp)
        plus.performClick()
        assertEquals("5", form.stockText)
        composeRule.onNodeWithContentDescription("Retirer une unité du stock").performClick()
        composeRule.onNodeWithContentDescription("Retirer une unité du stock").performClick()
        assertEquals("3", form.stockText)

        composeRule.onNodeWithContentDescription("Ajouter un achat au stock").performClick()
        composeRule.onNodeWithText("Quantité reçue").performTextInput("24")
        composeRule.onNodeWithText("Ajouter").performClick()
        assertEquals("27", form.stockText)

        composeRule.onNodeWithText("Seuil d'alerte — facultatif").performScrollTo().assertIsDisplayed()
    }

    private fun editorWith(start: ProductForm, onChange: (ProductForm) -> Unit = {}) {
        var form by mutableStateOf(start)
        composeRule.setContent {
            FuelTheme {
                ProductEditorContent(
                    state = ProductEditorUiState(mode = EditorMode.EDIT, form = form, savedForm = start),
                    onEdit = { transform ->
                        form = transform(form)
                        onChange(form)
                    },
                    onSave = {},
                    onDuplicate = {},
                    onDelete = {},
                    onBack = {}
                )
            }
        }
    }

    @Test
    fun `minus one is disabled on a product without stock, plus one starts tracking`() {
        var last: ProductForm? = null
        editorWith(ProductForm(name = "Gel", type = ProductType.GEL, carbsText = "25")) { last = it }

        composeRule.onNodeWithContentDescription("Retirer une unité du stock").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Ajouter une unité au stock").performClick()
        assertEquals("1", last?.stockText)
        composeRule.onNodeWithContentDescription("Retirer une unité du stock").assertIsEnabled()
    }

    @Test
    @Config(qualifiers = TestScreens.DIALOG_WITH_FIELD) // piège du dialogue à champ (BUG-198)
    fun `a purchase beyond 10 000 is refused with a message`() {
        editorWith(ProductForm(name = "Gel", type = ProductType.GEL, carbsText = "25", stockText = "9990"))

        composeRule.onNodeWithContentDescription("Ajouter un achat au stock").performScrollTo().performClick()
        composeRule.onNodeWithText("Quantité reçue").performTextInput("20")
        composeRule.onNodeWithText("Le stock est limité à 10 000 : tu peux en ajouter 10 au plus.").assertIsDisplayed()
        composeRule.onNodeWithText("Ajouter").assertIsNotEnabled()
    }

    @Test
    fun `plus buttons are disabled at the ceiling`() {
        editorWith(ProductForm(name = "Gel", type = ProductType.GEL, carbsText = "25", stockText = "10000"))
        composeRule.onNodeWithContentDescription("Ajouter une unité au stock").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Ajouter un achat au stock").assertIsNotEnabled()
    }

    @Test
    fun `a drink has no stock section in the editor (owner decision)`() {
        val form = ProductForm(name = "Boisson", type = ProductType.DRINK, carbsText = "40", volumeText = "500")
        composeRule.setContent {
            FuelTheme {
                ProductEditorContent(
                    state = ProductEditorUiState(form = form, savedForm = form),
                    onEdit = {},
                    onSave = {},
                    onDuplicate = {},
                    onDelete = {},
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithText("Favori").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("En stock (unités) — facultatif").assertDoesNotExist()
        composeRule.onNodeWithText("Seuil d'alerte — facultatif").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Ajouter un achat au stock").assertDoesNotExist()
    }

    @Test
    fun `a drink shows neither stock nor badge in the list, even with a stale stock`() {
        val drink = product(
            6,
            "Boisson iso",
            stock = 0.0,
            threshold = 2.0
        ).copy(type = ProductType.DRINK, volumeMl = 500.0)
        val state = ProductListUiState.of(listOf(drink))
        composeRule.setContent {
            FuelTheme { ProductListContent(state, onAdd = { _, _ -> }, onOpen = {}, onFavoriteChange = { _, _ -> }) }
        }
        composeRule.onNodeWithTag(PRODUCT_LIST_TAG).performScrollToNode(hasText("Boisson iso"))
        assertEquals(0, composeRule.onAllNodesWithText("en stock", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Épuisé").fetchSemanticsNodes().size)
    }
}

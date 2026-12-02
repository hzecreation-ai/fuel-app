package app.fuel.feature.products

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.ui.components.LocalBottomBarClearance
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ticket 073 : liste J des produits (CA1 à CA4), sans base de données. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class ProductListScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val products = listOf(
        ProductEntity(1, "Gel citron", ProductType.GEL, carbsG = 25.0, isFavorite = true),
        ProductEntity(2, "Gel caféine", ProductType.GEL, carbsG = 25.0, caffeineMg = 75.0, stock = 2.0),
        ProductEntity(
            3,
            "Boisson iso maison",
            ProductType.DRINK,
            carbsG = 40.0,
            sodiumMg = 350.5,
            volumeMl = 500.0,
            fructoseRatio = 0.8
        ),
        ProductEntity(4, "Pastille de sel", ProductType.SALT_TABLET, carbsG = 0.0, sodiumMg = 1250.0),
        ProductEntity(101, "Gel 25 g", ProductType.GEL, carbsG = 25.0, isBuiltIn = true),
        ProductEntity(102, "Barre 40 g", ProductType.BAR, carbsG = 40.0, isBuiltIn = true)
    )

    private fun show(list: List<ProductEntity> = products, onFavorite: (Long, Boolean) -> Unit = { _, _ -> }) {
        composeRule.setContent {
            CompositionLocalProvider(LocalBottomBarClearance provides FuelDimens.listEndClearance) {
                FuelTheme {
                    Surface {
                        ProductListContent(
                            state = ProductListUiState.of(list),
                            onAdd = { _, _ -> },
                            onOpen = {},
                            onFavoriteChange = onFavorite
                        )
                    }
                }
            }
        }
    }

    private val listNode get() = composeRule.onNodeWithTag(PRODUCT_LIST_TAG)

    @Test
    fun `CA1 a favorite has a full star described as remove, the others add, with a 48 dp target`() {
        var changed: Pair<Long, Boolean>? = null
        show { id, favorite -> changed = id to favorite }

        val remove = text(R.string.products_favorite_remove, "Gel citron")
        val add = text(R.string.products_favorite_add, "Gel caféine")
        composeRule.onNodeWithContentDescription(remove).assertIsOn()
        listNode.performScrollToNode(hasContentDescription(add))
        val star = composeRule.onNodeWithContentDescription(add).assertIsOff()
        val bounds = star.getBoundsInRoot()
        assertTrue("largeur ${bounds.right - bounds.left}", bounds.right - bounds.left >= 48.dp)
        assertTrue("hauteur ${bounds.bottom - bounds.top}", bounds.bottom - bounds.top >= 48.dp)
        star.performClick()
        assertEquals(2L to true, changed)
        // Ticket 029, CA1 : pas d'étoile sur un modèle.
        listOf(R.string.products_favorite_add, R.string.products_favorite_remove).forEach {
            val modelStar = text(it, "Gel 25 g")
            assertTrue(composeRule.onAllNodes(hasContentDescription(modelStar)).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun `CA2 two products of the same type stay distinct by their name, type and values shown`() {
        show()

        listOf("Gel citron", "Gel caféine", "Gel 25 g").forEach {
            listNode.performScrollToNode(hasText(it))
            composeRule.onNodeWithText(it).assertExists()
        }
        // Type et précision, valeurs par unité (espace insécable avant l'unité), stock.
        val nbsp = ProductListValues.NO_BREAK_SPACE
        listNode.performScrollToNode(hasText("Gel caféine"))
        composeRule.onNodeWithText("Gel · 75${nbsp}mg de caféine", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("2 en stock", useUnmergedTree = true).assertExists()
        listNode.performScrollToNode(hasText("Boisson iso maison"))
        composeRule.onNodeWithText("Boisson · " + text(R.string.products_detail_ratio, "0,8"), useUnmergedTree = true)
            .assertExists()
        listOf("40${nbsp}g", "500${nbsp}mL", "350,5${nbsp}mg").forEach {
            composeRule.onNodeWithText(it, useUnmergedTree = true).assertExists()
        }
        // Chaque valeur est précédée de la forme de son nutriment, nommée.
        composeRule.onAllNodes(hasContentDescription(text(R.string.nutrient_name_water)), useUnmergedTree = true)
            .fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        listNode.performScrollToNode(hasText("Pastille de sel"))
        composeRule.onNodeWithText("1${nbsp}250${nbsp}mg", useUnmergedTree = true).assertExists()
        listNode.performScrollToNode(hasText("Gel 25 g"))
        composeRule.onNodeWithText("Gel · Modèle", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `CA4 the last row ends above the floating bar clearance`() {
        show()
        listNode.performScrollToIndex(lastIndex())
        // Jusqu'au bout de la liste : la marge de fin défile avec le contenu.
        repeat(3) { listNode.performTouchInput { swipeUp() } }
        composeRule.waitForIdle()
        val list = listNode.getBoundsInRoot()
        val last = composeRule.onNodeWithText("Barre 40 g").getBoundsInRoot()
        assertTrue(
            "dernière ligne (${last.bottom}) au-dessus de la marge de la barre (${list.bottom - FuelDimens.listEndClearance})",
            last.bottom <= list.bottom - FuelDimens.listEndClearance + 0.5.dp
        )
    }

    /** En-tête, Favoris (titre + 1), Mes produits (titre + 3), Modèles (titre + 2). */
    private fun lastIndex(): Int = 1 + 2 + 4 + 3 - 1

    @Test
    fun `my products empty shows the dashed row that opens the type choice`() {
        show(products.filter { it.isBuiltIn })

        composeRule.onNodeWithText(text(R.string.products_empty_own)).performClick()
        composeRule.onNodeWithText(text(R.string.product_type_choice_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.product_type_choice_model, "Gel 25 g")).assertExists()
    }

    @Test
    @Config(qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
    fun `CA3 at 200 percent no text is truncated, cut in a word or overflowing`() {
        show()
        val defects = mutableListOf<String>()
        // Toute la liste tient dans l'écran haut ; on la parcourt quand même par morceaux.
        (0..lastIndex()).forEach { index ->
            listNode.performScrollToIndex(index)
            defects += textDefects()
        }
        assertTrue(defects.distinct().joinToString("\n"), defects.isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Gel citron").fetchSemanticsNodes().isNotEmpty())
    }

    /** Même règle que `KitFontScaleTest` : débordement, ellipse, mot coupé. */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val text = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: text
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) {
                        add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
            }
        }
    }
}

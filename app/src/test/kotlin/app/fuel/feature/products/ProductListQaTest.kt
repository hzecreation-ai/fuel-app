package app.fuel.feature.products

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 073 (revue du 02/12/2026) : choix du type (dialogue partagé avec le ravito) à 200 % sur 360 dp,
 * cibles, retour du type et du modèle, « Annuler » ; contrastes AA des couleurs nouvelles de la liste.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class ProductListQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val models = listOf(
        ProductEntity(101, "Gel 25 g", ProductType.GEL, carbsG = 25.0, isBuiltIn = true),
        ProductEntity(102, "Barre 40 g", ProductType.BAR, carbsG = 40.0, isBuiltIn = true),
        ProductEntity(
            103,
            "Bidon 500 mL boisson 60 g/L",
            ProductType.DRINK,
            carbsG = 30.0,
            volumeMl = 500.0,
            isBuiltIn = true
        ),
        ProductEntity(
            104,
            "Pastille de sel 200 mg",
            ProductType.SALT_TABLET,
            carbsG = 0.0,
            sodiumMg = 200.0,
            isBuiltIn = true
        )
    )

    private var picked: Pair<ProductType, ProductEntity?>? = null
    private var dismissed = false

    private fun showDialog(dark: Boolean = false) {
        composeRule.setContent {
            FuelTheme(darkTheme = dark) {
                Surface {
                    ProductTypeDialog(
                        products = models,
                        onPick = { type, model -> picked = type to model },
                        onDismiss = { dismissed = true }
                    )
                }
            }
        }
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `type choice at 200 percent on 360 dp in light, no text cut, truncated or overflowing`() {
        showDialog()
        // Le dialogue reçoit bien la police agrandie (la capture du développeur ne la montrait pas).
        assertTrue(composeRule.activity.resources.configuration.fontScale >= 2f)
        val defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
        // Garde-fou : les textes du dialogue ont bien été mesurés (titre, aide, options, modèles, Annuler).
        val measured = composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true
        ).fetchSemanticsNodes().size
        assertTrue("textes mesurés : $measured", measured >= PRODUCT_TYPES.size + 4)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `type choice at 200 percent in dark, no text defect`() {
        showDialog(dark = true)
        val defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `type choice at 200 percent, every option and Cancel are reachable, 48 dp or more, and act`() {
        showDialog()
        val labels = PRODUCT_TYPES.map { text(it.labelRes()) }
        labels.forEach { label ->
            val node = composeRule.onNode(hasText(label) and hasClickAction(), useUnmergedTree = false)
            node.performScrollTo()
            val b = node.getBoundsInRoot()
            assertTrue("$label : hauteur ${b.bottom - b.top}", b.bottom - b.top >= 48.dp)
        }
        val cancel = composeRule.onNodeWithText(text(R.string.product_cancel))
        val c = cancel.getBoundsInRoot()
        assertTrue("Annuler : hauteur ${c.bottom - c.top}", c.bottom - c.top >= 48.dp)
        assertTrue("Annuler : largeur ${c.right - c.left}", c.right - c.left >= 48.dp)

        composeRule.onNode(hasText(text(R.string.product_type_drink)) and hasClickAction()).performScrollTo()
            .performClick()
        assertEquals(ProductType.DRINK to models[2], picked)
        cancel.performClick()
        assertTrue(dismissed)
    }

    @Test
    fun `type choice without model gives null model, Other has no model line`() {
        composeRule.setContent {
            FuelTheme {
                ProductTypeDialog(products = emptyList(), onPick = { t, m -> picked = t to m }, onDismiss = {})
            }
        }
        composeRule.onNode(hasText(text(R.string.product_type_gel)) and hasClickAction()).performClick()
        assertEquals(ProductType.GEL to null, picked)
        assertTrue(
            composeRule.onAllNodes(hasText(text(R.string.product_type_choice_model, ""), substring = true))
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun `colors new to the list keep AA contrast in light and dark`() {
        lateinit var light: FuelPalette
        lateinit var dark: FuelPalette
        composeRule.setContent {
            FuelTheme(darkTheme = false) { light = LocalFuelPalette.current }
            FuelTheme(darkTheme = true) { dark = LocalFuelPalette.current }
        }
        composeRule.waitForIdle()
        for ((mode, p) in listOf("clair" to light, "sombre" to dark)) {
            val text = mapOf(
                "nom / valeurs (onSurface sur ligne)" to (p.onSurface to p.surfaceContainer),
                "type, précision, stock (onSurfaceVariant sur ligne)" to (p.onSurfaceVariant to p.surfaceContainer),
                "phrase d'aide (onSurfaceVariant sur fond)" to (p.onSurfaceVariant to p.background),
                "« Crée ton premier produit » (accentText sur fond)" to (p.accentText to p.background),
                "« Stock bas » / « Épuisé »" to (p.below to p.belowContainer)
            )
            text.forEach { (what, pair) ->
                val r = contrast(pair.first, pair.second)
                assertTrue("$mode, $what : $r < 4,5", r >= 4.5)
            }
            val icons = mapOf(
                "étoile pleine (accentText sur ligne)" to (p.accentText to p.surfaceContainer),
                "étoile vide (onSurfaceVariant sur ligne)" to (p.onSurfaceVariant to p.surfaceContainer),
                "forme du nutriment (onSurface sur ligne)" to (p.onSurface to p.surfaceContainer)
            )
            icons.forEach { (what, pair) ->
                val r = contrast(pair.first, pair.second)
                assertTrue("$mode, $what : $r < 3", r >= 3.0)
            }
        }
    }

    @Test
    fun `the ratio detail allows a break after glucose colon, the ravito summary keeps the plain text`() {
        val detail = text(R.string.products_detail_ratio, "0,8")
        assertEquals("glucose:​fructose 1:0,8", detail)
        assertFalse(text(R.string.products_summary_ratio, "0,8").contains('​'))
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    /** Même règle que `ProductListScreenTest` : débordement, ellipse, mot coupé ; tous les textes, dialogue compris. */
    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val text = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: text
            buildList {
                // Police agrandie réellement appliquée au texte du dialogue.
                if (layout.layoutInput.density.fontScale <
                    2f
                ) {
                    add("« $label » : police ${layout.layoutInput.density.fontScale}")
                }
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

package app.fuel.feature.products

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductType
import app.fuel.ui.components.FloatingBottomActionTags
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

/**
 * QA du ticket 074 (§66) : boîtes de dialogue de l'éditeur à 200 %, rendu natif. Le dialogue « + N » contient un
 * champ : en w360dp il ne se met jamais au repos, même en rendu natif (piège §59.1, élargi en §66) ; il est donc testé
 * à la largeur par défaut de Robolectric (320 dp, plus étroite, donc plus sévère).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi", fontScale = 2.0f)
class ProductEditorDialogQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val gel = ProductForm(name = "Gel perso", type = ProductType.GEL, carbsText = "25", stockText = "9995")

    private inner class Host(dark: Boolean) {
        var state by mutableStateOf(
            ProductEditorUiState(mode = EditorMode.EDIT, form = gel, savedForm = gel, editedId = 1)
        )

        init {
            composeRule.setContent {
                FuelTheme(darkTheme = dark) {
                    Surface {
                        ProductEditorContent(
                            state = state,
                            onEdit = { change -> state = state.copy(form = change(state.form!!)) },
                            onSave = {},
                            onDuplicate = {},
                            onDelete = {},
                            onBack = {}
                        )
                    }
                }
            }
        }
    }

    private fun inDialog(@StringRes label: Int) = hasText(text(label)) and hasAnyAncestor(isDialog())

    @Test
    @Config(qualifiers = "xxhdpi")
    fun `purchase dialog at 200 percent in dark, field error then add, no text defect`() {
        val host = Host(dark = true)
        composeRule.onNodeWithContentDescription(
            text(R.string.product_stock_add_label)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.product_stock_add_field)).performTextInput("20")
        // Plafond de 10 000 : il reste 5 ⇒ erreur sous le champ, « Ajouter » inactif.
        composeRule.onNode(
            hasText(text(R.string.product_stock_add_field)) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)
        ).assertExists()
        val defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
        composeRule.onNode(inDialog(R.string.product_stock_add_confirm)).assertHeightIsAtLeast(48.dp)
        composeRule.onNode(inDialog(R.string.product_cancel)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("9995", host.state.form!!.stockText)
    }

    @Test
    fun `delete and unsaved dialogs at 200 percent in light, no text defect, 48 dp buttons`() {
        val host = Host(dark = false)
        composeRule.onNode(
            hasText(text(R.string.product_delete)) and hasAnyAncestor(hasTestTag(FloatingBottomActionTags.ACTION))
        ).performClick()
        var defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
        composeRule.onNode(inDialog(R.string.product_delete_confirm)).assertHeightIsAtLeast(48.dp)
        composeRule.onNode(inDialog(R.string.product_cancel)).assertHeightIsAtLeast(48.dp).performClick()

        host.state = host.state.copy(form = gel.copy(name = "Gel perso modifié"))
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
        composeRule.onNode(inDialog(R.string.product_unsaved_discard)).assertHeightIsAtLeast(48.dp)
    }

    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout and hasAnyAncestor(isDialog()), useUnmergedTree = true)
            .fetchSemanticsNodes().flatMap { node ->
                val results = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
                val layout = results.firstOrNull() ?: return@flatMap emptyList()
                val text = layout.layoutInput.text.text
                val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: text
                buildList {
                    val widest = (0 until layout.lineCount)
                        .maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                    if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                    if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                    if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                    (0 until layout.lineCount - 1).forEach { line ->
                        val end = layout.getLineEnd(line)
                        if (end in 1 until text.length && text[end - 1].isLetterOrDigit() &&
                            text[end].isLetterOrDigit()
                        ) {
                            add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                        }
                    }
                }
            }
    }
}

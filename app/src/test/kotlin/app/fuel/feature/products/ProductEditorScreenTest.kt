package app.fuel.feature.products

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductType
import app.fuel.ui.components.FloatingBottomActionTags
import app.fuel.ui.components.FuelTextFieldDefaults
import app.fuel.ui.components.ShownProductIcon
import app.fuel.ui.components.labelRes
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
 * Ticket 074 : éditeur J (CA1 à CA5) sur l'écran sans état, sans base de données. Les parcours complets avec le
 * ViewModel (enregistrement, BUG-055, rappel de stock…) restent couverts par `ProductsScreenTest` et suivants.
 * Pas de dialogue à champ ici (piège Robolectric en w360dp, `docs/tests.md` §59.1).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class ProductEditorScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val gel = ProductForm(name = "Gel perso", type = ProductType.GEL, carbsText = "25")

    /** Écran sans état branché sur un état local ; compte les appels. */
    private inner class Host(initial: ProductEditorUiState) {
        var state by mutableStateOf(initial)
        var saved = 0
        var deleted = 0
        var exited = 0
        var palette: FuelPalette? = null

        init {
            composeRule.setContent {
                FuelTheme {
                    palette = LocalFuelPalette.current
                    Surface {
                        ProductEditorContent(
                            state = state,
                            onEdit = { change -> state = state.copy(form = change(state.form!!)) },
                            onSave = { saved++ },
                            onDuplicate = {},
                            onDelete = { deleted++ },
                            onBack = { exited++ }
                        )
                    }
                }
            }
        }
    }

    private fun create(form: ProductForm = gel) = Host(ProductEditorUiState(mode = EditorMode.CREATE, form = form))

    private fun edit(form: ProductForm = gel) =
        Host(ProductEditorUiState(mode = EditorMode.EDIT, form = form, savedForm = form, editedId = 1))

    private fun previewSays(nutrient: Int) = composeRule.onNodeWithTag(PRODUCT_PREVIEW_TAG, useUnmergedTree = true)
        .assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf(text(R.string.product_preview_description, text(nutrient)))
            )
        )

    private fun inFloatingAction(@StringRes label: Int) =
        hasText(text(label)) and hasAnyAncestor(hasTestTag(FloatingBottomActionTags.ACTION))

    @Test
    fun `CA3 the preview takes the shape of the main nutrient, following type and values`() {
        create()
        previewSays(R.string.nutrient_name_carbs)
        composeRule.onNodeWithText(text(R.string.nutrient_name_carbs)).assertExists()

        composeRule.onNodeWithText(text(R.string.product_type_drink)).performClick()
        previewSays(R.string.nutrient_name_water)
        composeRule.onNodeWithText(text(R.string.product_type_salt_tablet)).performClick()
        previewSays(R.string.nutrient_name_sodium)

        // « Autre » : la forme suit la saisie (règle 3 du PO : < 5 g et ≥ 100 mg ⇒ gemme).
        composeRule.onNodeWithText(text(R.string.product_type_other)).performClick()
        composeRule.onNodeWithText(text(R.string.product_carbs)).performScrollTo().performTextReplacement("0")
        composeRule.onNodeWithText(text(R.string.product_sodium)).performScrollTo().performTextInput("200")
        previewSays(R.string.nutrient_name_sodium)
        composeRule.onNodeWithText(text(R.string.product_carbs)).performTextReplacement("30")
        previewSays(R.string.nutrient_name_carbs)
    }

    @Test
    fun `CA3 the preview shows the chosen icon and accent, citron by default`() {
        val host = create()
        val preview = composeRule.onNodeWithTag(PRODUCT_PREVIEW_TAG, useUnmergedTree = true)
        preview.assert(SemanticsMatcher.expectValue(ShownProductIcon, ProductIcon.GEL))
        // Q4 : citron par défaut, puis bleu canard, prune, ardoise.
        val accents = ProductAccent.entries.map { text(R.string.product_accent_choice, text(it.labelRes())) }
        assertEquals(
            listOf("Couleur : Citron", "Couleur : Bleu canard", "Couleur : Prune", "Couleur : Ardoise"),
            accents
        )
        composeRule.onNodeWithContentDescription(accents.first()).performScrollTo().assertIsSelected()

        composeRule.onNodeWithContentDescription(
            text(R.string.product_icon_choice, text(R.string.product_icon_caffeine))
        )
            .performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(accents[2]).performScrollTo().performClick()
        preview.assert(SemanticsMatcher.expectValue(ShownProductIcon, ProductIcon.CAFFEINE))
        assertEquals(ProductAccent.PLUM, host.state.form!!.accent)
        composeRule.onNodeWithContentDescription(accents[2]).assertIsSelected()
    }

    @Test
    fun `CA1 an out of range value is flagged under its field, save stays available`() {
        val host = create()
        composeRule.onNodeWithText(text(R.string.product_carbs)).performScrollTo().performTextReplacement("600")
        // Contour + icône + phrase : le champ porte l'état d'erreur, la phrase est sous lui.
        composeRule.onNode(
            hasText(text(R.string.product_carbs)) and
                SemanticsMatcher.expectValue(SemanticsProperties.Error, text(R.string.product_error_carbs_range))
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.product_error_carbs_range), substring = true).assertExists()
        // Règle actuelle (BUG-017) : l'appui signale les champs, le ViewModel n'enregistre pas une saisie invalide.
        composeRule.onNode(inFloatingAction(R.string.product_save)).performClick()
        assertEquals(1, host.saved)
    }

    @Test
    fun `CA2 the last field scrolled into view stays above the floating action`() {
        edit()
        val threshold = composeRule.onNodeWithText(text(R.string.product_stock_threshold)).performScrollTo()
        val action = composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION).getBoundsInRoot()
        assertTrue(threshold.getBoundsInRoot().bottom <= action.top)
    }

    @Test
    fun `CA4 delete is the danger half of the floating pair, with a confirmation`() {
        val host = edit()
        composeRule.onNode(inFloatingAction(R.string.product_save)).assertHeightIsAtLeast(48.dp)
        composeRule.onNode(inFloatingAction(R.string.product_delete)).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText(text(R.string.product_delete_title, "Gel perso")).assertExists()
        composeRule.onNodeWithText(text(R.string.product_cancel)).performClick()
        assertEquals(0, host.deleted)

        composeRule.onNode(inFloatingAction(R.string.product_delete)).performClick()
        composeRule.onNodeWithText(text(R.string.product_delete_confirm)).performClick()
        assertEquals(1, host.deleted)
    }

    @Test
    fun `BUG-135 a name already taken is a yellow warning with an icon, not an error, and does not block`() {
        val host = Host(
            ProductEditorUiState(
                mode = EditorMode.EDIT,
                form = gel,
                savedForm = gel,
                editedId = 1,
                libraryNames = mapOf(1L to "Gel perso", 2L to "gel perso ")
            )
        )
        val warning = text(R.string.product_name_taken)
        composeRule.onNodeWithTag(FuelTextFieldDefaults.WARNING_ICON_TAG, useUnmergedTree = true).assertExists()
        // Le mot de l'icône, puis la phrase en jaune « sous la cible » (couleur + icône + mot), à la place de l'aide.
        composeRule.onNodeWithContentDescription(text(R.string.kit_field_warning), useUnmergedTree = true)
            .assertExists()
        assertEquals(host.palette!!.belowTarget, textColor(warning))
        assertTrue(composeRule.onAllNodesWithText(text(R.string.product_name_help)).fetchSemanticsNodes().isEmpty())
        // Ni contour ni état d'erreur ; l'enregistrement reste possible.
        assertTrue(
            composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)).fetchSemanticsNodes()
                .isEmpty()
        )
        composeRule.onNode(inFloatingAction(R.string.product_save)).performClick()
        assertEquals(1, host.saved)

        // Un nom libre : l'aide revient, sans icône d'avertissement.
        composeRule.onNodeWithText("Gel perso").performTextReplacement("Gel unique")
        composeRule.onNodeWithText(text(R.string.product_name_help)).assertExists()
        composeRule.onNodeWithTag(FuelTextFieldDefaults.WARNING_ICON_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    /** Couleur du texte affiché [text] (style de sa mise en page). */
    private fun textColor(text: String): Color {
        val node = composeRule.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first().layoutInput.style.color
    }

    @Test
    fun `CA4 a new product has no delete, a copy creates`() {
        create()
        assertTrue(composeRule.onAllNodesWithText(text(R.string.product_delete)).fetchSemanticsNodes().isEmpty())
        composeRule.onNode(inFloatingAction(R.string.product_save)).assertExists()
    }

    @Test
    fun `CA4 back with unsaved changes asks before leaving`() {
        val host = edit()
        composeRule.onNodeWithText("Gel perso").performTextInput(" bis")
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        composeRule.onNodeWithText(text(R.string.product_unsaved_title)).assertExists()
        assertEquals(0, host.exited)
        composeRule.onNodeWithText(text(R.string.product_unsaved_discard)).performClick()
        assertEquals(1, host.exited)
    }

    @Test
    @Config(qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
    fun `CA5 at 200 percent nothing is truncated or cut, in creation with an error and in edition`() {
        val drink = ProductForm(
            name = "Boisson iso maison",
            type = ProductType.DRINK,
            carbsText = "60",
            sodiumText = "800",
            volumeText = "750",
            drinkBasis = DrinkBasis.PER_LITER,
            fructoseRatioText = "0,8"
        )
        val host = edit(drink)
        val defects = mutableListOf<String>()
        defects += defectsWhileScrolling()

        host.state =
            ProductEditorUiState(mode = EditorMode.CREATE, form = gel.copy(carbsText = "600", stockText = "12"))
        composeRule.waitForIdle()
        defects += defectsWhileScrolling()
        assertTrue(defects.distinct().joinToString("\n"), defects.isEmpty())
        composeRule.onNode(inFloatingAction(R.string.product_save)).assertHeightIsAtLeast(48.dp)
    }

    /** Parcourt le formulaire de haut en bas et relève les textes qui débordent, sont tronqués ou coupés. */
    private fun defectsWhileScrolling(): List<String> {
        val scroll = composeRule.onNode(hasScrollAction())
        scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100_000f) }
        val found = mutableListOf<String>()
        var previous = -1f
        repeat(MAX_PAGES) {
            found += textDefects()
            val position = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            if (position == previous) return found
            previous = position
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, PAGE) }
        }
        return found
    }

    /** Même règle que `ProductListScreenTest` (073) : débordement, ellipse, mot coupé. */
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

    private companion object {
        const val PAGE = 1_200f
        const val MAX_PAGES = 30
    }
}

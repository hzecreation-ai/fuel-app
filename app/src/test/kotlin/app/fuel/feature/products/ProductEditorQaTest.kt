package app.fuel.feature.products

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductType
import app.fuel.ui.components.BACKGROUND_ALPHA
import app.fuel.ui.components.FloatingBottomActionTags
import app.fuel.ui.components.color
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 074 (`docs/tests.md` §66) : validation des saisies, états d'erreur et d'information, paire flottante,
 * police 200 % en sombre sur un écran de 780 dp de haut, contrastes AA des cases d'icône et des nuances d'accent.
 * Écran sans état, sans base ; le dialogue « + N » (champ) est testé hors 360 dp (piège §59.1).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class ProductEditorQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val gel = ProductForm(name = "Gel perso", type = ProductType.GEL, carbsText = "25")

    private inner class Host(initial: ProductEditorUiState, dark: Boolean = false) {
        var state by mutableStateOf(initial)
        var saved = 0
        var exited = 0

        init {
            composeRule.setContent {
                FuelTheme(darkTheme = dark) {
                    Surface {
                        ProductEditorContent(
                            state = state,
                            onEdit = { change -> state = state.copy(form = change(state.form!!)) },
                            onSave = { saved++ },
                            onDuplicate = {},
                            onDelete = {},
                            onBack = { exited++ }
                        )
                    }
                }
            }
        }
    }

    private fun inFloatingAction(@StringRes label: Int) =
        hasText(text(label)) and hasAnyAncestor(hasTestTag(FloatingBottomActionTags.ACTION))

    private fun fieldInError(@StringRes label: Int, @StringRes error: Int) = composeRule.onNode(
        hasText(text(label)) and SemanticsMatcher.expectValue(SemanticsProperties.Error, text(error))
    )

    private fun noFieldInError() = composeRule.onAllNodes(
        SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)
    ).fetchSemanticsNodes().isEmpty()

    @Test
    fun `nothing is in error on opening, required fields are flagged only after a save attempt (BUG-017)`() {
        val host = Host(ProductEditorUiState(mode = EditorMode.CREATE, form = ProductForm(type = ProductType.GEL)))
        assertTrue("rien en erreur à l'ouverture", noFieldInError())
        assertTrue(composeRule.onAllNodesWithText(text(R.string.product_fix_errors)).fetchSemanticsNodes().isEmpty())
        // « Enregistrer » reste appuyable avec un formulaire vide (règle du BUG-017).
        composeRule.onNode(inFloatingAction(R.string.product_save)).assertIsEnabled().performClick()
        assertEquals(1, host.saved)

        host.state = host.state.copy(showErrors = true)
        composeRule.waitForIdle()
        fieldInError(R.string.product_name, R.string.product_error_required).assertExists()
        fieldInError(R.string.product_carbs, R.string.product_error_required).assertExists()
        composeRule.onNodeWithText(text(R.string.product_fix_errors)).performScrollTo()
    }

    @Test
    fun `bounds and formats are flagged as soon as typed, without a save attempt`() {
        val host = Host(ProductEditorUiState(mode = EditorMode.CREATE, form = gel))
        host.state = host.state.copy(form = gel.copy(name = "x".repeat(41)))
        composeRule.waitForIdle()
        fieldInError(R.string.product_name, R.string.product_error_too_long).assertExists()

        host.state = host.state.copy(form = gel.copy(carbsText = "-1"))
        composeRule.waitForIdle()
        fieldInError(R.string.product_carbs, R.string.product_error_carbs_range).assertExists()

        host.state = host.state.copy(form = gel.copy(carbsText = "abc"))
        composeRule.waitForIdle()
        fieldInError(R.string.product_carbs, R.string.product_error_number).assertExists()

        // Bornes incluses : 500 g passe, 500,1 g non.
        host.state = host.state.copy(form = gel.copy(carbsText = "500"))
        composeRule.waitForIdle()
        assertTrue(noFieldInError())
        host.state = host.state.copy(form = gel.copy(carbsText = "500,1"))
        composeRule.waitForIdle()
        fieldInError(R.string.product_carbs, R.string.product_error_carbs_range).assertExists()
    }

    @Test
    fun `save is disabled only while saving, a write failure offers Retry which saves again`() {
        val host = Host(ProductEditorUiState(mode = EditorMode.EDIT, form = gel, savedForm = gel, saving = true))
        composeRule.onNode(inFloatingAction(R.string.product_save)).assertIsNotEnabled()
        host.state = host.state.copy(saving = false, writeFailed = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.product_write_failed)).performScrollTo()
        composeRule.onNodeWithText(text(R.string.kit_retry)).performScrollTo().performClick()
        assertEquals(1, host.saved)
    }

    @Test
    fun `back without changes leaves at once, name already taken is a non blocking hint`() {
        val host = Host(
            ProductEditorUiState(
                mode = EditorMode.EDIT,
                form = gel,
                savedForm = gel,
                editedId = 1,
                libraryNames = mapOf(1L to "Gel perso", 2L to "gel perso ")
            )
        )
        composeRule.onNodeWithText(text(R.string.product_name_taken)).assertExists()
        assertTrue("avertissement non bloquant", noFieldInError())
        composeRule.onNodeWithContentDescription(text(R.string.navigate_back)).performClick()
        assertEquals(1, host.exited)
        assertTrue(composeRule.onAllNodesWithText(text(R.string.product_unsaved_title)).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `duplicate is a 48 dp button in edition only, stock quick buttons are 48 dp`() {
        Host(ProductEditorUiState(mode = EditorMode.EDIT, form = gel.copy(stockText = "5"), savedForm = gel))
        composeRule.onNodeWithText(text(R.string.product_duplicate)).performScrollTo()
            .assertHeightIsAtLeast(48.dp)
        listOf(R.string.product_stock_minus_label, R.string.product_stock_plus_label, R.string.product_stock_add_label)
            .forEach {
                composeRule.onNodeWithContentDescription(text(it)).performScrollTo().assertHeightIsAtLeast(48.dp)
                    .assertIsEnabled()
            }
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `200 percent on 360 x 780 dp in dark, every state, no text defect and each field reachable above the pair`() {
        val salt =
            ProductForm(
                name = "Pastilles électrolytes citron menthe extra",
                type = ProductType.SALT_TABLET,
                sodiumText = "9000"
            )
        val host = Host(
            ProductEditorUiState(
                mode = EditorMode.EDIT,
                form = salt,
                savedForm = gel,
                editedId = 1,
                copiedFromBuiltIn = true,
                plannedSessionsUsing = 3,
                showErrors = true,
                writeFailed = true
            ),
            dark = true
        )
        assertTrue(composeRule.activity.resources.configuration.fontScale >= 2f)
        val defects = defectsWhileScrolling().toMutableList()
        // Autre, avec toutes ses lignes ; puis la boisson par litre (aperçu « par contenant »).
        host.state = host.state.copy(
            form = ProductForm(name = "Autre", type = ProductType.OTHER, carbsText = "abc", caffeineText = "900")
        )
        composeRule.waitForIdle()
        defects += defectsWhileScrolling()
        host.state = host.state.copy(
            form = ProductForm(
                name = "Boisson",
                type = ProductType.DRINK,
                carbsText = "60",
                sodiumText = "800",
                volumeText = "750",
                drinkBasis = DrinkBasis.PER_LITER
            ),
            showErrors = false,
            writeFailed = false
        )
        composeRule.waitForIdle()
        defects += defectsWhileScrolling()
        assertTrue(defects.distinct().joinToString("\n"), defects.isEmpty())

        // CA2 à 200 % sur 780 dp (paire empilée) : chaque champ amené à l'écran reste au-dessus de la paire.
        fun assertAbovePair(vararg labels: Int) {
            val action = composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION).getBoundsInRoot()
            labels.forEach {
                val field = composeRule.onNodeWithText(text(it)).performScrollTo().getBoundsInRoot()
                assertTrue("${text(it)} sous la paire", field.bottom <= action.top)
            }
        }
        assertAbovePair(R.string.product_name, R.string.product_volume_drink, R.string.product_carbs_per_liter)
        composeRule.onNode(inFloatingAction(R.string.product_delete)).assertHeightIsAtLeast(48.dp)
        // Le stock n'existe pas pour une boisson : gel avec stock et seuil en erreur (phrase sous le champ comprise).
        host.state = host.state.copy(form = gel.copy(stockText = "12", stockThresholdText = "-3"))
        composeRule.waitForIdle()
        defects += defectsWhileScrolling()
        assertTrue(defects.distinct().joinToString("\n"), defects.isEmpty())
        assertAbovePair(R.string.product_stock, R.string.product_stock_threshold)
        val error = composeRule.onAllNodesWithText(text(R.string.product_error_stock_range), useUnmergedTree = true)
            .fetchSemanticsNodes().last().boundsInRoot
        val pairTop = composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION).fetchSemanticsNode().boundsInRoot.top
        assertTrue("phrase d'erreur du seuil sous la paire", error.bottom <= pairTop)
    }

    @Test
    fun `selection cells, accent swatches and icons keep AA contrast, citron is never lime on a light surface`() {
        lateinit var light: FuelPalette
        lateinit var dark: FuelPalette
        composeRule.setContent {
            FuelTheme(darkTheme = false) { light = LocalFuelPalette.current }
            FuelTheme(darkTheme = true) { dark = LocalFuelPalette.current }
        }
        composeRule.waitForIdle()
        // Citron par défaut : en clair, jamais le citron vif sur blanc (olive `accentText`).
        assertEquals(ProductAccent.GREEN.color(light), (null as ProductAccent?).color(light))
        assertNotEquals(dark.primary, ProductAccent.GREEN.color(light))
        assertTrue(contrast(ProductAccent.GREEN.color(light), light.surfaceContainer) >= 4.5)

        for ((mode, p) in listOf("clair" to light, "sombre" to dark)) {
            val texts = mapOf(
                "aide de l'aperçu (onSurfaceVariant sur carte)" to (p.onSurfaceVariant to p.surfaceContainer),
                "nom du nutriment (onSurface sur carte)" to (p.onSurface to p.surfaceContainer),
                "aide / nom déjà pris (onSurfaceVariant sur fond)" to (p.onSurfaceVariant to p.background)
            )
            texts.forEach { (what, pair) ->
                val r = contrast(pair.first, pair.second)
                assertTrue("$mode, $what : $r < 4,5", r >= 4.5)
            }
            val graphics = mutableMapOf(
                "coche de la case choisie" to (p.onContainerAccent to p.primaryContainer),
                "contour de la case choisie (sur fond)" to (p.primary to p.background)
            )
            for (accent in ProductAccent.entries) {
                val c = accent.color(p)
                for ((cell, bg) in listOf("case" to p.surfaceContainer, "case choisie" to p.primaryContainer)) {
                    graphics["nuance $accent sur $cell"] = c to bg
                    graphics["icône $accent sur pastille ($cell)"] =
                        c to c.copy(alpha = BACKGROUND_ALPHA).compositeOver(bg)
                }
            }
            graphics.forEach { (what, pair) ->
                val r = contrast(pair.first, pair.second)
                assertTrue("$mode, $what : $r < 3", r >= 3.0)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    private fun defectsWhileScrolling(): List<String> {
        val scroll = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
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
        const val PAGE = 600f
        const val MAX_PAGES = 60
    }
}

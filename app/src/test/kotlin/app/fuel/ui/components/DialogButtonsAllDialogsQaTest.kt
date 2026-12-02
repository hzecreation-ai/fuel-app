package app.fuel.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.feature.home.windowRootViews
import app.fuel.feature.session.DeleteSessionDialog
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import kotlin.math.abs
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
 * QA du ticket 080 (`docs/tests.md` §78, BUG-152) : la paire de boutons de dialogue du kit avec les **vrais
 * libellés** de toutes les boîtes de l'appli, dans un vrai `AlertDialog` (fenêtre à part), police du téléphone à
 * 200 % (configuration réelle : la boîte en hérite), 360 dp, graphisme natif, en clair et en sombre : jamais de
 * recouvrement, boutons ≥ 48 dp et dans la boîte, aucun libellé tronqué ni coupé dans un mot ; action destructrice
 * dessinée en corail (jamais en encre d'accent), les autres en encre d'accent.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class DialogButtonsAllDialogsQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int) = RuntimeEnvironment.getApplication().getString(id)

    /** Action, « Annuler », destructrice : relevé des appels de `DialogButtons` dans `feature/` (080). */
    private data class Pair2(
        val where: String,
        @StringRes val confirm: Int,
        @StringRes val dismiss: Int,
        val danger: Boolean
    )

    private val pairs = listOf(
        Pair2("ravito : horaires", R.string.fueling_schedule_reset_confirm, R.string.fueling_cancel, false),
        Pair2("ravito : excès", R.string.fueling_excess_confirm, R.string.fueling_excess_cancel, false),
        Pair2("ravito : quitter", R.string.fueling_unsaved_discard, R.string.fueling_cancel, false),
        Pair2("ravito : modèle", R.string.fueling_confirm, R.string.fueling_cancel, false),
        Pair2("horaires : quitter", R.string.schedule_unsaved_discard, R.string.schedule_cancel, false),
        Pair2("horaires : supprimer", R.string.schedule_remove_confirm, R.string.schedule_cancel, true),
        Pair2("horaires : recalculer", R.string.schedule_regenerate_confirm, R.string.schedule_cancel, false),
        Pair2("horaires : valider", R.string.schedule_confirm, R.string.schedule_cancel, false),
        Pair2("ressenti : quitter", R.string.feedback_unsaved_leave, R.string.feedback_unsaved_stay, false),
        Pair2("fiche : supprimer", R.string.record_delete_confirm, R.string.record_delete_cancel, true),
        Pair2("replanifier : horaires", R.string.replan_reset_confirm, R.string.replan_reset_cancel, false),
        Pair2("replanifier : date", R.string.replan_date_ok, R.string.replan_date_cancel, false),
        Pair2("séance en cours : annuler", R.string.live_cancel_confirm, R.string.live_cancel_keep, false),
        Pair2("produit : quitter", R.string.product_unsaved_discard, R.string.product_cancel, false),
        Pair2("produit : supprimer", R.string.product_delete_confirm, R.string.product_cancel, true),
        Pair2("produit : rappel de stock", R.string.product_stock_reminder_continue, R.string.product_cancel, false),
        Pair2("produit : ajouter du stock", R.string.product_stock_add_confirm, R.string.product_cancel, false),
        Pair2("nouvelle séance : quitter", R.string.session_leave_quit, R.string.session_leave_stay, false),
        Pair2("modifier : horaires", R.string.session_schedule_reset_confirm, R.string.session_edit_cancel, false),
        Pair2("modifier : supprimer", R.string.session_delete_confirm, R.string.session_edit_cancel, true),
        Pair2("météo : autorisation", R.string.weather_rationale_continue, R.string.weather_rationale_cancel, false),
        Pair2("données : import", R.string.data_import_confirm, R.string.data_cancel, true),
        Pair2("données : effacer 1", R.string.data_wipe_continue, R.string.data_cancel, true),
        Pair2("données : effacer 2", R.string.data_wipe_confirm, R.string.data_cancel, true),
        Pair2(
            "Intervals.icu : déconnexion",
            R.string.intervals_settings_disconnect,
            R.string.profile_unsaved_cancel,
            true
        )
    )

    private val darkState = mutableStateOf(false)
    private val contentState = mutableStateOf<@Composable () -> Unit>({})
    private var started = false
    private lateinit var palette: FuelPalette

    private fun show(dark: Boolean, content: @Composable () -> Unit) {
        darkState.value = dark
        contentState.value = content
        if (!started) {
            started = true
            composeRule.setContent {
                FuelTheme(darkTheme = darkState.value) {
                    palette = LocalFuelPalette.current
                    contentState.value()
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun showPair(p: Pair2, dark: Boolean) = show(dark) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Titre de la boîte") },
            text = { Text(EXPLANATION) },
            confirmButton = {
                DialogButtons(
                    confirmText = text(p.confirm),
                    onConfirm = {},
                    dismissText = text(p.dismiss),
                    onDismiss = {},
                    destructive = p.danger
                )
            }
        )
    }

    private fun bounds(label: String): Rect =
        composeRule.onNode(hasText(label) and hasClickAction()).fetchSemanticsNode().boundsInWindow

    private fun textDefects(): List<String> {
        val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        return composeRule.onAllNodes(hasLayout, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.firstOrNull() ?: return@flatMap emptyList()
            val s = layout.layoutInput.text.text
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: s
            buildList {
                val widest =
                    (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
                if (widest > layout.size.width + 1f) add("« $label » : déborde en largeur")
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until s.length && s[end - 1].isLetter() && s[end].isLetter()) {
                        add("« $label » : coupé « ${s.substring(0, end)}|${s.substring(end)} »")
                    }
                }
            }
        }
    }

    @Test
    fun `every dialog of the app at 200 percent - no overlap, 48 dp, inside the dialog, no cut label`() {
        val failures = mutableListOf<String>()
        for (dark in listOf(false, true)) {
            for (p in pairs) {
                showPair(p, dark)
                val where = "${if (dark) "sombre" else "clair"}, ${p.where}"
                val action = bounds(text(p.confirm))
                val cancel = bounds(text(p.dismiss))
                val overlap = action.intersect(cancel)
                if (overlap.width > 1f && overlap.height > 1f) failures += "$where : chevauchement $action / $cancel"
                // Zone de contenu de la boîte (centrée) : du bord gauche de son texte au bord symétrique à droite.
                val dialog = windowRootViews().last()
                val contentLeft = composeRule.onNode(hasText(EXPLANATION), useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInWindow.left
                val contentRight = dialog.width - contentLeft
                for ((name, b) in listOf("action" to action, "annuler" to cancel)) {
                    if (b.left < contentLeft - 1f || b.right > contentRight + 1f || b.bottom > dialog.height + 1f) {
                        failures += "$where : $name hors de la boîte ($b, contenu $contentLeft..$contentRight)"
                    }
                }
                composeRule.onNode(hasText(text(p.confirm)) and hasClickAction()).assertHeightIsAtLeast(48.dp)
                composeRule.onNode(hasText(text(p.dismiss)) and hasClickAction()).assertHeightIsAtLeast(48.dp)
                failures += textDefects().map { "$where : $it" }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun pixelsOf(b: Rect): IntArray {
        val view = windowRootViews().last()
        val window = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(window))
        val crop = Bitmap.createBitmap(
            window,
            b.left.toInt().coerceAtLeast(0),
            b.top.toInt().coerceAtLeast(0),
            b.width.toInt().coerceAtLeast(1),
            b.height.toInt().coerceAtLeast(1)
        )
        return IntArray(crop.width * crop.height).also {
            crop.getPixels(it, 0, crop.width, 0, 0, crop.width, crop.height)
        }
    }

    private fun count(pixels: IntArray, color: Color): Int {
        val c = color.toArgb()
        return pixels.count { px ->
            abs(((px shr 16) and 0xFF) - ((c shr 16) and 0xFF)) <= 8 &&
                abs(((px shr 8) and 0xFF) - ((c shr 8) and 0xFF)) <= 8 &&
                abs((px and 0xFF) - (c and 0xFF)) <= 8
        }
    }

    @Test
    fun `destructive actions are drawn in coral, the others in accent ink, light and dark`() {
        val failures = mutableListOf<String>()
        for (dark in listOf(false, true)) {
            for (p in pairs) {
                showPair(p, dark)
                val where = "${if (dark) "sombre" else "clair"}, ${p.where}"
                val px = pixelsOf(bounds(text(p.confirm)))
                val coral = count(px, palette.error)
                val accent = count(px, palette.accentText)
                if (p.danger && (coral == 0 || accent > 0)) failures += "$where : corail $coral, accent $accent"
                if (!p.danger && (accent == 0 || coral > 0)) failures += "$where : accent $accent, corail $coral"
                val cancel = pixelsOf(bounds(text(p.dismiss)))
                if (count(cancel, palette.error) > 0) failures += "$where : « Annuler » en corail"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun `delete session dialog keeps its texts and actions`() {
        val calls = mutableListOf<String>()
        show(dark = false) { DeleteSessionDialog(onConfirm = { calls += "delete" }, onDismiss = { calls += "cancel" }) }
        composeRule.onNode(hasText(text(R.string.session_delete_title))).assertExists()
        composeRule.onNode(hasText(text(R.string.session_delete_text))).assertExists()
        composeRule.onNode(hasText(text(R.string.session_edit_cancel)) and hasClickAction()).performClick()
        composeRule.onNode(hasText(text(R.string.session_delete_confirm)) and hasClickAction()).performClick()
        assertEquals(listOf("cancel", "delete"), calls)
        val px = pixelsOf(bounds(text(R.string.session_delete_confirm)))
        assertTrue("« Supprimer » en corail", count(px, palette.error) > 0)
    }
}

private const val EXPLANATION = "Une phrase d'explication."

package app.fuel.feature.settings

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.BackupSummary
import app.fuel.feature.home.windowRootViews
import app.fuel.ui.theme.FuelPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LocalFuelPalette
import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 079 (`docs/tests.md` §73) : « Mes données », ses dialogues, « À propos » et « Comment c'est
 * calculé » refaits en J. Police du téléphone à 200 % (configuration réelle : les dialogues, fenêtres à part, en
 * héritent aussi), 360 dp, graphisme natif : aucun texte tronqué, débordant ni coupé dans un mot, en clair et en
 * sombre ; boutons des dialogues ≥ 48 dp et dans la fenêtre ; titres annoncés comme titres ; « Supprimer toutes mes
 * données » jamais citron ; contrastes AA des couleurs employées.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class SettingsDataTextJQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("Europe/Paris")
    private val calls = mutableListOf<String>()
    private val actions = DataSettingsActions(
        onBack = { calls += "back" },
        onExport = { calls += "export" },
        onImport = { calls += "import" },
        onConfirmImport = { calls += "confirmImport" },
        onCancelImport = { calls += "cancelImport" },
        onRequestWipe = { calls += "requestWipe" },
        onContinueWipe = { calls += "continueWipe" },
        onConfirmWipe = { calls += "confirmWipe" },
        onCancelWipe = { calls += "cancelWipe" }
    )

    private fun text(@StringRes id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private val darkState = mutableStateOf(false)
    private val contentState = mutableStateOf<@Composable () -> Unit>({})
    private var started = false

    /** Un seul `setContent` par test : les écrans suivants remplacent le contenu. */
    private fun show(dark: Boolean, content: @Composable () -> Unit) {
        darkState.value = dark
        contentState.value = content
        if (!started) {
            started = true
            composeRule.setContent { FuelTheme(darkTheme = darkState.value) { Surface { contentState.value() } } }
        }
        composeRule.waitForIdle()
    }

    private fun showData(ui: DataSettingsUi, dark: Boolean) = show(dark) { DataSettingsContent(ui, actions, zone) }

    /** Défauts de mise en page de chaque texte affiché, dialogues compris (même mesure que `ThemeJTextOverflowQaTest`). */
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
                    if (end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()) {
                        add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
            }
        }
    }

    private fun assertNoDefect(what: String) {
        val defects = textDefects()
        assertTrue("$what, textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    private val summary = BackupSummary(1_764_000_000_000, 128, 42, 7)

    private val states: Map<String, DataSettingsUi> = buildMap {
        put("repos", DataSettingsUi())
        DataBusy.entries.forEach { put("en cours $it", DataSettingsUi(busy = it)) }
        put("export réussi", DataSettingsUi(message = DataMessage.Exported))
        put("import réussi", DataSettingsUi(message = DataMessage.Imported(summary)))
        BackupError.entries.forEach { put("refus $it", DataSettingsUi(message = DataMessage.ImportRefused(it))) }
        put("import échoué", DataSettingsUi(message = DataMessage.ImportFailed))
        put("export échoué", DataSettingsUi(message = DataMessage.ExportFailed))
        put("suppression échouée", DataSettingsUi(message = DataMessage.WipeFailed))
    }

    @Test
    fun `my data at 200 percent - every state keeps every text whole, light and dark`() {
        for (dark in listOf(false, true)) {
            for ((name, ui) in states) {
                showData(ui, dark)
                assertNoDefect("${if (dark) "sombre" else "clair"}, $name")
            }
        }
    }

    @Test
    fun `dialogs at 200 percent - texts whole, buttons at least 48 dp and inside the window`() {
        val dialogs = listOf(
            Triple("confirmation d'import", DataSettingsUi(pendingImport = summary), R.string.data_import_confirm),
            Triple("suppression 1", DataSettingsUi(wipeStep = WipeStep.FIRST), R.string.data_wipe_continue),
            Triple("suppression 2", DataSettingsUi(wipeStep = WipeStep.FINAL), R.string.data_wipe_confirm)
        )
        for (dark in listOf(false, true)) {
            for ((name, ui, confirm) in dialogs) {
                showData(ui, dark)
                composeRule.onNode(isDialog()).assertExists()
                assertNoDefect("${if (dark) "sombre" else "clair"}, dialogue $name")
                val window = composeRule.onNode(isDialog()).fetchSemanticsNode().boundsInRoot
                for (id in listOf(confirm, R.string.data_cancel)) {
                    val button = composeRule.onNode(hasText(text(id)) and hasClickAction())
                    button.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
                    val bounds = button.fetchSemanticsNode().boundsInRoot
                    assertTrue(
                        "$name : « ${text(id)} » sort du dialogue ($bounds hors de $window)",
                        bounds.left >= window.left - 1f && bounds.right <= window.right + 1f
                    )
                }
                // Dessin du dialogue à 200 % réel, pour l'œil (facultatif : `FUEL_QA_DIR`, chemin absolu).
                System.getenv("FUEL_QA_DIR")?.let { dir ->
                    composeRule.waitForIdle()
                    val activityRoot = composeRule.activity.window.decorView
                    val root = windowRootViews().last { it !== activityRoot && it.isShown }
                    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    root.draw(Canvas(bitmap))
                    val file = java.io.File(dir, "079-qa-dialogue-${name.replace(' ', '-')}-200-$dark.png")
                    file.parentFile?.mkdirs()
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
    }

    /**
     * BUG-152 (préexistant depuis le 017, `AlertDialog` de Material 3) : à 200 %, « Remplacer mes données » passe sur
     * deux lignes et « Annuler », renvoyé à la ligne, est posé par-dessus le bas du bouton. Les deux étapes de la
     * suppression (libellés sur une ligne) ne sont pas touchées.
     */
    @Ignore("BUG-152 : boutons du dialogue d'import superposés à 200 %")
    @Test
    fun `dialog buttons never overlap at 200 percent`() {
        val dialogs = listOf(
            Triple("confirmation d'import", DataSettingsUi(pendingImport = summary), R.string.data_import_confirm),
            Triple("suppression 1", DataSettingsUi(wipeStep = WipeStep.FIRST), R.string.data_wipe_continue),
            Triple("suppression 2", DataSettingsUi(wipeStep = WipeStep.FINAL), R.string.data_wipe_confirm)
        )
        for ((name, ui, confirm) in dialogs) {
            showData(ui, dark = false)
            val confirmBounds =
                composeRule.onNode(hasText(text(confirm)) and hasClickAction()).fetchSemanticsNode().boundsInRoot
            val cancelBounds = composeRule.onNode(hasText(text(R.string.data_cancel)) and hasClickAction())
                .fetchSemanticsNode().boundsInRoot
            val overlap = confirmBounds.intersect(cancelBounds)
            assertTrue(
                "$name : « ${text(confirm)} » ($confirmBounds) et « Annuler » ($cancelBounds) se chevauchent",
                overlap.width <= 1f || overlap.height <= 1f
            )
        }
    }

    @Test
    fun `double confirmation at 200 percent - continue then delete, cancel at each step (ENF-4)`() {
        showData(DataSettingsUi(), dark = true)
        composeRule.onNode(hasText(text(R.string.data_wipe_button)) and hasClickAction()).performScrollTo()
            .performClick()
        showData(DataSettingsUi(wipeStep = WipeStep.FIRST), dark = true)
        composeRule.onNode(hasText(text(R.string.data_wipe_continue)) and hasClickAction()).performClick()
        composeRule.onNode(hasText(text(R.string.data_cancel)) and hasClickAction()).performClick()
        showData(DataSettingsUi(wipeStep = WipeStep.FINAL), dark = true)
        composeRule.onNode(hasText(text(R.string.data_wipe_confirm)) and hasClickAction()).performClick()
        composeRule.onNode(hasText(text(R.string.data_cancel)) and hasClickAction()).performClick()
        showData(DataSettingsUi(pendingImport = summary), dark = true)
        composeRule.onNode(hasText(text(R.string.data_import_confirm)) and hasClickAction()).performClick()
        composeRule.onNode(hasText(text(R.string.data_cancel)) and hasClickAction()).performClick()
        assertEquals(
            listOf(
                "requestWipe",
                "continueWipe",
                "cancelWipe",
                "confirmWipe",
                "cancelWipe",
                "confirmImport",
                "cancelImport"
            ),
            calls
        )
    }

    @Test
    fun `method and about at 200 percent keep every text whole, light and dark`() {
        for (dark in listOf(false, true)) {
            show(dark) { MethodScreen(onBack = {}) }
            assertNoDefect("${if (dark) "sombre" else "clair"}, méthode")
            show(dark) { AboutScreen(onBack = {}, onOpenUrl = {}) }
            assertNoDefect("${if (dark) "sombre" else "clair"}, à propos")
        }
    }

    @Test
    fun `section titles stay announced as headings`() {
        showData(DataSettingsUi(), dark = false)
        for (id in listOf(R.string.data_export_title, R.string.data_import_title, R.string.data_wipe_title)) {
            composeRule.onNode(hasText(text(id)) and isHeading()).assertExists()
        }
        show(dark = false) { AboutScreen(onBack = {}, onOpenUrl = {}) }
        for (id in listOf(
            R.string.about_disclaimer_title,
            R.string.about_services_title,
            R.string.about_icons_title,
            R.string.about_font_title,
            R.string.about_licenses_title
        )) {
            composeRule.onNode(hasText(text(id)) and isHeading()).assertExists()
        }
        show(dark = false) { MethodScreen(onBack = {}) }
        for (id in listOf(R.string.method_cycling_title, R.string.method_version_title)) {
            composeRule.onNode(hasText(text(id)) and isHeading()).assertExists()
        }
    }

    /** CA1 : aucun pixel citron dans « Supprimer toutes mes données » ni dans les boutons des deux confirmations. */
    @Test
    fun `delete all is never lime, on the screen and in both confirmations`() {
        val lime = Color(0xFFC8F03C)

        // `captureToImage` n'aboutit pas sous Robolectric ici : on dessine la fenêtre (écran ou dialogue) nous-mêmes.
        fun assertNoLime(what: String, @StringRes id: Int, inDialog: Boolean) {
            composeRule.waitForIdle()
            val bounds = composeRule.onNode(hasText(text(id)) and hasClickAction()).fetchSemanticsNode().boundsInWindow
            // BUG-152 : « Annuler » (citron en sombre) peut recouvrir le bas du bouton ; on ne compte pas ses pixels.
            val cancel = if (inDialog) {
                composeRule.onNode(hasText(text(R.string.data_cancel)) and hasClickAction()).fetchSemanticsNode()
                    .boundsInWindow
            } else {
                null
            }
            val activityRoot = composeRule.activity.window.decorView
            val root = if (inDialog) windowRootViews().last { it !== activityRoot && it.isShown } else activityRoot
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            var limeCount = 0
            for (x in bounds.left.toInt().coerceAtLeast(0) until bounds.right.toInt().coerceAtMost(bitmap.width)) {
                for (y in bounds.top.toInt().coerceAtLeast(0) until bounds.bottom.toInt().coerceAtMost(bitmap.height)) {
                    if (cancel != null && cancel.contains(Offset(x.toFloat(), y.toFloat()))) continue
                    val c = Color(bitmap.getPixel(x, y))
                    if (abs(c.red - lime.red) < 0.08f && abs(c.green - lime.green) < 0.08f &&
                        abs(c.blue - lime.blue) < 0.08f
                    ) {
                        limeCount++
                    }
                }
            }
            assertTrue("$what : bouton introuvable dans le dessin ($bounds)", bounds.width > 0f && bounds.height > 0f)
            assertEquals("$what : pixels citron", 0, limeCount)
        }
        for (dark in listOf(false, true)) {
            showData(DataSettingsUi(), dark)
            composeRule.onNode(hasText(text(R.string.data_wipe_button)) and hasClickAction()).performScrollTo()
            assertNoLime("écran ($dark)", R.string.data_wipe_button, inDialog = false)
            showData(DataSettingsUi(wipeStep = WipeStep.FIRST), dark)
            assertNoLime("étape 1 ($dark)", R.string.data_wipe_continue, inDialog = true)
            showData(DataSettingsUi(wipeStep = WipeStep.FINAL), dark)
            assertNoLime("étape 2 ($dark)", R.string.data_wipe_confirm, inDialog = true)
            showData(DataSettingsUi(pendingImport = summary), dark)
            assertNoLime("import ($dark)", R.string.data_import_confirm, inDialog = true)
        }
        // Témoin : la mesure voit bien le citron là où il y en a (« Exporter » en sombre, fond citron).
        showData(DataSettingsUi(), dark = true)
        val exportFails = runCatching { assertNoLime("témoin", R.string.data_export_button, inDialog = false) }
        assertTrue("le témoin « Exporter » (citron en sombre) devrait être détecté", exportFails.isFailure)
    }

    @Test
    fun `colours actually used by the three pages reach AA, light and dark`() {
        for (dark in listOf(false, true)) {
            lateinit var palette: FuelPalette
            var dialog = Color.Unspecified
            show(dark) {
                palette = LocalFuelPalette.current
                dialog = AlertDialogDefaults.containerColor
            }
            val p = palette
            val text = mapOf(
                "intro sur le fond" to (p.onSurfaceVariant to p.background),
                "titre de bloc" to (p.onSurface to p.surface),
                "explication du bloc" to (p.onSurfaceVariant to p.surface),
                "Supprimer (Danger) dans le bloc" to (p.error to p.surface),
                "Importer (Outline) dans le bloc" to (p.onSurface to p.surface),
                "Exporter (Primary)" to (p.onPrimary to p.primary),
                "phrase « en cours » sur le fond" to (p.onSurface to p.background),
                "message réussi" to (p.onSurface to p.inTargetContainer),
                "bandeau d'erreur" to (p.onSurface to p.errorContainer),
                "dialogue : titre" to (p.onSurface to dialog),
                "dialogue : texte" to (p.onSurfaceVariant to dialog),
                "dialogue : action Danger" to (p.error to dialog),
                "dialogue : Annuler (Text)" to (p.accentText to dialog),
                "lien accentText sur le fond" to (p.accentText to p.background),
                "version du moteur" to (p.onSurfaceVariant to p.surface)
            )
            val graphics = mapOf(
                "coche du message réussi" to (p.inTarget to p.inTargetContainer),
                "icône du bandeau d'erreur" to (p.onErrorContainer to p.errorContainer),
                "barre de progression sur sa piste" to (p.accentText to p.surfaceContainerHighest),
                "contour Danger sur le bloc" to (p.error to p.surface),
                "chevron des liens" to (p.accentText to p.background)
            )
            val mode = if (dark) "sombre" else "clair"
            text.forEach { (what, pair) ->
                val r = contrast(pair.first, pair.second.compositeOver(p.background))
                assertTrue("$mode, $what : ${"%.2f".format(r)} < 4,5", r >= 4.5)
            }
            graphics.forEach { (what, pair) ->
                val r = contrast(pair.first, pair.second)
                assertTrue("$mode, $what : ${"%.2f".format(r)} < 3", r >= 3.0)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }
}

package app.fuel.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ticket 060, CA5 : police du téléphone à 200 % sur 360 dp. Le groupe de choix passe en plusieurs rangées, champs et
 * aides passent à la ligne, aucun texte n'est tronqué, ne déborde ni n'est coupé au milieu d'un mot ; la bande de la
 * semaine plafonne son échelle à 130 %. Graphisme natif : mesures faites avec la vraie police (`FontRenderingTest`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h2400dp-xxhdpi", fontScale = 2.0f)
class KitInputsLargeFontTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent { FuelTheme(darkTheme = dark) { Surface { content() } } }
        composeRule.waitForIdle()
    }

    /** Défauts de mise en page de chaque texte affiché (même règle que `ThemeJTextOverflowQaTest`). */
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
                if (widest >
                    layout.size.width + 1f
                ) {
                    add(
                        "« $label » : déborde en largeur ($widest > ${layout.size.width}, contrainte ${layout.layoutInput.constraints})"
                    )
                }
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

    @Test
    fun `catalogue at 200 percent keeps every text whole`() {
        show { KitInputsCatalog() }
        val defects = textDefects()
        assertTrue("textes abîmés à 200 % :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    @Test
    fun `choice group at 200 percent goes on several rows`() {
        show {
            ChoiceGroup(
                KitInputsSamples.sports,
                KitInputsSamples.Sport.Cycling,
                {},
                Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.screenMargin),
                variant = ChoiceGroupVariant.Prominent
            )
        }
        val tops = listOf("Vélo", "Course à pied", "Trail").map {
            composeRule.onNodeWithText(it).getUnclippedBoundsInRoot().top
        }
        assertTrue("plusieurs rangées attendues, hauts : $tops", tops.distinct().size > 1)
    }

    @Test
    fun `field label and help wrap at 200 percent instead of being cut`() {
        val label = "Facteur d'intensité moyen de la séance (IF)"
        val help = "Puissance normalisée divisée par la FTP de ton profil"
        show {
            FuelNumberField(
                value = "0,70",
                onValueChange = {},
                label = label,
                supportingText = help,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(FuelDimens.screenMargin)
            )
        }
        val lines = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), true)
            .fetchSemanticsNodes().associate { node ->
                val results = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
                results.first().layoutInput.text.text to results.first().lineCount
            }
        assertTrue("le libellé passe à la ligne : $lines", (lines[label] ?: 0) > 1)
        assertTrue("l'aide passe à la ligne : $lines", (lines[help] ?: 0) > 1)
        val defects = textDefects()
        assertTrue(defects.joinToString("\n"), defects.isEmpty())
    }

    @Test
    fun `week strip caps its font scale at 130 percent`() {
        var scale by mutableFloatStateOf(1.3f)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                FuelTheme { Surface { WeekStrip(KitInputsSamples.week, KitInputsSamples.today) } }
            }
        }
        val day = "jeudi 3 décembre, aucune séance"
        val at130 = composeRule.onNodeWithContentDescription(day).getUnclippedBoundsInRoot().height
        scale = 2f
        composeRule.waitForIdle()
        val at200 = composeRule.onNodeWithContentDescription(day).getUnclippedBoundsInRoot().height
        assertEquals("même hauteur à 200 % qu'à 130 %", at130, at200)
        scale = 1f
        composeRule.waitForIdle()
        val at100 = composeRule.onNodeWithContentDescription(day).getUnclippedBoundsInRoot().height
        assertEquals("cellule de 52 dp à 100 %", WeekStripDefaults.cellHeight, at100)
    }
}

package app.fuel.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.domain.ProfileForm
import app.fuel.engine.Sport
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
 * QA du ticket 097 (`docs/tests.md` §83) : section « Glucides pendant l'effort » de l'écran Profil, rendu natif de
 * Robolectric sur 360 dp, police 100 % et 200 %, clair et sombre : titre, libellé et aide entiers (ni débordement, ni
 * mot coupé, ni points de suspension), ligne ≥ 48 dp, case décochée par défaut, texte exact de l'aide.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xxhdpi")
class TrainedGutQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int): String = composeRule.activity.getString(id)

    @Test
    fun `carb section is whole at 100 and 200 percent, light and dark`() {
        val form = ProfileForm(mainSport = Sport.CYCLING, ftpText = "250", weightText = "70")
        val variant = mutableStateOf(1f to false)
        composeRule.setContent {
            val (scale, dark) = variant.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                FuelTheme(darkTheme = dark) {
                    Surface {
                        ProfileContent(state = ProfileUiState(form, form), onEdit = {}, onSave = {}, onBack = {})
                    }
                }
            }
        }
        val title = text(R.string.profile_carbs_title)
        val label = text(R.string.profile_trained_gut)
        for (scale in listOf(1f, 2f)) {
            for (dark in listOf(false, true)) {
                variant.value = scale to dark
                composeRule.waitForIdle()
                val where = "police ${(scale * 100).toInt()} %, ${if (dark) "sombre" else "clair"}"
                composeRule.onNodeWithText(title).performScrollTo()
                val row = composeRule.onNode(hasText(label) and isToggleable())
                row.performScrollTo().assertIsOff().assertHeightIsAtLeast(48.dp)
                val defects = listOf(title, label, HELP_START).flatMap { defectsOf(it) }
                assertTrue("$where : $defects", defects.isEmpty())
            }
        }
    }

    /**
     * Texte exact de l'aide (valeurs lues dans le moteur, espaces insécables avant les unités et dans « 2 h 30 »).
     * Ticket 084-j (relecture PO du 084-f, Q1) : la natation devenue visible, l'aide cite aussi son plafond en eau libre.
     */
    @Test
    fun `help text is exact`() {
        val form = ProfileForm(mainSport = Sport.CYCLING)
        composeRule.setContent {
            FuelTheme { ProfileContent(state = ProfileUiState(form, form), onEdit = {}, onSave = {}, onBack = {}) }
        }
        val node = composeRule.onNodeWithText(HELP_START, substring = true, useUnmergedTree = true)
            .performScrollTo().fetchSemanticsNode()
        val help = node.config[SemanticsProperties.Text].joinToString()
        assertEquals(
            "Coche si tu t'es habitué à prendre beaucoup de glucides à l'effort sans troubles digestifs. " +
                "À vélo avec capteur de puissance, ta cible peut alors monter jusqu'à 120 g/h à partir de " +
                "2 h 30, au lieu de 90 g/h ; en natation en eau libre avec ravitaillement, jusqu'à 90 g/h " +
                "au-delà de 2 h 30, dans la limite de 60 g par arrêt. Désactivé par défaut.",
            help
        )
    }

    private fun defectsOf(start: String): List<String> {
        val node = composeRule.onNodeWithText(start, substring = true, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val layout = results.firstOrNull() ?: return listOf("« $start » : pas de mise en page")
        val text = layout.layoutInput.text.text
        return buildList {
            val widest =
                (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
            if (widest > layout.size.width + 1f) add("« $start » : déborde en largeur")
            if (layout.multiParagraph.height > layout.size.height + 1f) add("« $start » : déborde en hauteur")
            if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $start » : tronqué (…)")
            (0 until layout.lineCount - 1).forEach { line ->
                val end = layout.getLineEnd(line)
                if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) {
                    add("« $start » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                }
            }
        }
    }

    private companion object {
        const val HELP_START = "Coche si tu t'es habitué"
    }
}

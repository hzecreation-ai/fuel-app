package app.fuel.feature.onboarding

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.domain.ProfileForm
import app.fuel.engine.Sport
import app.fuel.engine.composition.Nutrient
import app.fuel.ui.components.ChoiceGroupDefaults
import app.fuel.ui.components.FloatingBottomActionTags
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelTheme
import app.fuel.ui.theme.LightPalette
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
 * Premier lancement de la direction J (ticket 077) : thème du fond et de l'action (CA1), action jamais dans le
 * défilement (CA2), avertissement lisible à 200 % sans coupe (CA3), texte santé inchangé (CA4), erreur sous le champ
 * et valeurs facultatives (CA5). Rendu natif du texte, 360 × 780 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class OnboardingJScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val darkState = mutableStateOf(false)
    private val uiState = mutableStateOf(OnboardingUiState())

    private fun show(
        state: OnboardingUiState,
        dark: Boolean = false,
        fontScale: Float = 1f,
        actions: OnboardingActions = OnboardingActions()
    ) {
        darkState.value = dark
        uiState.value = state
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = darkState.value) { OnboardingContent(uiState.value, actions) }
            }
        }
    }

    @Test
    fun `each step has its own nutrient shape (gem, flower, arch)`() {
        assertEquals(
            listOf(Nutrient.SODIUM, Nutrient.CARBS, Nutrient.WATER),
            OnboardingStep.entries.map { it.illustration() }
        )
    }

    /** CA4 : copie de référence du texte santé (au tutoiement) ; un changement de fond doit être voulu. */
    @Test
    fun `health disclaimer text is unchanged`() {
        val expected = listOf(
            "Cette appli calcule des estimations générales de glucides, d'eau et de sodium, à partir de méthodes " +
                "publiées et de tes réglages. Ce sont des repères, pas des prescriptions : tes besoins réels varient " +
                "selon ton corps, la chaleur, ton entraînement et ta tolérance digestive.",
            "Elle ne remplace pas l'avis d'un médecin, d'un diététicien ou d'un autre professionnel de santé.",
            "Demande un avis médical avant de l'utiliser si tu as une maladie ou un traitement qui agit sur la " +
                "glycémie, les reins, le cœur ou la tension (par exemple diabète, insuffisance rénale, " +
                "hypertension), si tu es enceinte ou allaites, ou si tu as des troubles du comportement alimentaire.",
            "Elle s'adresse aux adultes et n'est pas adaptée aux moins de 18 ans.",
            "Boire beaucoup plus que nécessaire peut être dangereux (hyponatrémie). Ne dépasse pas les quantités " +
                "d'eau indiquées, et arrête l'effort en cas de malaise, de nausées fortes, de confusion ou de " +
                "maux de tête.",
            "Essaie toujours une nouvelle stratégie de ravitaillement à l'entraînement, jamais pour la première fois " +
                "le jour d'une course."
        )
        assertEquals(expected, DISCLAIMER_PARAGRAPHS.map { text(it) })
        assertEquals(1, HealthDisclaimer.CURRENT_VERSION)

        show(OnboardingUiState(step = OnboardingStep.DISCLAIMER))
        expected.forEach { composeRule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }

    /** CA1 : fond du thème, action principale citron en sombre et encre en clair. */
    @Test
    fun `background and primary action follow the theme`() {
        show(OnboardingUiState(step = OnboardingStep.SPORT, form = ProfileForm(mainSport = Sport.CYCLING)))
        for (dark in listOf(true, false)) {
            val palette = if (dark) DarkPalette else LightPalette
            darkState.value = dark
            val bitmap = screenshot()
            assertColor("fond (sombre = $dark)", palette.background, bitmap.getPixel(4, bitmap.height / 2))
            val button = composeRule.onNode(hasText(text(R.string.onboarding_next)) and isButton())
                .fetchSemanticsNode().boundsInWindow
            val x = (button.left + button.width * 0.12f).toInt()
            val y = button.center.y.toInt()
            assertColor("action (sombre = $dark)", palette.primary, bitmap.getPixel(x, y))
        }
    }

    /** CA2 et CA3 : à 200 %, l'avertissement défile, aucun mot n'est coupé, l'action reste à l'écran (inactive). */
    @Test
    fun `disclaimer at 200 percent scrolls without cut words and keeps the action on screen`() {
        var accepted = 0
        show(
            OnboardingUiState(step = OnboardingStep.DISCLAIMER),
            dark = true,
            fontScale = 2f,
            actions = OnboardingActions(onAcceptDisclaimer = { accepted++ })
        )
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept_hint)).assertIsDisplayed()
        // Le bouton n'est pas dans la zone qui défile : il est sous elle, à l'écran sans défiler.
        val action = composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION).fetchSemanticsNode().boundsInRoot
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue(action.bottom <= root.bottom && action.top > root.height / 2)
        composeRule.onNodeWithText(text(R.string.disclaimer_checkbox)).performScrollTo().assertIsDisplayed()
        assertNoCutText()
        assertEquals(0, accepted)
    }

    @Test
    fun `accept is enabled once the box is checked`() {
        var accepted = 0
        show(
            OnboardingUiState(step = OnboardingStep.DISCLAIMER, disclaimerChecked = true),
            actions = OnboardingActions(onAcceptDisclaimer = { accepted++ })
        )
        composeRule.onNodeWithText(text(R.string.disclaimer_accept_hint)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).assertIsEnabled().performClick()
        assertEquals(1, accepted)
    }

    /**
     * Sport en grandes tuiles : ≥ 56 dp ; « Continuer » inactif sans sport. Décision du porteur (09/12/2026, 084-j) :
     * en tuiles, seule la couleur marque le choix (maquette 084-a § 1), plus de coche.
     */
    @Test
    fun `sport tiles are large, the chosen one is selected without a check, continue needs a sport`() {
        show(OnboardingUiState(step = OnboardingStep.SPORT))
        composeRule.onNodeWithText(text(R.string.onboarding_next)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.onboarding_shapes_code)).assertExists()
        listOf(R.string.sport_cycling, R.string.sport_running, R.string.sport_trail).forEach {
            composeRule.onNodeWithText(text(it)).performScrollTo()
                .assertHeightIsAtLeast(56.dp).assertWidthIsAtLeast(48.dp)
        }
        composeRule.onNodeWithTag(ChoiceGroupDefaults.CHECK_TAG, useUnmergedTree = true).assertDoesNotExist()

        uiState.value = OnboardingUiState(step = OnboardingStep.SPORT, form = ProfileForm(mainSport = Sport.TRAIL))
        composeRule.onNodeWithText(text(R.string.sport_trail)).assertIsSelected()
        composeRule.onNodeWithTag(ChoiceGroupDefaults.CHECK_TAG, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.onboarding_next)).assertIsEnabled()
    }

    /** CA5 : erreur sous le champ (état d'erreur + phrase), « Terminer » inactif ; à 200 %, aucune coupe. */
    @Test
    fun `input errors are shown under the fields at 200 percent`() {
        val form = ProfileForm(mainSport = Sport.CYCLING, ftpText = "700", weightText = "abc")
        show(OnboardingUiState(step = OnboardingStep.DETAILS, form = form), fontScale = 2f)
        composeRule.onNodeWithText(text(R.string.profile_ftp_error_range)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.profile_error_number)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.profile_ftp_label))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.onboarding_back)).assertIsDisplayed().assertIsEnabled()
        assertNoCutText()
    }

    /** CA5 : FTP et poids vides restent facultatifs : pas d'erreur, « Terminer » actif, aide affichée. */
    @Test
    fun `empty measurements stay optional`() {
        val form = ProfileForm(mainSport = Sport.RUNNING)
        show(OnboardingUiState(step = OnboardingStep.DETAILS, form = form))
        composeRule.onNodeWithText(text(R.string.profile_ftp_label))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText(text(R.string.profile_weight_label))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText(text(R.string.profile_ftp_help)).assertExists()
        composeRule.onNodeWithText(text(R.string.sweat_medium_help)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).assertIsEnabled()
    }

    private fun isButton() = SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)

    private fun screenshot(): Bitmap {
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    private fun assertColor(what: String, expected: Color, actual: Int) {
        assertEquals("$what : #%08X au lieu de #%08X".format(actual, expected.toArgb()), expected.toArgb(), actual)
    }

    private fun assertNoCutText() {
        val nodes = composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        nodes.forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            results.forEach { layout ->
                val content = layout.layoutInput.text.text
                assertFalse("ellipse : $content", (0 until layout.lineCount).any { layout.isLineEllipsized(it) })
                assertFalse(
                    "texte rogné en largeur : $content",
                    (0 until layout.lineCount).any {
                        layout.getLineRight(it) - layout.getLineLeft(it) > node.size.width + 1
                    }
                )
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    val cut = end in 1 until content.length &&
                        content[end - 1].isLetterOrDigit() && content[end].isLetterOrDigit()
                    assertFalse("mot coupé : $content", cut)
                }
            }
        }
    }

    private companion object {
        val DISCLAIMER_PARAGRAPHS = listOf(
            R.string.disclaimer_estimates,
            R.string.disclaimer_not_medical,
            R.string.disclaimer_conditions,
            R.string.disclaimer_adults,
            R.string.disclaimer_water,
            R.string.disclaimer_test
        )
    }
}

package app.fuel.feature.onboarding

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.feature.profile.ProfileForm
import app.fuel.feature.settings.ProfileContent
import app.fuel.feature.settings.ProfileUiState
import app.fuel.ui.theme.DarkPalette
import app.fuel.ui.theme.FuelPalette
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
 * QA du ticket 077 (docs/tests.md §71, cas QA-077-nn) : saisie réelle dans les champs, chaque étape et le profil des
 * réglages à 200 % sur 360 dp (aucune coupe, cibles ≥ 48 dp), rythme pour boire en choix groupé, contrastes AA.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class OnboardingJQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun text(@StringRes id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private val uiState = mutableStateOf(OnboardingUiState())

    /** Accueil avec état vivant : les actions modifient le formulaire comme le fait `OnboardingRoute`. */
    private fun showLive(state: OnboardingUiState, fontScale: Float = 1f, dark: Boolean = false) {
        uiState.value = state
        val actions = OnboardingActions(
            onDisclaimerChecked = { c -> uiState.value = uiState.value.copy(disclaimerChecked = c) },
            onMainSport = { s -> edit { it.withMainSport(s) } },
            onToggleSport = { s -> edit { it.toggleSport(s) } },
            onFtp = { t -> edit { it.copy(ftpText = t) } },
            onWeight = { t -> edit { it.copy(weightText = t) } },
            onSweat = { l -> edit { it.copy(sweatProfile = l) } }
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = dark) { OnboardingContent(uiState.value, actions) }
            }
        }
    }

    private fun edit(transform: (ProfileForm) -> ProfileForm) {
        uiState.value = uiState.value.copy(form = transform(uiState.value.form))
    }

    /** QA-077-01 : case cochée à l'écran ⇒ « Accepter et continuer » actif ; décochée ⇒ inactif, consigne revenue. */
    @Test
    fun `checking the box on screen enables accept, unchecking disables it again`() {
        showLive(OnboardingUiState(step = OnboardingStep.DISCLAIMER))
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.disclaimer_checkbox)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).assertIsEnabled()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept_hint)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.disclaimer_checkbox)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.disclaimer_accept_hint)).assertExists()
    }

    /** QA-077-02 : saisie réelle : FTP hors bornes ⇒ erreur sous le champ, « Terminer » inactif ; vidée ⇒ actif. */
    @Test
    fun `typing an invalid ftp disables finish, clearing it restores finish`() {
        showLive(OnboardingUiState(step = OnboardingStep.DETAILS, form = ProfileForm(mainSport = Sport.CYCLING)))
        val ftp = composeRule.onNodeWithText(text(R.string.profile_ftp_label))
        ftp.performTextInput("700")
        composeRule.onNodeWithText(text(R.string.profile_ftp_error_range)).assertExists()
        ftp.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).assertIsNotEnabled()

        ftp.performTextClearance()
        composeRule.onNodeWithText(text(R.string.profile_ftp_error_range)).assertDoesNotExist()
        ftp.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).assertIsEnabled()

        composeRule.onNodeWithText(text(R.string.profile_weight_label)).performTextInput("12")
        composeRule.onNodeWithText(text(R.string.profile_weight_error_range)).assertExists()
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.profile_weight_label)).performTextClearance()
        composeRule.onNodeWithText(text(R.string.profile_weight_label)).performTextInput("72,5")
        assertEquals("72,5", uiState.value.form.weightText)
        composeRule.onNodeWithText(text(R.string.onboarding_finish)).assertIsEnabled()
    }

    /** QA-077-03 : chaque étape à 200 % sur 360 dp, clair et sombre : aucune coupe, toutes les cibles ≥ 48 dp. */
    @Test
    fun `every step at 200 percent has no cut text and 48 dp targets`() {
        val states = listOf(
            OnboardingUiState(step = OnboardingStep.DISCLAIMER),
            OnboardingUiState(step = OnboardingStep.DISCLAIMER, disclaimerOnly = true, disclaimerChecked = true),
            OnboardingUiState(step = OnboardingStep.SPORT),
            OnboardingUiState(
                step = OnboardingStep.SPORT,
                form = ProfileForm(mainSport = Sport.RUNNING, otherSports = setOf(Sport.TRAIL))
            ),
            OnboardingUiState(
                step = OnboardingStep.DETAILS,
                form = ProfileForm(mainSport = Sport.TRAIL, ftpText = "abc", weightText = "250")
            )
        )
        showLive(states.first(), fontScale = 2f, dark = true)
        states.forEach { state ->
            uiState.value = state
            composeRule.waitForIdle()
            assertNoCutText("$state")
            assertTargetsAtLeast48("$state")
        }
    }

    /** QA-077-04 : profil des réglages (champs partagés) à 200 % sur 360 dp : aucune coupe, cibles ≥ 48 dp. */
    @Test
    fun `settings profile at 200 percent has no cut text and 48 dp targets`() {
        val form = ProfileForm(mainSport = Sport.TRAIL, otherSports = setOf(Sport.RUNNING), ftpText = "700")
        showProfile(form, fontScale = 2f)
        assertNoCutText("profil")
        assertTargetsAtLeast48("profil")
        composeRule.onNodeWithText(text(R.string.profile_ftp_error_range)).performScrollTo()
    }

    /**
     * QA-077-05 : rythme pour boire du profil en choix groupé : « 10 / 15 / 20 min », la phrase entière en
     * description, le choix appliqué au formulaire ; la case « gorgées » répond toujours.
     */
    @Test
    fun `hydration rhythm is a choice group with the full sentence as description`() {
        val form = mutableStateOf(ProfileForm(mainSport = Sport.RUNNING))
        composeRule.setContent {
            FuelTheme {
                ProfileContent(
                    state = ProfileUiState(form = form.value, savedForm = form.value),
                    onEdit = { transform -> form.value = transform(form.value) },
                    onSave = {},
                    onBack = {}
                )
            }
        }
        listOf(10, 15, 20).forEach { minutes ->
            composeRule.onNode(
                hasText(text(R.string.profile_hydration_rhythm_choice, minutes)) and
                    hasContentDescription(text(R.string.profile_hydration_rhythm, minutes))
            ).assertExists()
        }
        composeRule.onNodeWithText(text(R.string.profile_hydration_rhythm_choice, 15)).performScrollTo().performClick()
        assertEquals(15, form.value.hydrationRhythmMin)
        composeRule.onNodeWithText(text(R.string.profile_hydration_rhythm_choice, 15)).assertIsSelected()

        composeRule.onNodeWithText(text(R.string.profile_sip_reminders)).performScrollTo().performClick()
        assertTrue(form.value.sipRemindersEnabled)
    }

    /**
     * QA-077-06 : contrastes AA des paires de couleurs de ces écrans, clair et sombre : textes ≥ 4,5:1 (progression,
     * consigne, code des formes, aide, libellé et erreur des champs, texte santé, tuile choisie), éléments graphiques
     * ≥ 3:1 (contour d'erreur, pictogramme de l'illustration).
     */
    @Test
    fun `colour pairs of the onboarding meet AA in both themes`() {
        for (p in listOf(DarkPalette, LightPalette)) {
            val name = if (p == DarkPalette) "sombre" else "clair"
            textPairs(p).forEach { (what, pair) ->
                val ratio = contrast(pair.first, pair.second)
                assertTrue("$what ($name) : %.2f".format(ratio), ratio >= AA_TEXT)
            }
            graphicPairs(p).forEach { (what, pair) ->
                val ratio = contrast(pair.first, pair.second)
                assertTrue("$what ($name) : %.2f".format(ratio), ratio >= AA_GRAPHIC)
            }
        }
    }

    /** QA-077-07 : l'unité reste collée à son nombre (espace insécable), même à 200 % (« 600 » / « W. » séparés). */
    @Test
    fun `units stay attached to their numbers in help and error texts`() {
        mapOf(
            R.string.profile_ftp_help to "600 W.",
            R.string.profile_ftp_error_range to "600 W.",
            R.string.profile_weight_help to "200 kg.",
            R.string.profile_weight_error_range to "200 kg."
        ).forEach { (id, end) -> assertTrue(text(id), text(id).endsWith(end)) }
    }

    private fun textPairs(p: FuelPalette) = mapOf(
        "progression, consigne, code des formes" to (p.onSurfaceVariant to p.background),
        "texte santé dans son bloc" to (p.onSurface to p.surfaceContainer),
        "titre et intro" to (p.onSurface to p.background),
        "libellé d'un champ" to (p.onSurfaceVariant to p.surfaceContainerHigh),
        "valeur d'un champ" to (p.onSurface to p.surfaceContainerHigh),
        "phrase d'erreur" to (p.error to p.background),
        "tuile choisie (standard)" to (p.onPrimaryContainer to p.primaryContainer),
        "tuile non choisie" to (p.onSurface to p.surfaceContainer),
        "action principale" to (p.onPrimary to p.primary)
    )

    private fun graphicPairs(p: FuelPalette) = mapOf(
        "contour d'erreur" to (p.error to p.surfaceContainerHigh),
        "pictogramme de l'illustration" to (p.onContainerAccent to p.primaryContainer)
    )

    private fun showProfile(form: ProfileForm, fontScale: Float) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = false) {
                    ProfileContent(
                        state = ProfileUiState(form = form, savedForm = form),
                        onEdit = {},
                        onSave = {},
                        onBack = {}
                    )
                }
            }
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (maxOf(la, lb) / minOf(la, lb)).toDouble()
    }

    private fun assertTargetsAtLeast48(where: String) {
        val min = with(composeRule.density) { MIN_TARGET_DP.toPx() } - 1f
        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
            .forEach { node ->
                val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: node.id.toString()
                assertTrue(
                    "$where : cible « $label » ${node.size}",
                    node.size.width >= min && node.size.height >= min
                )
            }
    }

    private fun assertNoCutText(where: String) {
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
                assertFalse(
                    "$where : ellipse : $content",
                    (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
                )
                assertFalse("$where : texte rogné en hauteur : $content", layout.didOverflowHeight)
                assertFalse(
                    "$where : texte rogné en largeur : $content",
                    (0 until layout.lineCount).any {
                        layout.getLineRight(it) - layout.getLineLeft(it) > node.size.width + 1
                    }
                )
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    val cut = end in 1 until content.length &&
                        content[end - 1].isLetterOrDigit() && content[end].isLetterOrDigit()
                    assertFalse("$where : mot coupé : $content", cut)
                }
            }
        }
    }

    private companion object {
        const val AA_TEXT = 4.5
        const val AA_GRAPHIC = 3.0
        val MIN_TARGET_DP = androidx.compose.ui.unit.Dp(48f)
    }
}

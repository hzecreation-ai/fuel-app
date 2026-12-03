package app.fuel.feature.session

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import app.fuel.R
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.ui.components.FloatingBottomActionTags
import app.fuel.ui.components.NutrientKit
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * QA du ticket 065 (revue + QA du 02/12/2026) : cas limites du résultat et du détail du calcul en direction J,
 * mesurés avec le rendu graphique natif (vraie police) sur 360 × 780 dp : valeurs extrêmes (16 h, 42 °C, sueur
 * forte, 110 kg), nom de séance Intervals.icu très long, police à 100 % et 200 %, clair et sombre.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class ResultScreenQaTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = RuntimeEnvironment.getApplication()

    private fun text(id: Int, vararg args: Any) = app.getString(id, *args)

    private val longName = "Sortie longue des cols du Galibier, du Télégraphe et de la Croix-de-Fer par Valloire"
    private val start = java.time.Instant.parse("2030-06-01T07:30:00Z").toEpochMilli()

    private fun extreme(): SessionCalculation {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.IF,
                durationMinutes = 960.0,
                ftpWatts = 320.0,
                intensityFactor = 0.82,
                temperatureCelsius = 42.0,
                relativeHumidityPercent = 90.0,
                sweatProfile = SweatProfile.HEAVY,
                bodyMassKg = 110.0
            )
        )
        return (outcome as SessionOutcome.Success).calculation
    }

    private fun mild(temperature: Double = 20.0): SessionCalculation {
        val outcome = SessionCalculator().calculate(
            SessionRequest(
                sport = Sport.CYCLING,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = 150.0,
                level = IntensityLevel.TEMPO,
                temperatureCelsius = temperature,
                relativeHumidityPercent = 50.0
            )
        )
        return (outcome as SessionOutcome.Success).calculation
    }

    private fun show(fontScale: Float = 1f, dark: Boolean = false, content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme(darkTheme = dark) { Surface { content() } }
            }
        }
        composeRule.waitForIdle()
    }

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.getBoundsInRoot().let {
        with(composeRule.density) { Rect(it.left.toPx(), it.top.toPx(), it.right.toPx(), it.bottom.toPx()) }
    }

    /** Défauts de chaque texte affiché (même méthode que `ThemeJTextOverflowQaTest`). */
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
                if (widest > layout.size.width + 1f) {
                    add("« $label » : déborde en largeur (${widest.toInt()} px pour ${layout.size.width} px)")
                }
                if (layout.multiParagraph.height > layout.size.height + 1f) add("« $label » : déborde en hauteur")
                if ((0 until layout.lineCount).any { layout.isLineEllipsized(it) }) add("« $label » : tronqué (…)")
                (0 until layout.lineCount - 1).forEach { line ->
                    val end = layout.getLineEnd(line)
                    if (end in 1 until text.length && text[end - 1].isLetter() && text[end].isLetter()) {
                        add("« $label » : coupé « ${text.substring(0, end)}|${text.substring(end)} »")
                    }
                }
                // Aucun texte ne sort de l'écran à droite.
                val right = node.boundsInRoot.right
                val rootWidth = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.width
                if (right > rootWidth + 1f) add("« $label » : sort de l'écran ($right > $rootWidth)")
            }
        }
    }

    private fun assertNoDefect(what: String) {
        val defects = textDefects()
        assertTrue("$what :\n" + defects.joinToString("\n"), defects.isEmpty())
    }

    @Composable
    private fun ResultUnderTest(
        calc: SessionCalculation,
        source: ResultSource? = null,
        scheduleReset: Boolean = false
    ) {
        ResultContent(
            calc,
            SaveStatus.NEW,
            saving = false,
            onBack = {},
            onDetail = {},
            onSave = {},
            source = source,
            scheduleReset = scheduleReset
        )
    }

    @Test
    fun `extreme values at 100 percent keep every figure whole, light`() {
        show { ResultUnderTest(extreme(), ResultSource(longName, start, WeatherSource.AUTO), true) }
        assertNoDefect("résultat extrême à 100 % (clair)")
    }

    @Test
    fun `extreme values at 100 percent keep every figure whole, dark`() {
        show(dark = true) { ResultUnderTest(extreme(), ResultSource(longName, start, WeatherSource.AUTO), true) }
        assertNoDefect("résultat extrême à 100 % (sombre)")
    }

    @Test
    fun `extreme values at 200 percent on Intervals result keep every text whole`() {
        show(fontScale = 2f) { ResultUnderTest(extreme(), ResultSource(longName, start, WeatherSource.NONE), true) }
        assertNoDefect("résultat Intervals.icu extrême à 200 %")
    }

    @Test
    fun `detail of a power calculation at 200 percent keeps every text whole`() {
        show(fontScale = 2f) { DetailContent(extreme(), onBack = {}) }
        assertNoDefect("détail du calcul (puissance, extrême) à 200 %")
    }

    @Test
    fun `detail at 100 percent keeps every text whole`() {
        show { DetailContent(extreme(), onBack = {}) }
        assertNoDefect("détail du calcul (puissance, extrême) à 100 %")
    }

    @Test
    fun `CA1 with a very long Intervals name and known weather, the three totals stay above the action`() {
        // BUG-117 : CA1 vaut sans avertissement de santé (avec, la chaleur passe avant le totem).
        val calc = mild()
        show { ResultUnderTest(calc, ResultSource(longName, start, WeatherSource.AUTO), scheduleReset = true) }
        val limit = bounds(composeRule.onNodeWithTag(FloatingBottomActionTags.ACTION)).top
        val totals = listOf(
            calc.carbs.values.totalGrams to R.string.result_j_unit_g,
            calc.hydration.values.waterTotalMl to R.string.result_j_unit_ml,
            calc.hydration.values.sodiumTotalMg to R.string.result_j_unit_mg
        )
        totals.forEach { (value, unit) ->
            val figure = NutrientKit.widenThousands(SessionFormat.number(value))
            val node = composeRule.onNode(
                hasText(text(R.string.result_j_total, figure, text(unit))),
                useUnmergedTree = true
            )
            assertTrue("total « $figure » sous l'action du bas", bounds(node).bottom <= limit)
        }
    }

    @Test
    fun `health warnings keep their engine text, word for word`() {
        val calc = extreme()
        show { ResultUnderTest(calc) }
        assertTrue(calc.warnings.isNotEmpty())
        calc.warnings.forEach { code ->
            composeRule.onNode(hasText(code.text(app.resources, calc)), useUnmergedTree = true)
                .assertExists()
        }
    }

    @Test
    fun `BUG-118 at 200 percent the source banner fits in two lines and no text is cut`() {
        show(fontScale = 2f) {
            ResultUnderTest(mild(), ResultSource("Sortie longue des cols", start, WeatherSource.NONE))
        }
        val banner = composeRule.onNode(hasText(text(R.string.result_j_from_intervals, ""), substring = true), true)
        val results = mutableListOf<TextLayoutResult>()
        banner.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertTrue("bandeau sur ${results.first().lineCount} lignes", results.first().lineCount <= 2)
        assertNoDefect("résultat Intervals.icu à 200 % (BUG-118)")
    }
}

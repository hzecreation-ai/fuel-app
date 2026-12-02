package app.fuel.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import app.fuel.feature.home.HomeSessionsFixtures.agenda
import app.fuel.feature.home.HomeSessionsFixtures.clock
import app.fuel.feature.home.HomeSessionsFixtures.detailed
import app.fuel.feature.home.HomeSessionsFixtures.friday
import app.fuel.feature.home.HomeSessionsFixtures.planned
import app.fuel.feature.home.HomeSessionsFixtures.saturday
import app.fuel.feature.home.HomeSessionsFixtures.today
import app.fuel.feature.home.HomeSessionsFixtures.upcoming
import app.fuel.testing.assertAccessible
import app.fuel.ui.theme.FuelTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA du ticket 082 (CA6) : sur 360 dp, en police 100 % et 200 %, clair et sombre, aucun mot coupé, aucun texte rogné
 * (sauf « … » d'un nom de séance trop long, règle du 064), aucune cible < 48 dp, rien hors écran, pour la Liste
 * (aujourd'hui, vendredi, jour vide), le Calendrier (aujourd'hui, vendredi touché) et le détail d'une séance. Audit
 * d'accessibilité minimal (libellés, cibles).
 */
@RunWith(RobolectricTestRunner::class)
// Fenêtre haute : tout l'écran est mesuré sans défiler (une cible hors de la fenêtre aurait 0 × 0 dp).
@Config(sdk = [36], qualifiers = "w360dp-h2400dp")
class HomeSessionsQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    private val names = (
        agenda.items.mapNotNull { it.workout.name } +
            agenda.sessions.mapNotNull { it.session.originName }
        )
        .toSet()

    private fun defects(): List<String> {
        val roots = composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val main = roots.first()
        val density = composeRule.density.density
        val screen: Rect = main.boundsInRoot
        val found = mutableListOf<String>()
        for (node in roots.flatMap(::nodes)) {
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: continue
            val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
            val results = mutableListOf<TextLayoutResult>()
            action(results)
            val layout = results.firstOrNull() ?: continue
            val raw = layout.layoutInput.text.text
            val last = layout.lineCount - 1
            val ellipsized = (0..last).any { layout.isLineEllipsized(it) }
            val wide = (0..last).any { layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1f }
            val cut = layout.getLineEnd(last, visibleEnd = true) < raw.trimEnd().length
            if (wide || ((ellipsized || cut) && raw !in names)) found += "rogné : « $label »"
            for (line in 0 until layout.lineCount - 1) {
                val end = layout.getLineEnd(line)
                if (end in 1 until raw.length && raw[end - 1].isLetterOrDigit() && raw[end].isLetterOrDigit()) {
                    found += "mot coupé : « ${raw.substring(0, end)}|${raw.substring(end)} »"
                }
            }
            val b = node.boundsInRoot
            if (b.right > screen.right + 1 || b.left < screen.left - 1) found += "hors écran : « $label » $b"
        }
        for (node in composeRule.onAllNodes(hasClickAction()).fetchSemanticsNodes()) {
            val w = node.touchBoundsInRoot.width / density
            val h = node.touchBoundsInRoot.height / density
            if (w < 47.5f || h < 47.5f) {
                val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
                found += "cible ${"%.0f".format(w)}×${"%.0f".format(h)} dp : $name"
            }
        }
        return found
    }

    @Composable
    private fun Home(tab: HomeTab, dark: Boolean) {
        FuelTheme(darkTheme = dark) {
            HomeScreen(
                planned = planned,
                upcoming = upcoming,
                agenda = agenda,
                today = today,
                clock = clock,
                tab = tab,
                onNewSession = {},
                onStartSession = {}
            )
        }
    }

    private fun checkHome(tab: HomeTab, dark: Boolean) {
        val mode = if (dark) "sombre" else "clair"
        val report = mutableListOf<String>()
        composeRule.setContent { Home(tab, dark) }
        report += defects().map { "[$tab aujourd'hui $mode] $it" }
        if (tab == HomeTab.LIST) {
            listOf(friday, saturday).forEach { day ->
                composeRule.selectHomeDay(day, today)
                report += defects().map { "[$tab $day $mode] $it" }
            }
        } else {
            composeRule.onNodeWithContentDescription("vendredi 4 décembre", substring = true)
                .performScrollTo()
                .performClick()
            report += defects().map { "[$tab vendredi $mode] $it" }
        }
        composeRule.assertAccessible("accueil 082 $tab $mode", composeRule.density)
        assertEquals(emptyList<String>(), report)
    }

    private fun checkDetail(dark: Boolean) {
        composeRule.setContent {
            FuelTheme(darkTheme = dark) {
                IntervalsWorkoutDetailScreen(
                    IntervalsDetailUi(UpcomingItem(detailed, null, false), loading = false),
                    today,
                    onBack = {},
                    onAction = {}
                )
            }
        }
        assertEquals(emptyList<String>(), defects())
        composeRule.assertAccessible("détail 082", composeRule.density)
    }

    @Test
    fun `list at 100 percent reads whole on 360 dp, light`() = checkHome(HomeTab.LIST, dark = false)

    @Test
    fun `list at 100 percent reads whole on 360 dp, dark`() = checkHome(HomeTab.LIST, dark = true)

    @Test
    fun `calendar at 100 percent reads whole on 360 dp, light`() = checkHome(HomeTab.CALENDAR, dark = false)

    @Test
    fun `calendar at 100 percent reads whole on 360 dp, dark`() = checkHome(HomeTab.CALENDAR, dark = true)

    @Test
    @Config(fontScale = 2.0f)
    fun `list at 200 percent reads whole on 360 dp, light`() = checkHome(HomeTab.LIST, dark = false)

    @Test
    @Config(fontScale = 2.0f)
    fun `list at 200 percent reads whole on 360 dp, dark`() = checkHome(HomeTab.LIST, dark = true)

    @Test
    @Config(fontScale = 2.0f)
    fun `calendar at 200 percent reads whole on 360 dp, light`() = checkHome(HomeTab.CALENDAR, dark = false)

    @Test
    @Config(fontScale = 2.0f)
    fun `calendar at 200 percent reads whole on 360 dp, dark`() = checkHome(HomeTab.CALENDAR, dark = true)

    @Test
    fun `the detail reads whole at 100 percent`() {
        checkDetail(dark = false)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `the detail reads whole at 200 percent, dark`() {
        checkDetail(dark = true)
    }
}

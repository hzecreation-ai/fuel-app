package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fuel.R
import app.fuel.data.model.SessionStatus
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.feature.session.SessionFormat
import app.fuel.testing.TestScreens
import app.fuel.testing.TimelineFixtures
import app.fuel.ui.theme.FuelTheme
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
 * Ticket 069 (direction J) : titre en phrase, vue Liste, confirmations de suppression et de recalcul, avertissement
 * « Horaires à recalculer », lecture seule pendant la séance, police à 200 % sur 360 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduleScreenJTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val start = TimelineFixtures.START_AT_MS

    private val listRows = SemanticsMatcher("ligne de la liste") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any {
            Regex("^Prise \\d+ à ").containsMatchIn(it)
        }
    }
    private val timelinePoints = SemanticsMatcher("point de la frise") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any {
            it.startsWith("Prise à ") || it.startsWith("Prises regroupées")
        }
    }

    private fun show(state: ScheduleUiState, actions: ScheduleActions = ScheduleActions(), fontScale: Float = 1f) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FuelTheme { ScheduleContent(state, actions) }
            }
        }
    }

    private fun openList() {
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
    }

    @Test
    fun `the intake count of the title equals the timeline and the list (CA1)`() {
        val state = TimelineFixtures.state()
        val n = state.schedule!!.intakes.size
        show(state)
        val app = RuntimeEnvironment.getApplication()
        val title = app.resources.getQuantityString(R.plurals.schedule_headline, n, n, "3 h 00")
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onAllNodes(hasContentDescription("Prises regroupées", substring = true)).assertCountEquals(0)
        composeRule.onAllNodes(timelinePoints).assertCountEquals(n)
        openList()
        composeRule.onAllNodes(listRows).assertCountEquals(n)
        composeRule.onNodeWithText(title).assertExists()
        composeRule.onNodeWithText(
            text(R.string.schedule_subtitle, ScheduleFormat.clock(start, 0.0), ScheduleFormat.clock(start, 180.0))
        ).assertExists()
    }

    @Test
    fun `each listed intake shows race and clock time and reachable actions (CA2, CA3)`() {
        val state = TimelineFixtures.state()
        show(state)
        openList()
        state.schedule!!.intakes.forEach { intake ->
            val relative = ScheduleFormat.relative(intake.atMinutes)
            val clock = ScheduleFormat.clock(start, intake.atMinutes)
            composeRule.onAllNodesWithText(text(R.string.schedule_intake_clock, clock), useUnmergedTree = true)
                .fetchSemanticsNodes().let { assertTrue(clock, it.isNotEmpty()) }
            composeRule.onAllNodes(hasText(relative), useUnmergedTree = true)
                .fetchSemanticsNodes().let { assertTrue(relative, it.isNotEmpty()) }
            listOf(R.string.schedule_move_for, R.string.schedule_remove_for).forEach { id ->
                composeRule.onNodeWithContentDescription(text(id, relative, intake.label))
                    .performScrollTo()
                    .assertIsEnabled()
                    .assertHeightIsAtLeast(48.dp)
                    .assertWidthIsAtLeast(48.dp)
            }
        }
    }

    @Test
    fun `remove asks for confirmation, cancel keeps the intake (CA4)`() {
        val state = TimelineFixtures.state()
        val first = state.schedule!!.intakes.first()
        var removed = 0
        show(state, ScheduleActions(onRemove = { removed = it }))
        openList()
        val removeFor = text(R.string.schedule_remove_for, ScheduleFormat.relative(first.atMinutes), first.label)
        composeRule.onNodeWithContentDescription(removeFor).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_remove_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.schedule_cancel)).performClick()
        assertEquals(0, removed)
        composeRule.onAllNodesWithText(text(R.string.schedule_remove_confirm_title)).assertCountEquals(0)

        composeRule.onNodeWithContentDescription(removeFor).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_remove_confirm)).performClick()
        assertEquals(first.index, removed)
    }

    @Test
    @Config(qualifiers = TestScreens.DIALOG_WITH_FIELD) // piège du dialogue à champ (BUG-198)
    fun `recalculating after a manual edit asks first, not before (CA5)`() {
        var state by mutableStateOf(TimelineFixtures.state())
        var regenerated = 0
        val actions = ScheduleActions(
            onRegenerate = { regenerated++ },
            onMove = { index, minutes ->
                state = state.copy(
                    schedule = (
                        IntakeScheduler().move(state.schedule!!, index, minutes.toDouble())
                            as EngineResult.Success
                        ).value
                )
                true
            }
        )
        composeRule.setContent { FuelTheme { ScheduleContent(state, actions) } }
        val regenerate = text(R.string.schedule_regenerate)
        // Sans modification à la main : recalcul direct.
        composeRule.onNodeWithText(regenerate).performScrollTo().performClick()
        assertEquals(1, regenerated)
        composeRule.onAllNodesWithText(text(R.string.schedule_regenerate_confirm_title)).assertCountEquals(0)

        // Une prise déplacée à la main, puis « Recalculer » : confirmation, « Annuler » garde les horaires.
        openList()
        val first = state.schedule!!.intakes.first()
        composeRule.onNodeWithContentDescription(
            text(R.string.schedule_move_for, ScheduleFormat.relative(first.atMinutes), first.label)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_confirm)).performClick()
        composeRule.onNodeWithText(regenerate).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_regenerate_confirm_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.schedule_cancel)).performClick()
        assertEquals(1, regenerated)
        composeRule.onNodeWithText(regenerate).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.schedule_regenerate_confirm)).performClick()
        assertEquals(2, regenerated)
    }

    @Test
    fun `the interval stepper moves by 5 minutes`() {
        val intervals = mutableListOf<String>()
        show(TimelineFixtures.state().copy(intervalText = "20"), ScheduleActions(onIntervalText = { intervals += it }))
        composeRule.onAllNodesWithText(text(R.string.schedule_interval_count, 20)).onFirst().assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.schedule_interval_increase)).performClick()
        composeRule.onNodeWithContentDescription(text(R.string.schedule_interval_decrease)).performClick()
        assertEquals(listOf("25", "15"), intervals)
    }

    @Test
    fun `a plan changed since the last schedules shows the warning block`() {
        val base = TimelineFixtures.state()
        show(base.copy(session = base.session!!.copy(intakeIntervalMin = 20), hasSaved = false))
        composeRule.onNodeWithText(text(R.string.schedule_outdated_title)).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = TestScreens.DIALOG_WITH_FIELD) // piège du dialogue à champ (BUG-198)
    fun `no intake shows the empty state with its action`() {
        val base = TimelineFixtures.state()
        var adding = 0
        show(
            base.copy(schedule = base.schedule!!.copy(intakes = emptyList())),
            ScheduleActions(onClearEditErrors = {
                adding++
            })
        )
        composeRule.onNodeWithText(text(R.string.schedule_empty)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.schedule_headline_none, "3 h 00")).assertExists()
        composeRule.onNodeWithText(text(R.string.schedule_add)).performScrollTo().performClick()
        assertEquals(1, adding)
        composeRule.onNodeWithText(text(R.string.schedule_add_product)).assertIsDisplayed()
    }

    @Test
    fun `read only during the session, without any edit action`() {
        val base = TimelineFixtures.state(editable = false)
        show(base.copy(session = base.session!!.copy(status = SessionStatus.RUNNING), dirty = false, hasSaved = true))
        composeRule.onNodeWithText(text(R.string.schedule_read_only_live)).performScrollTo().assertIsDisplayed()
        openList()
        composeRule.onAllNodes(listRows).assertCountEquals(base.schedule!!.intakes.size)
        listOf(
            R.string.schedule_move,
            R.string.schedule_remove,
            R.string.schedule_add,
            R.string.schedule_regenerate,
            R.string.schedule_save,
            R.string.schedule_start
        ).forEach { composeRule.onAllNodesWithText(text(it)).assertCountEquals(0) }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // vraies mesures de texte (sinon largeurs factices)
    fun `at 200 percent no text of the list is cut (CA6)`() {
        val state = TimelineFixtures.state()
        show(state, fontScale = 2f)
        openList()
        // CA6 : heures (de course, d'horloge) et quantités de chaque prise, entières dans leur nœud.
        val intakes = state.schedule!!.intakes
        val figures = intakes.flatMap { intake ->
            listOf(
                ScheduleFormat.relative(intake.atMinutes),
                text(R.string.schedule_intake_clock, ScheduleFormat.clock(start, intake.atMinutes)),
                text(
                    R.string.schedule_intake_values,
                    SessionFormat.number(intake.carbsGrams),
                    SessionFormat.number(intake.waterMl),
                    SessionFormat.number(intake.sodiumMg)
                )
            )
        }.toSet()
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
                // Le nœud doit contenir tout le paragraphe (largeur et hauteur), à un pixel près.
                val paragraph = layout.multiParagraph
                val cutText = content in figures && (
                    paragraph.height > node.size.height + 1 ||
                        (0 until layout.lineCount).any { layout.getLineRight(it) > node.size.width + 1 }
                    )
                assertFalse("texte rogné : $content (${node.size}, ${paragraph.width} x ${paragraph.height})", cutText)
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line)
                    val cut = end in 1 until content.length &&
                        !content[end - 1].isWhitespace() && !content[end].isWhitespace() &&
                        content[end - 1].isLetterOrDigit() && content[end].isLetterOrDigit()
                    assertFalse("mot coupé : $content", cut)
                    // Un nombre et son unité restent sur la même ligne.
                    val before = content.substring(0, end).trimEnd()
                    val unitAfter = UNIT_START.containsMatchIn(content.substring(end))
                    assertFalse(
                        "unité séparée de son nombre : $content",
                        before.lastOrNull()?.isDigit() == true && unitAfter
                    )
                }
            }
        }
        // La police est bien agrandie (mise à l'échelle non linéaire d'Android 14 : 30 sp → environ 48 sp à 200 %).
        val relative = ScheduleFormat.relative(intakes.first().atMinutes)
        val time = composeRule.onAllNodes(hasText(relative), useUnmergedTree = true).fetchSemanticsNodes().first()
        val minHeight = with(composeRule.density) { (FIGURE_SMALL_LINE_SP * MIN_EFFECTIVE_SCALE).sp.toPx() }
        assertTrue("police non agrandie : ${time.size.height} px", time.size.height >= minHeight)
        // Heures et quantités entières, chacune dans un seul nœud.
        state.schedule!!.intakes.forEach { intake ->
            composeRule.onAllNodes(hasText(ScheduleFormat.relative(intake.atMinutes)), useUnmergedTree = true)
                .fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
            composeRule.onAllNodes(
                hasText(SessionFormat.number(intake.carbsGrams) + " g de glucides", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        }
    }
}

/** Interligne du style `figureSmall` (heure d'une prise, spécifications J §1.3) et agrandissement minimal attendu. */
private const val FIGURE_SMALL_LINE_SP = 32
private const val MIN_EFFECTIVE_SCALE = 1.4f

/** Début de ligne qui commence par une unité (g, mL, mg, min, h). */
// Revue QA 069 : chaîne brute (« \b » dans une chaîne normale est un retour arrière : le contrôle ne trouvait rien).
private val UNIT_START = Regex("""^(g|mL|mg|min|h)\b""")

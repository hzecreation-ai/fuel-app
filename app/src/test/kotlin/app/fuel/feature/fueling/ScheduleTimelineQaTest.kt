package app.fuel.feature.fueling

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.fuel.R
import app.fuel.data.model.Sport
import app.fuel.engine.EngineResult
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.schedule.ScheduledIntake
import app.fuel.feature.session.SessionFormat
import app.fuel.testing.TimelineFixtures
import app.fuel.ui.theme.FuelTheme
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Recette QA du ticket 030 (frise) : cas limites non couverts par [ScheduleTimelineScreenTest] — séance de 6 h+
 * avec prises rapprochées, départ inconnu, passage de minuit, suppression de la prise sélectionnée, séance sans
 * boisson, bascule Frise / Liste qui conserve les modifications. Les tests `@Ignore` documentent des bugs ouverts :
 * retirer l'annotation une fois corrigé.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1800dp")
class ScheduleTimelineQaTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(@StringRes id: Int, vararg args: Any): String = RuntimeEnvironment.getApplication().let {
        if (args.isEmpty()) it.getString(id) else it.getString(id, *args)
    }

    private val drink get() = " " + text(R.string.timeline_detail_drink)

    private fun pointDescription(intake: ScheduledIntake, start: Long?, withDrink: Boolean = true): String {
        val relative = ScheduleFormat.relative(intake.atMinutes)
        val clock = start?.let { ScheduleFormat.clock(it, intake.atMinutes) } ?: relative
        return text(R.string.timeline_point, relative, clock, intake.label + if (withDrink) drink else "")
    }

    private fun title(intake: ScheduledIntake, start: Long, withDrink: Boolean = true): String = text(
        R.string.timeline_detail_title,
        ScheduleFormat.relative(intake.atMinutes),
        ScheduleFormat.clock(start, intake.atMinutes),
        intake.label + if (withDrink) drink else ""
    )

    /** Points de la frise (simples ou regroupés). */
    private val timelinePoints = SemanticsMatcher("point de la frise") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any {
            it.startsWith("Prise à ") || it.startsWith("Prises regroupées")
        }
    }

    /** Lignes de la liste du ticket 014. */
    private val listRows = SemanticsMatcher("ligne de la liste") { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any {
            Regex("^Prise \\d+ à ").containsMatchIn(it)
        }
    }

    private fun remove(state: ScheduleUiState, index: Int): ScheduleUiState =
        state.copy(schedule = (IntakeScheduler().remove(state.schedule!!, index) as EngineResult.Success).value)

    @Test
    fun `a 6 h 40 session with close intakes keeps every intake reachable, grouped ones in one point`() {
        val base = TimelineFixtures.state(durationMin = 400)
        val intakes = base.schedule!!.intakes
        assertTrue("au moins 6 prises : ${intakes.size}", intakes.size >= 6)
        // Trois prises à 1 min d'écart (3,2 dp/min) : la 2ᵉ passe sur la rangée du haut, la 3ᵉ est regroupée.
        val t = intakes[2].atMinutes
        val close = intakes.mapIndexed { i, intake ->
            when (i) {
                3 -> intake.copy(atMinutes = t + 1)
                4 -> intake.copy(atMinutes = t + 2)
                else -> intake
            }
        }
        assertTrue(close[5].atMinutes > t + 2)
        val state = base.copy(schedule = base.schedule.copy(intakes = close))
        val start = TimelineFixtures.START_AT_MS
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }

        // Un point de moins que de prises (regroupement), la prise décalée restant seule.
        composeRule.onAllNodes(timelinePoints).assertCountEquals(close.size - 1)
        composeRule.onAllNodes(hasContentDescription(pointDescription(close[2], start))).assertCountEquals(1)
        val grouped = text(
            R.string.timeline_point_grouped,
            2,
            ScheduleFormat.relative(close[3].atMinutes),
            ScheduleFormat.clock(start, close[3].atMinutes),
            close[3].label + " · " + close[4].label + drink
        )
        composeRule.onNodeWithContentDescription(grouped).performScrollTo().performClick()
        // Le détail du point regroupé liste ses deux prises.
        composeRule.onNodeWithText(title(close[3], start)).assertExists()
        composeRule.onNodeWithText(title(close[4], start)).assertExists()

        // Dernière prise, hors de l'écran (frise défilante ~1 300 dp) : atteinte par défilement horizontal.
        val last = close.last()
        composeRule.onNodeWithContentDescription(pointDescription(last, start)).performScrollTo().performClick()
        composeRule.onNodeWithText(title(last, start)).performScrollTo().assertIsDisplayed()
        // L'arrivée est graduée (6:40).
        composeRule.onAllNodes(hasText("6:40"), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `unknown departure shows no real clock time on the timeline`() {
        val state = TimelineFixtures.state()
        val schedule = state.schedule!!
        composeRule.setContent {
            FuelTheme {
                ScheduleTimelineSection(
                    schedule = schedule,
                    products = state.lines.associate { it.key to it.snapshot },
                    restoredKeys = emptyMap(),
                    hydration = state.hydration,
                    sport = Sport.CYCLING,
                    startAtMs = null,
                    selected = 0,
                    onSelect = {},
                    editable = true,
                    onMove = {},
                    onRemove = {}
                )
            }
        }
        // Graduations en temps de séance seulement : aucune heure réelle « 09:30 » / « 12:30 ».
        composeRule.onAllNodes(hasText("0:00"), useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodes(hasText("3:00"), useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodes(hasText("09:30"), useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodes(hasText("12:30"), useUnmergedTree = true).assertCountEquals(0)
        schedule.intakes.forEach { intake ->
            composeRule.onAllNodes(hasContentDescription(pointDescription(intake, null))).assertCountEquals(1)
        }
    }

    @Test
    fun `a 23 30 departure crosses midnight on ticks and in the detail`() {
        val start = LocalDateTime.of(2026, 11, 30, 23, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val base = TimelineFixtures.state()
        val state = base.copy(session = base.session!!.copy(plannedStartAt = start))
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }

        // Graduations : 23:30 au départ, 02:30 à l'arrivée (3 h).
        composeRule.onAllNodes(hasText("23:30"), useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodes(hasText("02:30"), useUnmergedTree = true).assertCountEquals(1)
        // Une prise après minuit : heure réelle « 00:xx » ou plus, détail cohérent.
        val after = state.schedule!!.intakes.first { it.atMinutes >= 30.0 }
        val clock = ScheduleFormat.clock(start, after.atMinutes)
        assertTrue(clock, clock.startsWith("00:") || clock.startsWith("01:") || clock.startsWith("02:"))
        composeRule.onNodeWithContentDescription(pointDescription(after, start)).performScrollTo().performClick()
        composeRule.onNodeWithText(title(after, start)).assertExists()
    }

    @Test
    fun `removing the selected intake closes the detail without opening another one`() {
        var state by mutableStateOf(TimelineFixtures.state())
        val start = TimelineFixtures.START_AT_MS
        composeRule.setContent {
            FuelTheme { ScheduleContent(state, ScheduleActions(onRemove = { state = remove(state, it) })) }
        }
        val before = state.schedule!!.intakes
        val first = before.first()
        composeRule.onNodeWithContentDescription(pointDescription(first, start)).performScrollTo().performClick()
        composeRule.onNodeWithText(title(first, start)).assertExists()
        composeRule.onNodeWithContentDescription(
            text(R.string.schedule_remove_for, ScheduleFormat.relative(first.atMinutes), first.label)
        ).performScrollTo().performClick()
        composeRule.waitForIdle()

        // Prises renumérotées : l'ancienne prise 2 devient la 1 ; son détail ne doit pas s'ouvrir tout seul.
        assertEquals(before.size - 1, state.schedule!!.intakes.size)
        composeRule.onAllNodes(timelinePoints).assertCountEquals(before.size - 1)
        composeRule.onAllNodes(hasText(title(first, start))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(title(state.schedule!!.intakes.first(), start))).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.timeline_hint)).assertExists()
    }

    @Ignore("BUG-034 : prise sélectionnée sur la frise non suivie après une renumérotation")
    @Test
    fun `a selection made on the timeline does not jump to another intake after a removal in the list`() {
        var state by mutableStateOf(TimelineFixtures.state())
        val start = TimelineFixtures.START_AT_MS
        composeRule.setContent {
            FuelTheme { ScheduleContent(state, ScheduleActions(onRemove = { state = remove(state, it) })) }
        }
        val before = state.schedule!!.intakes
        val third = before[2]
        // Détail de la prise 3 ouvert sur la frise, puis suppression de la prise 1 dans la liste.
        composeRule.onNodeWithContentDescription(pointDescription(third, start)).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
        val first = before.first()
        composeRule.onNodeWithContentDescription(
            text(R.string.schedule_remove_for, ScheduleFormat.relative(first.atMinutes), first.label)
        ).performScrollTo().performClick()
        composeRule.onNodeWithText(text(R.string.timeline_view_timeline)).performScrollTo().performClick()
        composeRule.waitForIdle()

        // Attendu : soit le détail de la même prise (ex-3), soit aucun détail ; jamais celui d'une autre prise.
        val shifted = state.schedule!!.intakes[2] // ex-prise 4, désormais numérotée 3
        composeRule.onAllNodes(hasText(title(shifted, start))).assertCountEquals(0)
    }

    @Test
    fun `a session without drink has no hydration band, legend nor sip in the detail`() {
        val lines = with(TimelineFixtures) { listOf(gel, caffeine, bar, salt) }
        val state = TimelineFixtures.state(lines = lines)
        val start = TimelineFixtures.START_AT_MS
        composeRule.setContent { FuelTheme { ScheduleContent(state, ScheduleActions()) } }

        val legend = text(
            R.string.timeline_legend_bottle,
            SessionFormat.number(state.hydration?.sipMl ?: 0.0),
            SessionFormat.number(state.hydration?.rhythmMinutes ?: 10.0)
        )
        composeRule.onAllNodes(hasText(legend)).assertCountEquals(0)
        composeRule.onAllNodes(hasText("Sous la frise", substring = true)).assertCountEquals(0)
        composeRule.onAllNodes(hasContentDescription("Bidon", substring = true)).assertCountEquals(0)
        // Points sans « + boire », détail sans gorgées.
        val intake = state.schedule!!.intakes.first()
        composeRule.onNodeWithContentDescription(pointDescription(intake, start, withDrink = false))
            .performScrollTo().performClick()
        composeRule.onNodeWithText(title(intake, start, withDrink = false)).assertExists()
        composeRule.onAllNodes(hasText("Boire aussi", substring = true)).assertCountEquals(0)
    }

    @Test
    fun `switching between timeline and list keeps the edits`() {
        var state by mutableStateOf(TimelineFixtures.state())
        composeRule.setContent {
            FuelTheme { ScheduleContent(state, ScheduleActions(onRemove = { state = remove(state, it) })) }
        }
        val start = TimelineFixtures.START_AT_MS
        val n = state.schedule!!.intakes.size

        // Suppression sur la frise.
        val second = state.schedule!!.intakes[1]
        composeRule.onNodeWithContentDescription(pointDescription(second, start)).performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(
            text(R.string.schedule_remove_for, ScheduleFormat.relative(second.atMinutes), second.label)
        ).performScrollTo().performClick()
        composeRule.onAllNodes(timelinePoints).assertCountEquals(n - 1)

        // La liste reflète la suppression ; une nouvelle suppression dans la liste.
        composeRule.onNodeWithText(text(R.string.timeline_view_list)).performScrollTo().performClick()
        composeRule.onAllNodes(listRows).assertCountEquals(n - 1)
        val last = state.schedule!!.intakes.last()
        composeRule.onNodeWithContentDescription(
            text(R.string.schedule_remove_for, ScheduleFormat.relative(last.atMinutes), last.label)
        ).performScrollTo().performClick()
        composeRule.onAllNodes(listRows).assertCountEquals(n - 2)

        // Retour à la frise : les deux suppressions sont là.
        composeRule.onNodeWithText(text(R.string.timeline_view_timeline)).performScrollTo().performClick()
        composeRule.onAllNodes(timelinePoints).assertCountEquals(n - 2)
        composeRule.onAllNodes(listRows).assertCountEquals(0)
        state.schedule!!.intakes.forEach { intake ->
            composeRule.onAllNodes(hasContentDescription(pointDescription(intake, start))).assertCountEquals(1)
        }
    }
}

package app.fuel.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateWithItems
import app.fuel.engine.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 064 : bande de la semaine (CA1, décision du porteur : l'appui fait défiler jusqu'aux séances du jour), lignes
 * des séances de l'appli (CA2 : mêmes destinations, menu « ⋮ »), modèles, et sous-titre du bloc héros d'une séance
 * sans heure (BUG-115, CA9). Écran de 360 dp.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp")
class HomeWeekListTest {
    @get:Rule
    val composeRule = createComposeRule()

    // BUG-191 : fuseau du JVM, celui où l'appli écrit les dates (verts à Paris, en UTC comme à Tokyo).
    private val zone: ZoneId = ZoneId.systemDefault()

    /** Mercredi 2 décembre 2026, 06:00. */
    private val today: LocalDate = LocalDate.of(2026, 12, 2)
    private val clock: Clock = Clock.fixed(today.atTime(6, 0).atZone(zone).toInstant(), zone)

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun ms(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun app(id: Long, date: LocalDate, hour: Int, name: String? = null) = plannedFixture(id).let {
        it.copy(session = it.session.copy(plannedStartAt = ms(date, hour), originName = name))
    }

    private class Calls {
        val composed = mutableListOf<Long>()
        val scheduled = mutableListOf<Long>()
        val edited = mutableListOf<Long>()
        val deleted = mutableListOf<Long>()
        val templates = mutableListOf<String>()
    }

    private fun show(
        planned: List<PlannedSession>,
        upcoming: UpcomingUi = UpcomingUi(),
        templates: List<PlanTemplateWithItems> = emptyList()
    ): Calls {
        val calls = Calls()
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = planned,
                    upcoming = upcoming,
                    today = today,
                    clock = clock,
                    templates = templates,
                    onCompose = { calls.composed += it },
                    onSchedule = { calls.scheduled += it },
                    onEditSession = { calls.edited += it },
                    onDeleteSession = { calls.deleted += it },
                    onNewSessionFromTemplate = { calls.templates += it.template.name }
                )
            }
        }
        return calls
    }

    /** Une séance par jour de jeudi à dimanche, plus une séance aujourd'hui (le héros), pour remplir l'écran. */
    private val week = listOf(
        app(1, today, 18, "Héros du jour"),
        app(2, today.plusDays(1), 7, "Footing jeudi"),
        app(3, today.plusDays(2), 7, "Seuil vendredi"),
        app(4, today.plusDays(2), 18, "Récup vendredi"),
        app(5, today.plusDays(3), 7, "Sortie samedi"),
        app(6, today.plusDays(4), 7, "Sortie dimanche")
    )

    private val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)

    @Test
    fun `CA1 the strip tells each day, today and its sessions, without the colour`() {
        show(week)

        composeRule.onNodeWithText(text(R.string.home_sessions_title)).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.kit_week_today, "mercredi 2 décembre, 1 séance"))
            .assertExists()
        composeRule.onNodeWithContentDescription("vendredi 4 décembre, 2 séances").assertHasClickAction()
        // Lundi (passé, sans séance) : lu « aucune séance » ; ticket 082 : il se choisit aussi (filtre).
        composeRule.onNodeWithContentDescription("lundi 30 novembre, aucune séance").assertHasClickAction()
    }

    @Test
    fun `tapping a day filters the list on that day and marks it`() {
        // Ticket 082 (remplace le défilement du 064) : un appui sur un jour le choisit et filtre la liste.
        show(week)
        val sunday = composeRule.onNodeWithContentDescription("Sortie dimanche", substring = true)
        sunday.assertDoesNotExist()

        composeRule.onNodeWithContentDescription("dimanche 6 décembre, 1 séance")
            .assertWidthIsAtLeast(48.dp)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        sunday.performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("dimanche 6 décembre, 1 séance").assert(selected)
        composeRule.onNodeWithContentDescription("Footing jeudi", substring = true).assertDoesNotExist()
    }

    @Test
    fun `CA2 an app row opens its plan, its menu sets the times, edits and deletes after confirmation`() {
        val withPlan = app(2, today.plusDays(1), 7, "Footing jeudi").copy(hasPlan = true)
        val calls = show(listOf(app(1, today, 18), withPlan))
        composeRule.selectHomeDay(today.plusDays(1), today)

        val row = composeRule.onNodeWithContentDescription("Footing jeudi", substring = true)
            .assertHeightIsAtLeast(56.dp)
        // La ligne dit l'étape à faire (couleur + icône + mot) : horaires à caler.
        val description = row.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
        assertEquals(true, description.endsWith(text(R.string.home_hero_schedule_todo) + "."))
        row.performScrollTo().performClick()
        assertEquals(listOf(2L), calls.composed)

        // Menu « ⋮ » de la ligne (le bloc héros a le sien) : lu avec le résumé de sa séance (jeudi 3 décembre).
        val rowMenu = hasContentDescription(text(R.string.home_hero_more_for, "").trimEnd(), substring = true) and
            hasContentDescription("3 déc.", substring = true)
        fun openMenu() = composeRule.onNode(rowMenu).performScrollTo().performClick()

        openMenu()
        composeRule.onNodeWithText(text(R.string.home_hero_schedule)).performClick()
        assertEquals(listOf(2L), calls.scheduled)

        openMenu()
        composeRule.onNodeWithText(text(R.string.session_edit)).performClick()
        assertEquals(listOf(2L), calls.edited)

        openMenu()
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).performClick()
        // Confirmation toujours demandée (023) : rien n'est supprimé avant.
        assertEquals(emptyList<Long>(), calls.deleted)
    }

    @Test
    fun `a template row opens a new session with it`() {
        val template = PlanTemplateWithItems(
            PlanTemplateEntity(
                id = 1,
                name = "Gels du dimanche",
                sport = Sport.CYCLING,
                durationMin = 180,
                createdAt = 0
            ),
            emptyList()
        )
        val calls = show(emptyList(), templates = listOf(template))

        composeRule.onNodeWithContentDescription(text(R.string.home_template_new_session_for, "Gels du dimanche"), true)
            .assertHeightIsAtLeast(56.dp)
            .performScrollTo()
            .performClick()
        assertEquals(listOf("Gels du dimanche"), calls.templates)
    }

    private fun noTime(id: String, date: LocalDate) = UpcomingItem(
        PlannedWorkout(
            id = id, name = "Footing libre", category = "WORKOUT", typeLabel = null, sport = Sport.RUNNING,
            start = date.atTime(9, 0), durationMinutes = 90, intensityFactor = null, level = null, ftpWatts = null,
            plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
            missing = emptySet(), startTimeDefaulted = true
        ),
        savedSessionId = null,
        needsInput = false
    )

    @Test
    fun `BUG-115 CA9 the hero of a session without time says aujourd'hui or demain, never a countdown`() {
        val ui = UpcomingUi(available = true, connected = true, loaded = true, items = listOf(noTime("a", today)))
        show(emptyList(), ui)
        composeRule.onNodeWithText(
            text(
                R.string.home_hero_subtitle,
                text(R.string.sport_running),
                text(R.string.home_hero_day_today)
            )
        ).assertExists()
        // Retour du porteur : plus de mot « Intervals.icu » à l'écran, le logo du héros le dit à la lecture.
        composeRule.onNodeWithContentDescription(text(R.string.origin_intervals)).assertExists()
    }

    @Test
    fun `BUG-115 CA9 tomorrow without time says demain`() {
        val ui = UpcomingUi(
            available = true,
            connected = true,
            loaded = true,
            items = listOf(noTime("b", today.plusDays(1)))
        )
        show(emptyList(), ui)
        composeRule.onNodeWithText(
            text(
                R.string.home_hero_subtitle,
                text(R.string.sport_running),
                text(R.string.home_hero_day_tomorrow)
            )
        ).assertExists()
    }
}

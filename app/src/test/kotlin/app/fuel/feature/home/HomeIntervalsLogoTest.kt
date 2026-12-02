package app.fuel.feature.home

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import app.fuel.R
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Ticket 064 (retour du porteur) : logo Intervals.icu sur toute séance venue d'Intervals.icu de l'accueil (bloc héros,
 * lignes « Cette semaine », « Tout voir »), jamais sur une séance créée à la main ; BUG-127 : « Tout voir » range la
 * séance de minuit (heure inconnue) après les heures connues et ne lit pas « 0 h 00 » ; second retour du porteur :
 * « Pas encore planifiée » tant qu'une séance Intervals.icu n'est pas enregistrée.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h2000dp")
class HomeIntervalsLogoTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val zone: ZoneId = ZoneId.of("Europe/Paris")

    /** Mercredi 2 décembre 2026, 06:00. */
    private val today: LocalDate = LocalDate.of(2026, 12, 2)
    private val clock: Clock = Clock.fixed(today.atTime(6, 0).atZone(zone).toInstant(), zone)

    private fun app(id: Long, date: LocalDate, hour: Int, intervalsName: String? = null) = plannedFixture(id).let {
        it.copy(
            session = it.session.copy(
                plannedStartAt = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
                origin = if (intervalsName != null) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
                originExternalId = intervalsName?.let { "x$id" },
                originName = intervalsName
            )
        )
    }

    private fun item(id: String, name: String, hour: Int, date: LocalDate = today.plusDays(1)) = UpcomingItem(
        PlannedWorkout(
            id = id, name = name, category = "WORKOUT", typeLabel = null, sport = Sport.CYCLING,
            start = date.atTime(hour, 0), durationMinutes = 60, intensityFactor = null, level = null, ftpWatts = null,
            plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null,
            missing = emptySet()
        ),
        savedSessionId = null,
        needsInput = false
    )

    private fun show(planned: List<PlannedSession>, items: List<UpcomingItem> = emptyList()) {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = planned,
                    upcoming = UpcomingUi(available = true, connected = true, loaded = true, items = items),
                    today = today,
                    clock = clock
                )
            }
        }
    }

    @Test
    fun `an Intervals icu hero shows the logo, a manual hero does not`() {
        show(listOf(app(1, today, 18, intervalsName = "Sortie tempo")))
        // Ticket 082 : la séance du héros est aussi la ligne du jour choisi (aujourd'hui) : un logo chacune.
        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(2)
    }

    @Test
    fun `a manual hero and a manual row show no logo`() {
        show(listOf(app(1, today, 18), app(2, today.plusDays(1), 9)))
        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `rows from Intervals icu show the logo, app rows only when they come from Intervals icu`() {
        show(
            listOf(
                app(1, today, 18),
                app(2, today.plusDays(1), 9, intervalsName = "Seuil"),
                app(3, today.plusDays(2), 9)
            ),
            listOf(item("a", "Footing libre", 18))
        )
        // Ligne de l'appli venue d'Intervals.icu et ligne Intervals.icu (demain) : un logo chacune ; aucune sur les
        // séances manuelles (héros et ligne). Ticket 082 : la liste montre le jour choisi.
        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(0)
        composeRule.selectHomeDay(today.plusDays(1), today)
        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(2)
    }

    @Test
    fun `See all shows the logo, puts midnight after known times and never reads 0 h 00`() {
        val midnight = item("m", "Rando de minuit", 0, today.plusDays(4))
        val morning = item("t", "Trail des crêtes", 9, today.plusDays(4))
        val ui = UpcomingUi(available = true, connected = true, loaded = true, items = listOf(midnight, morning))
        composeRule.setContent { FuelTheme { UpcomingDaysHost(ui, today, onOpen = {}) } }

        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(2)
        val trail = composeRule.onNode(hasContentDescription("Trail des crêtes", substring = true)).fetchSemanticsNode()
        val rando = composeRule.onNode(hasContentDescription("Rando de minuit", substring = true)).fetchSemanticsNode()
        assertTrue("heure connue d'abord", trail.positionInRoot.y < rando.positionInRoot.y)
        val spoken = rando.config[SemanticsProperties.ContentDescription].joinToString()
        assertFalse(spoken, spoken.contains("0 h 00"))
    }

    @Test
    fun `an Intervals icu session not saved yet says Pas encore planifiee, then follows the usual path once saved`() {
        val notPlanned = RuntimeEnvironment.getApplication().getString(R.string.upcoming_badge_not_planned)
        val toCompose = RuntimeEnvironment.getApplication().getString(R.string.home_week_to_compose)
        val race = item("r", "Trail des crêtes", 9).let { it.copy(workout = it.workout.copy(category = "RACE_B")) }
        // La catégorie reste en plus, jamais à la place de l'état.
        assertEquals(listOf(TileBadge.Race("B"), TileBadge.NotPlanned), race.badges())
        // Champs manquants : « À compléter », plus précis.
        assertEquals(listOf(TileBadge.NeedsInput), item("n", "Footing", 9).copy(needsInput = true).badges())

        val rows = mutableStateOf(listOf(item("a", "Footing libre", 18)))
        val planned = mutableStateOf(listOf(app(1, today, 18)))
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = planned.value,
                    upcoming = UpcomingUi(available = true, connected = true, loaded = true, items = rows.value),
                    today = today,
                    clock = clock
                )
            }
        }
        composeRule.selectHomeDay(today.plusDays(1), today)
        val row = composeRule.onNode(hasContentDescription("Footing libre", substring = true))
        val spoken = row.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()
        assertTrue(spoken, spoken.contains(notPlanned))
        composeRule.onNodeWithText(notPlanned, useUnmergedTree = true).assertExists()

        // Enregistrée dans l'appli (sans ravito) : la ligne de l'appli prend le relais, « À composer ».
        val saved = app(2, today.plusDays(1), 18, intervalsName = "Footing libre")
        planned.value = listOf(app(1, today, 18), saved)
        rows.value = listOf(rows.value.single().copy(savedSessionId = 2))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(notPlanned, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNode(hasContentDescription(toCompose, substring = true)).assertExists()
    }

    @Test
    fun `an Intervals icu hero not saved yet says Pas encore planifiee`() {
        show(emptyList(), listOf(item("h", "Sortie libre", 18, today)))
        // Ticket 082 : dans le bloc héros et dans la ligne du jour, en cyan « à planifier ».
        composeRule.onAllNodesWithText(
            RuntimeEnvironment.getApplication().getString(R.string.upcoming_badge_not_planned),
            useUnmergedTree = true
        ).assertCountEquals(2)
    }
}

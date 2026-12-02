package app.fuel.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.Sport
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 064 (retour du porteur) : logo Intervals.icu sur toute séance venue d'Intervals.icu de l'accueil (bloc héros,
 * lignes « Cette semaine », « Tout voir »), jamais sur une séance créée à la main ; BUG-127 : « Tout voir » range la
 * séance de minuit (heure inconnue) après les heures connues et ne lit pas « 0 h 00 ».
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
        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(1)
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
        // Ligne de l'appli venue d'Intervals.icu et ligne Intervals.icu : un logo chacune ; aucune sur les séances
        // manuelles (héros et ligne).
        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(2)
    }

    @Test
    fun `See all shows the logo, puts midnight after known times and never reads 0 h 00`() {
        val midnight = item("m", "Rando de minuit", 0, today.plusDays(4))
        val morning = item("t", "Trail des crêtes", 9, today.plusDays(4))
        val ui = UpcomingUi(available = true, connected = true, loaded = true, items = listOf(midnight, morning))
        composeRule.setContent { FuelTheme { UpcomingWeekScreen(ui, today, onOpen = {}, onBack = {}) } }

        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(2)
        val trail = composeRule.onNode(hasContentDescription("Trail des crêtes", substring = true)).fetchSemanticsNode()
        val rando = composeRule.onNode(hasContentDescription("Rando de minuit", substring = true)).fetchSemanticsNode()
        assertTrue("heure connue d'abord", trail.positionInRoot.y < rando.positionInRoot.y)
        val spoken = rando.config[SemanticsProperties.ContentDescription].joinToString()
        assertFalse(spoken, spoken.contains("0 h 00"))
    }
}

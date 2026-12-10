package app.fuel.feature.session

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fuel.R
import app.fuel.data.model.UserProfile
import app.fuel.domain.needsInput
import app.fuel.engine.Sport
import app.fuel.feature.home.HomeTestTags
import app.fuel.feature.home.UpcomingItem
import app.fuel.feature.home.UpcomingUi
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.FuelDimens
import app.fuel.ui.theme.FuelTheme
import java.time.LocalDate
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
 * Ticket 076 (J, §3.4) : ligne « Choisir une séance Intervals.icu » du formulaire (kit, cible ≥ 56 dp, désactivée
 * pendant le calcul) et liste des séances (logo Intervals.icu, « Pas encore planifiée », jour écrit, ordre BUG-127).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h2000dp")
class IntervalsSectionJTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Mercredi 2 décembre 2026. */
    private val today: LocalDate = LocalDate.of(2026, 12, 2)

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun workout(id: String, name: String, hour: Int, date: LocalDate = today.plusDays(4)) = PlannedWorkout(
        id = id, name = name, category = "WORKOUT", typeLabel = null, sport = Sport.CYCLING,
        start = date.atTime(hour, 0), durationMinutes = 60, intensityFactor = null, level = null, ftpWatts = null,
        plannedWorkJoules = null, distanceKm = null, trainingLoad = null, carbsPerHour = null, missing = emptySet()
    )

    private fun item(id: String, name: String, hour: Int) =
        UpcomingItem(workout(id, name, hour), savedSessionId = null, needsInput = false)

    private fun showList(items: List<UpcomingItem>, onPick: (UpcomingItem) -> Unit = {}) {
        val ui = UpcomingUi(available = true, connected = true, loaded = true, items = items)
        composeRule.setContent {
            FuelTheme { IntervalsListContent(ui, today, onPick, onRetry = {}, onConnect = {}, onBack = {}) }
        }
    }

    @Test
    fun `BUG-127 the list puts a midnight session after known times and never reads 0 h 00`() {
        // Ordre reçu d'Intervals.icu : minuit d'abord.
        showList(listOf(item("m", "Rando de minuit", 0), item("t", "Trail des crêtes", 9)))

        val trail = composeRule.onNode(hasContentDescription("Trail des crêtes", substring = true)).fetchSemanticsNode()
        val rando = composeRule.onNode(hasContentDescription("Rando de minuit", substring = true)).fetchSemanticsNode()
        assertTrue("heure connue d'abord", trail.positionInRoot.y < rando.positionInRoot.y)
        val spoken = rando.config[SemanticsProperties.ContentDescription].joinToString()
        assertFalse(spoken, spoken.contains("0 h 00"))
    }

    @Test
    fun `each session shows the Intervals icu logo, Pas encore planifiee, a written day and is a 56 dp target`() {
        var picked: UpcomingItem? = null
        val footing = item("f", "Footing libre", 18)
        showList(listOf(footing)) { picked = it }

        composeRule.onAllNodesWithTag(HomeTestTags.INTERVALS_LOGO, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithText(text(R.string.upcoming_badge_not_planned), useUnmergedTree = true).assertExists()
        // CA2 : le jour est écrit (titre du jour), pas seulement une couleur.
        composeRule.onNodeWithText("Dimanche 6 déc", substring = true).assertExists()
        val row = composeRule.onNode(hasContentDescription("Footing libre", substring = true))
        row.assertHeightIsAtLeast(FuelDimens.listItemMin).assertHasClickAction().performClick()
        assertEquals(footing, picked)
    }

    @Test
    fun `the pick row of the form is a kit row of at least 56 dp, disabled while calculating`() {
        var opened = 0
        val enabled = mutableStateOf(true)
        composeRule.setContent {
            FuelTheme {
                IntervalsFormSection(
                    IntervalsUi(available = true),
                    UserProfile(),
                    IntervalsActions(onOpen = { opened++ }),
                    enabled = enabled.value
                )
            }
        }
        val pick = composeRule.onNodeWithText(text(R.string.intervals_pick))
        pick.assertHeightIsAtLeast(FuelDimens.listItemMin).assertIsEnabled().performClick()
        assertEquals(1, opened)
        // Logo décoratif à côté du libellé (même marque que l'accueil) : rien de plus n'est lu.
        val spoken = pick.fetchSemanticsNode().config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
        assertTrue(spoken.toString(), spoken.isEmpty())

        enabled.value = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.intervals_pick)).assertIsNotEnabled()
    }

    @Test
    fun `the applied session sits under the pick row with its missing fields and the FTP offer`() {
        val applied = workout("a", "Sweet spot", 9).copy(
            ftpWatts = 250,
            missing = setOf(MissingField.DURATION)
        )
        var ftpUsed = 0
        composeRule.setContent {
            FuelTheme {
                IntervalsFormSection(
                    IntervalsUi(available = true, applied = applied),
                    UserProfile(ftpW = null),
                    IntervalsActions(onUseFtp = { ftpUsed++ })
                )
            }
        }
        composeRule.onNodeWithText(text(R.string.intervals_applied, "Sweet spot")).assertExists()
        composeRule.onNodeWithText(
            text(R.string.intervals_missing, text(R.string.intervals_missing_duration))
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.intervals_ftp_use, 250))
            .assertHeightIsAtLeast(FuelDimens.minTouchTarget)
            .performClick()
        assertEquals(1, ftpUsed)
    }
}

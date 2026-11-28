package app.fuel.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import app.fuel.R
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.engine.IntensityLevel
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.ui.theme.FuelTheme
import java.time.LocalDate
import java.time.LocalDateTime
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

/** Ticket 022 : section « Séances à venir » de l'accueil, états de la maquette (UI-1 à UI-6, UI-10). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeUpcomingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.parse("2026-11-28")

    private fun text(id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun workout(
        id: String,
        name: String,
        start: String,
        sport: Sport? = Sport.CYCLING,
        duration: Int? = 150,
        intensityFactor: Double? = 0.72,
        category: String = "WORKOUT",
        missing: Set<MissingField> = emptySet()
    ) = PlannedWorkout(
        id = id, name = name, category = category, typeLabel = "Ride", sport = sport,
        start = LocalDateTime.parse(start), durationMinutes = duration, intensityFactor = intensityFactor,
        level = IntensityLevel.TEMPO, ftpWatts = 250, plannedWorkJoules = null, distanceKm = null,
        trainingLoad = null, carbsPerHour = 70, missing = missing
    )

    private val longRide = workout("1", "Sortie longue Z2", "2026-11-29T09:30:00")
    private val threshold =
        workout("2", "Seuil 3 × 12 min", "2026-11-29T18:00:00", duration = 75, intensityFactor = 0.85)
    private val trail = workout(
        "3",
        "Trail des Monts",
        "2026-11-30T08:00:00",
        sport = Sport.TRAIL,
        duration = 250,
        intensityFactor = null,
        category = "RACE_A"
    )

    private val ready = UpcomingUi(
        available = true,
        connected = true,
        loaded = true,
        items = listOf(
            UpcomingItem(longRide, savedSessionId = null, needsInput = false),
            UpcomingItem(threshold, savedSessionId = 42L, needsInput = false),
            UpcomingItem(trail, savedSessionId = null, needsInput = true)
        ),
        lastUpdateMillis = 0L
    )

    private fun show(
        ui: UpcomingUi,
        actions: HomeActions = HomeActions(),
        planned: List<PlannedSession> = emptyList()
    ) {
        composeRule.setContent {
            FuelTheme {
                HomeScreen(onNewSession = {}, planned = planned, upcoming = ui, actions = actions, today = today)
            }
        }
    }

    private fun SemanticsNodeInteraction.description(): String =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

    @Test
    fun `cards are grouped by day, read in one go, and show no calculation result`() {
        val opened = mutableListOf<UpcomingItem>()
        show(ready, HomeActions(onOpen = { opened += it }))

        composeRule.onNodeWithText(text(R.string.upcoming_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_subtitle)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_tomorrow)).assertIsDisplayed()
        composeRule.onNodeWithText("Lundi 30 nov.").assertExists()

        val card = composeRule.onNodeWithContentDescription("Sortie longue Z2", substring = true)
        val spoken = card.description()
        assertEquals(
            "Demain 9 h 30, Sortie longue Z2, vélo, 2 h 30, IF 0,72. Séance Intervals.icu. Appuyer pour calculer.",
            spoken
        )
        card.assertHasClickAction().assertHeightIsAtLeast(72.dp)
        // UI-1 : aucun chiffre de glucides, d'eau ni de sodium sur une carte (CA2).
        val units = Regex("""\d\s*(g|mL|mg)\b""")
        composeRule.onAllNodesWithContentDescription("Séance Intervals.icu", substring = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                val description = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
                assertFalse(description, units.containsMatchIn(description))
            }

        card.performClick()
        assertEquals(listOf("1"), opened.map { it.workout.id })
    }

    @Test
    fun `saved, incomplete and race cards carry their pill`() {
        show(ready)

        composeRule.onNodeWithText(text(R.string.upcoming_saved), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.upcoming_needs_input), useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText(text(R.string.upcoming_race, "A"), useUnmergedTree = true).assertExists()
        val saved = composeRule.onNodeWithContentDescription("Seuil 3 × 12 min", substring = true).description()
        assertTrue(saved, saved.endsWith(text(R.string.upcoming_card_saved)))
        val race = composeRule.onNodeWithContentDescription("Trail des Monts", substring = true).description()
        assertTrue(race, race.contains("Course A.") && race.endsWith(text(R.string.upcoming_card_needs_input)))
        assertTrue(race, race.contains(text(R.string.upcoming_level, "tempo")))
    }

    @Test
    fun `more than five sessions are folded`() {
        val many = (1..8).map { i ->
            UpcomingItem(workout("$i", "Séance $i", "2026-11-29T0$i:00:00"), savedSessionId = null, needsInput = false)
        }
        show(ready.copy(items = many))

        composeRule.onNodeWithContentDescription("Séance 5,", substring = true).assertExists()
        composeRule.onNodeWithContentDescription("Séance 6,", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Voir les 3 autres").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Séance 8,", substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.upcoming_show_less)).assertExists()
    }

    @Test
    fun `loading shows skeletons announced to TalkBack`() {
        show(UpcomingUi(available = true, connected = true, loading = true))

        composeRule.onNodeWithContentDescription(text(R.string.upcoming_loading)).assertExists()
        composeRule.onNodeWithText(text(R.string.home_new_session)).assertHasClickAction()
    }

    @Test
    fun `empty week`() {
        show(UpcomingUi(available = true, connected = true, loaded = true))

        composeRule.onNodeWithText(text(R.string.upcoming_empty)).assertIsDisplayed()
    }

    @Test
    fun `without key a discreet line leads to the settings`() {
        var connect = 0
        show(UpcomingUi(available = true), HomeActions(onConnect = { connect++ }))

        composeRule.onNodeWithText(text(R.string.upcoming_title)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(
            text(R.string.upcoming_connect) + " " + text(R.string.upcoming_connect_help)
        ).performClick()
        assertEquals(1, connect)
    }

    @Test
    fun `offline with and without cache`() {
        var retry = 0
        val zone = ZoneId.systemDefault()
        val nineTwelve = LocalDateTime.parse("2026-11-28T09:12:00").atZone(zone).toInstant().toEpochMilli()
        show(
            ready.copy(error = UpcomingError.OFFLINE, lastUpdateMillis = nineTwelve),
            HomeActions(onRefresh = { retry++ })
        )

        composeRule.onNodeWithText(text(R.string.upcoming_offline_cached, "9:12")).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Sortie longue Z2", substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.upcoming_retry)).performClick()
        assertEquals(1, retry)
    }

    @Test
    fun `offline without cache`() {
        show(UpcomingUi(available = true, connected = true, error = UpcomingError.OFFLINE))

        composeRule.onNodeWithText(text(R.string.upcoming_offline_empty)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.upcoming_loading)).assertDoesNotExist()
    }

    @Test
    fun `refused key leads to the settings, other errors offer a retry`() {
        var connect = 0
        show(
            UpcomingUi(available = true, connected = true, error = UpcomingError.UNAUTHORIZED),
            HomeActions(onConnect = { connect++ })
        )

        composeRule.onNodeWithText(text(R.string.upcoming_unauthorized)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_check_key)).performClick()
        assertEquals(1, connect)
        composeRule.onNodeWithText(text(R.string.home_new_session)).assertHasClickAction()
    }

    @Test
    fun `service error`() {
        show(UpcomingUi(available = true, connected = true, loaded = true, error = UpcomingError.OTHER))

        composeRule.onNodeWithText(text(R.string.upcoming_error)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_retry)).assertHasClickAction()
    }

    @Test
    fun `refresh button only when connected`() {
        var refresh = 0
        show(ready, HomeActions(onRefresh = { refresh++ }))

        composeRule.onNodeWithContentDescription(text(R.string.upcoming_refresh)).performClick()
        assertEquals(1, refresh)
    }

    private fun session(origin: SessionOrigin, id: Long) = SessionEntity(
        id = id,
        sport = Sport.CYCLING,
        plannedStartAt = 0L,
        durationMin = 90,
        intensityMode = IntensityMode.LEVEL,
        intensityLevel = IntensityLevel.EASY,
        status = SessionStatus.PLANNED,
        origin = origin,
        originExternalId = if (origin == SessionOrigin.INTERVALS) "1" else null,
        originName = if (origin == SessionOrigin.INTERVALS) "Sortie longue Z2" else null,
        inputsJson = "{}",
        engineVersion = 1,
        paramsJson = "{}",
        targetCarbsGph = 60.0,
        targetCarbsTotalG = 90.0,
        targetWaterMlph = 500.0,
        targetSodiumMgph = 500.0,
        calcDetailsJson = "{}"
    )

    @Test
    fun `saved sessions tell their origin (CA8)`() {
        show(
            UpcomingUi(),
            planned = listOf(
                PlannedSession(session(SessionOrigin.INTERVALS, 1), hasPlan = false),
                PlannedSession(session(SessionOrigin.MANUAL, 2), hasPlan = false)
            )
        )

        composeRule.onNodeWithContentDescription(text(R.string.origin_intervals), substring = true).assertExists()
        composeRule.onNodeWithContentDescription(text(R.string.origin_manual), substring = true).assertExists()
        composeRule.onNodeWithText("Sortie longue Z2").assertExists()
    }
}

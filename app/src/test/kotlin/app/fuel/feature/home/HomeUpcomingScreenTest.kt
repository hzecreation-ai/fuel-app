package app.fuel.feature.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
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
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.network.intervals.MissingField
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.intervals.WorkoutSegment
import app.fuel.repository.UpcomingError
import app.fuel.testing.TestClocks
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

    // Ticket 100 : horloge de l'accueil, midi du jour affiché.
    private val clock = TestClocks.noonOf(today)
    private val tomorrow = today.plusDays(1)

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
                HomeScreen(planned = planned, upcoming = ui, actions = actions, today = today, clock = clock)
            }
        }
    }

    private fun SemanticsNodeInteraction.description(): String =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

    @Test
    fun `rows are read in one go, without calculation result, and open the session`() {
        val opened = mutableListOf<UpcomingItem>()
        val details = mutableListOf<UpcomingItem>()
        show(ready, HomeActions(onOpen = { opened += it }, onOpenDetail = { details += it }))
        // Ticket 082 : la liste ne montre que le jour choisi ; la séance est demain (dimanche 29).
        composeRule.selectHomeDay(tomorrow, today)

        // Ticket 064 : « Cette semaine » remplace « Séances à venir » ; l'origine est écrite dans chaque ligne.
        composeRule.onNodeWithText(text(R.string.home_sessions_title)).assertIsDisplayed()

        // La séance est aussi dans le bloc héros : la ligne se repère par le début de sa lecture.
        val row = composeRule.onNodeWithContentDescription("Sortie longue Z2, profil", substring = true)
        assertEquals(
            "vélo, 2\u00A0h\u00A030, Sortie longue Z2, profil non détaillé. Demain 9 h 30. Séance Intervals.icu. " +
                "Pas encore planifiée. " +
                text(R.string.home_sessions_open_detail),
            row.description().replaceFirstChar { it.lowercase() }
        )
        // CA2 : une ligne entière cliquable ≥ 56 dp.
        row.assertHasClickAction().assertHeightIsAtLeast(56.dp).assertWidthIsAtLeast(200.dp)
        // 022 CA2 : aucun chiffre de glucides, d'eau ni de sodium.
        val units = Regex("""\d[\s\u00A0]*(g|mL|mg)\b""")
        composeRule.onAllNodesWithContentDescription("Appuie pour", substring = true)
            .fetchSemanticsNodes()
            .forEach { node ->
                val description = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
                assertFalse(description, units.containsMatchIn(description))
            }

        // Ticket 082 (CA8) : une séance pas encore planifiée ouvre son détail, d'où se lance le calcul (retouche du
        // porteur : plus de bouton « Planifier » sur la ligne).
        row.performScrollTo().performClick()
        assertEquals(listOf("1"), details.map { it.workout.id })
        assertTrue(opened.isEmpty())
        composeRule.onNodeWithText(text(R.string.home_sessions_plan)).assertDoesNotExist()
    }

    @Test
    fun `saved, incomplete and race states are told by the row`() {
        show(ready)

        composeRule.selectHomeDay(tomorrow, today)
        val saved = composeRule.onNodeWithContentDescription("Seuil 3 × 12 min", substring = true).description()
        assertTrue(saved, saved.endsWith(text(R.string.upcoming_card_saved)))
        // Ticket 082 : une séance pas encore planifiée (même « à compléter ») ouvre son détail depuis l'accueil.
        composeRule.selectHomeDay(today.plusDays(2), today)
        val race = composeRule.onNodeWithContentDescription("Trail des Monts", substring = true).description()
        assertTrue(race, race.contains("Course A.") && race.endsWith(text(R.string.home_sessions_open_detail)))
    }

    @Test
    fun `visible badges follow the row state`() {
        // Retour du porteur (064) : une séance récupérée non enregistrée dit « Pas encore planifiée ».
        assertEquals(listOf(TileBadge.NotPlanned), ready.items[0].badges())
        assertEquals(listOf(TileBadge.Saved), ready.items[1].badges())
        assertEquals(listOf(TileBadge.Race("A"), TileBadge.NeedsInput), ready.items[2].badges())
        // Enregistrée prime sur « à compléter ».
        assertEquals(listOf(TileBadge.Saved), UpcomingItem(longRide, 7L, needsInput = true).badges())

        composeRule.setContent { FuelTheme { TileBadges(ready.items[2].badges() + TileBadge.Saved) } }
        composeRule.onNodeWithText(text(R.string.upcoming_badge_race, "A")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_badge_needs_input)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_badge_saved)).assertIsDisplayed()
    }

    @Test
    fun `every session of the selected day is listed, See all is gone`() {
        // Ticket 064 : plus de bandeau limité à 3 vignettes. Ticket 082 : la liste ne montre que le jour choisi
        // (aujourd'hui par défaut), en entier ; « Tout voir » est retiré (CA9).
        val many = (1..8).map { i ->
            UpcomingItem(workout("$i", "Séance $i", "2026-11-28T1$i:00:00"), savedSessionId = null, needsInput = false)
        }
        show(ready.copy(items = many))

        composeRule.onNodeWithContentDescription("Séance 1,", substring = true).assertExists()
        composeRule.onNodeWithContentDescription("Séance 8,", substring = true).assertExists()
        composeRule.onNodeWithText("Tout voir").assertDoesNotExist()
    }

    @Test
    fun `week lists today to D+6, rest days included, and opens a session`() {
        val opened = mutableListOf<UpcomingItem>()
        val later = workout("9", "Sortie J+6", "2026-12-04T10:00:00")
        val ui = ready.copy(items = ready.items + UpcomingItem(later, savedSessionId = null, needsInput = false))
        // Ticket 082 : « Tout voir » retiré ; la même liste par jour sert au choix d'une séance (076).
        composeRule.setContent { FuelTheme { UpcomingDaysHost(ui, today, onOpen = { opened += it }) } }

        composeRule.onNodeWithText(text(R.string.upcoming_today)).assertExists()
        composeRule.onNodeWithText(text(R.string.upcoming_tomorrow)).assertExists()
        composeRule.onNodeWithText("Lundi 30 nov.").assertExists()
        composeRule.onNodeWithText("Vendredi 4 déc.").performScrollTo().assertExists()
        composeRule.onNodeWithText("Samedi 5 déc.").assertDoesNotExist()
        // Aujourd'hui, mardi 1er, mercredi 2 et jeudi 3 : sans séance.
        assertEquals(
            4,
            composeRule.onAllNodesWithText(text(R.string.upcoming_week_rest)).fetchSemanticsNodes().size
        )
        composeRule.onNodeWithContentDescription("Sortie J+6", substring = true).performScrollTo().performClick()
        assertEquals(listOf("9"), opened.map { it.workout.id })
    }

    @Test
    fun `chart describes the steps profile`() {
        val steps = listOf(WorkoutSegment(3000.0, 65.0, 65.0), WorkoutSegment(120.0, 115.0, 115.0))
        show(ready.copy(items = listOf(UpcomingItem(longRide.copy(segments = steps), null, false))))
        composeRule.selectHomeDay(tomorrow, today)

        val description = composeRule.onNodeWithContentDescription("Sortie longue Z2, profil", substring = true)
            .description()
        assertTrue(description, description.contains(text(R.string.upcoming_profile_mixed, 2, 5)))
    }

    @Test
    fun `loading shows skeletons announced to TalkBack`() {
        show(UpcomingUi(available = true, connected = true, loading = true))

        composeRule.onNodeWithContentDescription(text(R.string.upcoming_loading)).assertExists()
    }

    @Test
    fun `empty week says it once, by the empty state of the hero block`() {
        show(UpcomingUi(available = true, connected = true, loaded = true))

        // Ticket 064 : l'état vide du bloc héros (« Rien de prévu. On planifie ? ») dit qu'il n'y a rien ; pas
        // de « Aucune séance planifiée… ». Ticket 082 : « Mes séances » reste (onglets, calendrier pour naviguer),
        // et le jour choisi dit seulement « Rien de prévu ce jour-là. ».
        composeRule.onNodeWithText(text(R.string.home_hero_empty)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_empty)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.home_sessions_day_empty)).assertExists()
        // Ticket 038 puis 062 : pas de lien « Nouvelle séance » dans la semaine vide (le « + » de la barre suffit).
        composeRule.onAllNodesWithText("Nouvelle séance").assertCountEquals(0)
    }

    @Test
    fun `without key a discreet line leads to the settings`() {
        var connect = 0
        show(UpcomingUi(available = true), HomeActions(onConnect = { connect++ }))

        composeRule.onNodeWithContentDescription(
            text(R.string.upcoming_connect) + " " + text(R.string.upcoming_connect_help)
        ).performScrollTo().performClick()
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
        composeRule.selectHomeDay(tomorrow, today)
        composeRule.onNodeWithContentDescription("Sortie longue Z2, profil", substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.upcoming_retry)).performScrollTo().performClick()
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
    }

    /** Ticket 054 (CA10) : jeton OAuth refusé, bandeau « expirée » et « Se reconnecter » vers les Réglages. */
    @Test
    fun `expired oauth connection offers to reconnect`() {
        var connect = 0
        show(
            UpcomingUi(available = true, connected = true, error = UpcomingError.EXPIRED),
            HomeActions(onConnect = { connect++ })
        )

        composeRule.onNodeWithText(text(R.string.upcoming_expired)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.upcoming_reconnect)).performClick()
        assertEquals(1, connect)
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
        // Ticket 082 : séances du jour (la liste ne montre que le jour choisi, aujourd'hui par défaut).
        plannedStartAt = today.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + id,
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

        // Ticket 082 : la séance du bloc héros est aussi dans la liste du jour.
        assertTrue(
            composeRule.onAllNodesWithContentDescription(text(R.string.origin_intervals), substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
        assertTrue(
            composeRule.onAllNodesWithContentDescription(text(R.string.origin_manual), substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
        assertTrue(composeRule.onAllNodesWithText("Sortie longue Z2").fetchSemanticsNodes().isNotEmpty())
    }
}

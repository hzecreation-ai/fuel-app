package app.fuel.feature.session

import androidx.annotation.StringRes
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.Sport
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.HomeViewModel
import app.fuel.feature.home.PlannedSession
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Ticket 023 : écrans « Modifier la séance » (accueil, formulaire, confirmations, résultat). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SessionEditScreenTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

    private fun text(@StringRes id: Int, vararg args: Any) = RuntimeEnvironment.getApplication().getString(id, *args)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runTest { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun savedSession(): Long = runBlocking {
        val request = SessionRequest(
            sport = Sport.CYCLING,
            intensityMode = IntensityMode.IF,
            durationMinutes = 90.0,
            ftpWatts = 210.0,
            intensityFactor = 0.7,
            sweatProfile = app.fuel.engine.SweatProfile.MEDIUM
        )
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val products = ProductRepository(db.productDao())
        val gel = products.get(products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0)))!!
        val id = sessions.create(
            calculation.toSessionEntity(clock.millis() + 3_600_000, WeatherSource.NONE),
            listOf(PlannedItem(gel, 1.0))
        )
        sessions.replaceSchedule(
            id,
            listOf(PlannedItem(gel, 1.0)),
            listOf(
                PlannedIntake(
                    0,
                    ScheduledIntakeEntity(
                        sessionId = 0,
                        plannedOffsetSec = 1800,
                        kind = IntakeKind.EAT,
                        label = "Gel",
                        carbsG = 25.0,
                        waterMl = 0.0,
                        sodiumMg = 0.0
                    )
                )
            ),
            intervalMinutes = 20
        )
        id
    }

    /** Menu « ⋮ » de la séance de l'accueil (bloc héros ou ligne de la liste, ticket 064). */
    // Ticket 100 : à l'heure du test, la séance à venir est à la fois dans le bloc héros et dans la liste (deux menus
    // identiques) ; le premier suffit.
    private fun openMenu() {
        composeRule.onAllNodesWithContentDescription(text(R.string.home_hero_more_for, "").trimEnd(), substring = true)
            .onFirst()
            .performScrollTo()
            .performClick()
    }

    @Test
    fun `the planned session card offers « Modifier la séance » with a spoken target`() {
        val session = SessionEntity(
            id = 7,
            sport = Sport.CYCLING,
            plannedStartAt = 0L,
            durationMin = 90,
            intensityMode = IntensityMode.RPE,
            intensityValue1 = 5.0,
            status = SessionStatus.PLANNED,
            inputsJson = "{}",
            engineVersion = 1,
            paramsJson = "{}",
            targetCarbsGph = 60.0,
            targetCarbsTotalG = 90.0,
            targetWaterMlph = 500.0,
            targetSodiumMgph = 500.0,
            calcDetailsJson = "{}"
        )
        var edited = 0L
        composeRule.setContent {
            FuelTheme {
                HomeScreen(
                    planned = listOf(PlannedSession(session, hasPlan = true, scheduleOutdated = true)),
                    onEditSession = { edited = it },
                    // Ticket 082 : la liste ne montre que le jour choisi (aujourd'hui) : celui de la séance.
                    today = dayOf(session.plannedStartAt),
                    clock = clock
                )
            }
        }

        // Ticket 064 : ligne de la liste (pastille « Horaires à recalculer »), « Modifier la séance » au menu « ⋮ »,
        // lu avec la séance (« Autres actions : Vélo · … »).
        composeRule.onNodeWithContentDescription(text(R.string.home_hero_schedule_outdated), substring = true)
            .assertExists()
        openMenu()
        composeRule.onNodeWithText(text(R.string.session_edit)).performClick()
        assertEquals(7L, edited)
    }

    @Test
    fun `edit form, update with schedule confirmation, then result tells to recalculate the schedule`() {
        val id = savedSession()
        val vm = viewModels.track(
            newSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle(), editSessionId = id)
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}, onCompose = {}) } }
        composeRule.waitFor { vm.state.value.form != null }

        composeRule.onNodeWithText(text(R.string.session_edit_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo().performTextReplacement("2")
        // Ticket 075 : en modification, l'action principale s'appelle « Recalculer ».
        composeRule.onNodeWithText(text(R.string.session_recalculate)).performClick()
        composeRule.onNodeWithText(text(R.string.result_update)).performClick()
        // La demande de confirmation suit une lecture Room asynchrone (horaires en attente) : l'attendre.
        composeRule.waitFor { vm.state.value.edit.confirmScheduleReset }

        composeRule.onNodeWithText(text(R.string.session_schedule_reset_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_schedule_reset_confirm)).performClick()
        composeRule.waitFor { vm.state.value.saveStatus == SaveStatus.SAVED }

        composeRule.onNodeWithText(text(R.string.session_schedule_to_recalculate), substring = true).assertExists()
        composeRule.onNodeWithText(text(R.string.result_j_edit)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.home_compose)).assertIsDisplayed()
        val details = runBlocking { sessions.getDetails(id)!! }
        assertEquals(150, details.session.durationMin)
        assertTrue(details.intakes.isEmpty())
    }

    @Test
    fun `delete asks for confirmation then leaves`() {
        val id = savedSession()
        val vm = viewModels.track(
            newSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle(), editSessionId = id)
        )
        var left = false
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}, onDeleted = { left = true }) } }
        composeRule.waitFor { vm.state.value.form != null }

        // Ticket 075 : « Supprimer la séance » est dans la paire flottante, toujours à l'écran (pas de défilement).
        composeRule.onNodeWithText(text(R.string.session_delete)).assertIsDisplayed().performClick()
        composeRule.onNodeWithText(text(R.string.session_delete_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_delete_confirm)).performClick()
        composeRule.waitFor { left }
        assertTrue(runBlocking { sessions.sessions().first() }.isEmpty())
    }

    @Test
    fun `CA7 the home card deletes a planned session after confirmation`() {
        val id = savedSession()
        val home = viewModels.track(HomeViewModel(sessions, PlanTemplateRepository(db.planTemplateDao()), clock))
        var deleted = false
        composeRule.setContent {
            FuelTheme {
                val planned by home.planned.collectAsState()
                HomeScreen(
                    planned = planned,
                    onDeleteSession = { sessionId -> home.deletePlanned(sessionId) { deleted = true } },
                    // Ticket 082 : la liste ne montre que le jour choisi (aujourd'hui) : celui de la séance.
                    today = planned.firstOrNull()?.let { dayOf(it.session.plannedStartAt) } ?: LocalDate.now(clock),
                    clock = clock
                )
            }
        }
        // Ticket 064 : « Supprimer » est au menu « ⋮ » de la séance (bloc héros ou ligne de la liste).
        val menuDelete = hasText(text(R.string.session_delete_confirm)) and !hasAnyAncestor(isDialog())
        fun askDelete() {
            openMenu()
            composeRule.onNode(menuDelete).performClick()
        }
        composeRule.waitFor { home.planned.value.isNotEmpty() }
        val confirm = hasText(text(R.string.session_delete_confirm)) and hasAnyAncestor(isDialog())

        // Annuler : la séance reste.
        askDelete()
        composeRule.onNodeWithText(text(R.string.session_delete_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.session_edit_cancel)).performClick()
        composeRule.onNodeWithText(text(R.string.session_delete_title)).assertDoesNotExist()
        assertEquals(id, runBlocking { sessions.sessions().first() }.single().id)

        // Confirmer : séance, plan et horaires supprimés, la ligne disparaît.
        askDelete()
        composeRule.onNode(confirm).performClick()
        composeRule.waitFor { deleted }
        assertTrue(runBlocking { sessions.sessions().first() }.isEmpty())
        composeRule.waitFor { home.planned.value.isEmpty() }
    }

    @Test
    fun `a running session shows the read only message`() {
        val id = savedSession()
        runBlocking { sessions.updateStatus(id, SessionStatus.RUNNING) }
        val vm = viewModels.track(
            newSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle(), editSessionId = id)
        )
        composeRule.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        composeRule.waitFor { vm.state.value.edit.unavailable != null }

        composeRule.onNodeWithText(text(R.string.session_edit_read_only)).assertIsDisplayed()
    }
}

/** Jour (fuseau du téléphone) d'un départ prévu. */
private fun dayOf(epochMs: Long): java.time.LocalDate =
    java.time.Instant.ofEpochMilli(epochMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()

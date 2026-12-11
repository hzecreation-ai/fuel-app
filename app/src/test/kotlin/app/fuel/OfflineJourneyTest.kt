package app.fuel

import android.Manifest
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import app.fuel.data.backup.DataBackup
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.Sport
import app.fuel.feature.fueling.FuelingRoute
import app.fuel.feature.fueling.FuelingViewModel
import app.fuel.feature.fueling.ScheduleMessage
import app.fuel.feature.fueling.ScheduleRoute
import app.fuel.feature.fueling.ScheduleViewModel
import app.fuel.feature.history.HistoryRoute
import app.fuel.feature.history.HistoryViewModel
import app.fuel.feature.live.LiveSessionRoute
import app.fuel.feature.live.LiveSessionViewModel
import app.fuel.feature.session.NewSessionRoute
import app.fuel.feature.session.NewSessionViewModel
import app.fuel.feature.session.SaveStatus
import app.fuel.feature.settings.AppDataManagement
import app.fuel.feature.settings.DataMessage
import app.fuel.feature.settings.DataSettingsRoute
import app.fuel.feature.settings.DataSettingsViewModel
import app.fuel.feature.settings.DocumentFiles
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.HttpClientFactory
import app.fuel.network.weather.OpenMeteoClient
import app.fuel.reminders.LiveSessionController
import app.fuel.reminders.StartResult
import app.fuel.repository.UpcomingError
import app.fuel.repository.UpcomingWorkoutsRepository
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.MockIntervals
import app.fuel.testing.TestClocks
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.testing.waitForText
import app.fuel.ui.theme.FuelTheme
import io.ktor.client.engine.mock.MockEngine
import java.net.UnknownHostException
import java.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Ticket 020 (ENF-2) : parcours complet **sans réseau**, de bout en bout, avec les vrais écrans, ViewModels, base Room,
 * moteur, rappels et export : calcul → ravito → horaires → séance → historique → export.
 *
 * « Pas de réseau » est simulé au plus près du mode avion : les vrais clients Open-Meteo et Intervals.icu (Ktor) sont
 * branchés sur un moteur HTTP qui lève `UnknownHostException` (résolution DNS impossible, ce que produit le mode
 * avion). On vérifie que rien ne plante, que les deux seules fonctions en ligne (météo, séances Intervals.icu)
 * affichent un message clair, et que tout le reste marche sans elles.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class OfflineJourneyTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val context: Application = RuntimeEnvironment.getApplication()

    /** Ticket 100 : horloge fixe (25/11/2026, midi à Paris), donnée à tous les écrans et dépôts du parcours. */
    private val clock: Clock = TestClocks.fixed()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profiles = inMemoryProfileRepository()
    private lateinit var controller: LiveSessionController

    /** Toute requête HTTP échoue comme en mode avion ; on compte les tentatives de chaque service (QA 020). */
    private var weatherAttempts = 0
    private var intervalsAttempts = 0
    private val offlineEngine = MockEngine {
        weatherAttempts++
        throw UnknownHostException("mode avion")
    }
    private val intervals = MockIntervals(clock) {
        intervalsAttempts++
        throw UnknownHostException("mode avion")
    }

    private class GrantedLocation : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(45.19, 5.72)
    }

    private class MemoryFiles : DocumentFiles {
        val documents = mutableMapOf<Uri, String>()

        override suspend fun write(uri: Uri, text: String) {
            documents[uri] = text
        }

        override suspend fun read(uri: Uri, maxBytes: Int): String? = documents[uri]
    }

    private var screen by mutableStateOf<@Composable () -> Unit>({})

    private fun text(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun show(content: @Composable () -> Unit) {
        screen = content
        composeRule.waitForIdle()
    }

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(context).grantPermissions(
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao(), clock::millis)
        products = ProductRepository(db.productDao())
        controller = LiveSessionController(context, sessions, profiles, clock::millis)
        runBlocking {
            profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) }
            // Une clé Intervals.icu enregistrée : l'appli tente vraiment de charger les séances planifiées.
            intervals.connect()
            products.add(
                ProductEntity(
                    name = "Gel hors ligne",
                    type = ProductType.GEL,
                    carbsG = 25.0,
                    sodiumMg = 50.0,
                    isFavorite = true
                )
            )
        }
        composeRule.setContent { FuelTheme { screen() } }
    }

    @After
    fun tearDown() {
        runBlocking { controller.stop() }
        viewModels.stopAll()
        db.close()
    }

    @Test
    fun `full journey works offline with clear messages for weather and Intervals`() {
        // 1. Calcul (Nouvelle séance) : météo et séances Intervals.icu indisponibles, message clair, saisie manuelle.
        val upcoming = UpcomingWorkoutsRepository(intervals.source, nowMillis = clock::millis, minIntervalMillis = 0)
        val newSession = viewModels.track(
            newSessionViewModel(
                profiles,
                sessions,
                clock,
                savedState = SavedStateHandle(),
                // Même horloge que le formulaire : avec l'horloge réelle, le départ de midi passait pour « passé » à
                // partir de 14 h (au-delà d'une heure de retard) et le message attendu n'apparaissait jamais.
                weatherProvider = OpenMeteoClient(HttpClientFactory.create(offlineEngine), clock),
                locationProvider = GrantedLocation(),
                upcomingWorkouts = upcoming
            )
        )
        viewModels.launchInBackground { newSession.upcoming.collect {} }
        show { NewSessionRoute(newSession, onExit = {}) }

        composeRule.onNodeWithText(text(R.string.intervals_pick)).performScrollTo().performClick()
        composeRule.waitFor { newSession.upcoming.value.error != null }
        assertEquals(UpcomingError.OFFLINE, newSession.upcoming.value.error)
        composeRule.waitForIdle()
        composeRule.waitForText(text(R.string.upcoming_offline_empty))
        newSession.closeIntervals()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(text(R.string.weather_fetch)).performScrollTo().performClick()
        composeRule.waitForText(text(R.string.weather_error_network))

        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo().performTextInput("2")
        composeRule.onNodeWithText(text(R.string.session_if)).performScrollTo().performTextInput("0,70")
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitForText(text(R.string.result_save))
        composeRule.onNodeWithText(text(R.string.result_save)).performClick()
        composeRule.waitFor { newSession.state.value.saveStatus == SaveStatus.SAVED }
        val sessionId = requireNotNull(newSession.state.value.savedRecord).id

        // 2. Ravito : « Proposer un plan » depuis le favori, jauges, enregistrement.
        val fueling = viewModels.track(
            FuelingViewModel(
                sessionId,
                sessions,
                products,
                PlanTemplateRepository(db.planTemplateDao()),
                SavedStateHandle()
            )
        )
        show { FuelingRoute(fueling, onExit = {}) }
        composeRule.waitFor { !fueling.state.value.loading && fueling.state.value.library.isNotEmpty() }
        composeRule.onNodeWithText(text(R.string.fueling_propose)).performScrollTo().performClick()
        composeRule.waitFor { fueling.state.value.lines.isNotEmpty() && fueling.state.value.evaluation != null }
        fueling.savePlan()
        composeRule.waitFor { runBlocking { sessions.getDetails(sessionId)!!.items.isNotEmpty() } }

        // 3. Horaires : générés depuis le plan, enregistrés.
        val schedule = viewModels.track(ScheduleViewModel(sessionId, sessions, profiles, SavedStateHandle()))
        show { ScheduleRoute(schedule, onExit = {}) }
        composeRule.waitFor { !schedule.state.value.loading && schedule.state.value.schedule != null }
        schedule.save()
        composeRule.waitFor { schedule.state.value.message == ScheduleMessage.SAVED }
        assertTrue(runBlocking { sessions.getDetails(sessionId)!!.intakes.isNotEmpty() })

        // 4. Séance en cours : démarrage (alarmes locales), une prise « Pris », fin de séance.
        assertEquals(StartResult.Started, runBlocking { controller.start(sessionId) })
        val live = viewModels.track(
            LiveSessionViewModel(
                sessionId,
                sessions,
                profiles,
                controller,
                BackgroundErrors.handler(NoReport),
                clock = clock::millis
            )
        )
        viewModels.launchInBackground { live.state.collect {} }
        show {
            LiveSessionRoute(
                live,
                onBack = {},
                onOpenIntakes = {},
                onCheckReminders = {},
                onFinished = {},
                clock = clock::millis
            )
        }
        composeRule.waitForText(text(R.string.live_status_running))
        val firstIntake = runBlocking { sessions.getDetails(sessionId)!!.intakes.minBy { it.plannedOffsetSec } }
        runBlocking { controller.decide(sessionId, firstIntake.id, IntakeStatus.TAKEN) }
        assertEquals(sessionId, runBlocking { controller.stop() })
        assertEquals(SessionStatus.DONE, runBlocking { sessions.get(sessionId)!!.status })

        // 5. Historique : la séance terminée apparaît, ressenti à noter.
        val history = viewModels.track(HistoryViewModel(sessions, profiles, SavedStateHandle(), clock))
        show { HistoryRoute(history, onOpen = {}) }
        composeRule.waitForText(text(R.string.history_item_no_feedback))

        // 6. Export : fichier JSON complet (séance, prise « Pris », produit), sans réseau.
        val secrets = MemorySecretStore()
        val backup = DataBackup(db.backupDao(), profiles, secrets, { BuiltInProducts.all(context) })
        val files = MemoryFiles()
        val data = viewModels.track(
            DataSettingsViewModel(AppDataManagement(backup, controller) {}, files, clock::millis)
        )
        show { DataSettingsRoute(data, onBack = {}) }
        val target = Uri.parse("content://docs/fuel-export.json")
        data.onExportTarget(target)
        composeRule.waitFor { data.ui.value.message != null }
        assertEquals(DataMessage.Exported, data.ui.value.message)
        val exported = requireNotNull(files.documents[target])
        assertTrue("produit absent de l'export", "Gel hors ligne" in exported)
        assertTrue("prise « Pris » absente de l'export", IntakeStatus.TAKEN.name in exported)
        assertTrue("séance terminée absente de l'export", SessionStatus.DONE.name in exported)

        // Le réseau a bien été tenté (météo, Intervals.icu) et a échoué proprement ; aucune erreur de fond.
        // QA 020 : chacun des deux services séparément (un compteur commun passait avec deux essais du même service).
        assertTrue("météo jamais tentée : le test ne prouve rien", weatherAttempts >= 1)
        assertTrue("Intervals.icu jamais tenté : le test ne prouve rien", intervalsAttempts >= 1)
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
    }

    private object NoReport : BackgroundErrorReporter {
        override fun report(name: String, error: Throwable): Unit =
            throw AssertionError("Erreur de fond inattendue dans « $name »", error)
    }
}

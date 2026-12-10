package app.fuel.feature.live

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.SessionDetails
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.feature.fueling.ScheduleMessage
import app.fuel.feature.fueling.ScheduleRoute
import app.fuel.feature.fueling.ScheduleViewModel
import app.fuel.feature.history.SessionRecordContent
import app.fuel.feature.history.SessionRecordUi
import app.fuel.feature.history.recordWithTargetsOf
import app.fuel.feature.home.HomeActions
import app.fuel.feature.home.HomeScreen
import app.fuel.feature.home.PlannedSession
import app.fuel.feature.home.UpcomingUi
import app.fuel.feature.session.ResultContent
import app.fuel.feature.session.SaveStatus
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Captures de contrôle du ticket 084-g (`084-g-*.png`) : horaires d'eau libre avec ravitaillement (aide de
 * ravitaillement, intervalle 20–45 min, « Carte accompagnateur » + « Démarrer »), carte accompagnateur (toujours
 * claire), séance en cours sans rappel (prochaine prise, « Maintenant », après le dernier arrêt), accueil d'une séance
 * sans prise (conseils à l'heure, « Voir les conseils »), bloc « À l'arrêt » du résultat et fiches de l'historique
 * (natation terminée, piscine passée : BUG-208). Clair et sombre, police à
 * 100 % et 200 %, 360 dp de large. Données inventées, heures en UTC. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class SwimmingPlanCaptureTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val viewModels = ViewModelTracker()
    private var db: FuelDatabase? = null
    private val previousZone: TimeZone = TimeZone.getDefault()
    private val min = 60_000L

    /** Départ prévu le 10/12/2026 à 08:00 UTC. */
    private val plannedStart = Instant.parse("2026-12-10T08:00:00Z").toEpochMilli()

    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    private enum class Variant(val tag: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("clair", false, 1f),
        DARK("sombre", true, 1f),
        LIGHT_200("clair-200", false, 2f)
    }

    @Before
    fun setUp() {
        assumeTrue("captures désactivées (FUEL_CAPTURES_DIR absent)", outDir != null)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db?.close()
        TimeZone.setDefault(previousZone)
    }

    private fun swim(minutes: Double, venue: WaterVenue, feedSupport: Boolean): SessionCalculation = (
        SessionCalculator().calculate(
            SessionRequest(
                sport = waterSport,
                intensityMode = IntensityMode.LEVEL,
                durationMinutes = minutes,
                level = IntensityLevel.TEMPO,
                bodyMassKg = 70.0,
                waterVenue = venue,
                waterTemperatureCelsius = 22.0,
                wetsuit = venue == WaterVenue.OPEN_WATER,
                feedSupport = feedSupport
            )
        ) as SessionOutcome.Success
        ).calculation

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Chaque variante, haut puis bas si [scroll] défile. */
    private fun captureAll(screen: String, scroll: ScrollState? = null, content: @Composable () -> Unit) {
        val current = mutableStateOf(Variant.LIGHT)
        composeRule.setContent {
            val variant = current.value
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, variant.fontScale)) {
                FuelTheme(darkTheme = variant.dark) { Surface { content() } }
            }
        }
        Variant.entries.forEach { variant ->
            current.value = variant
            composeRule.waitForIdle()
            if (scroll == null) {
                save("084-g-$screen-${variant.tag}.png")
            } else {
                runBlocking { scroll.scrollTo(0) }
                save("084-g-$screen-${variant.tag}-haut.png")
                runBlocking { scroll.scrollTo(scroll.maxValue) }
                save("084-g-$screen-${variant.tag}-bas.png")
            }
        }
    }

    /** Eau libre 3 h avec ravitaillement : 4 gels et 1 bidon de 500 mL, horaires enregistrés (toutes les 30 min). */
    private fun savedOpenWater(): Pair<Long, SessionRepository> {
        val database = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext()).also { db = it }
        val sessions = SessionRepository(database.sessionDao())
        val products = ProductRepository(database.productDao())
        val id = runBlocking {
            val library = products.products.first()
            val gel = library.first { it.builtInKey == "generic_gel_25g" }
            val drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
            sessions.create(
                swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true)
                    .toSessionEntity(plannedStart, WeatherSource.NONE)
                    .copy(originName = "Traversée du lac"),
                items = listOf(PlannedItem(gel, 4.0), PlannedItem(drink, 1.0))
            )
        }
        return id to sessions
    }

    private fun scheduleViewModel(id: Long, sessions: SessionRepository): ScheduleViewModel {
        val vm = viewModels.track(ScheduleViewModel(id, sessions, inMemoryProfileRepository(), SavedStateHandle()))
        composeRule.waitFor { !vm.state.value.loading && vm.state.value.schedule != null }
        return vm
    }

    private fun savedDetails(): SessionDetails {
        val (id, sessions) = savedOpenWater()
        val vm = scheduleViewModel(id, sessions)
        vm.save()
        composeRule.waitFor { vm.state.value.message == ScheduleMessage.SAVED }
        return runBlocking { sessions.getDetails(id)!! }
    }

    @Test
    @Config(qualifiers = "w360dp-h1400dp-xxhdpi")
    fun `open water schedule with feed support`() {
        val (id, sessions) = savedOpenWater()
        val vm = scheduleViewModel(id, sessions)
        vm.save()
        composeRule.waitFor { vm.state.value.message == ScheduleMessage.SAVED }
        vm.onMessageShown()
        captureAll("horaires-eau-libre") {
            ScheduleRoute(vm, onExit = {}, onStart = {}, onCompanionCard = {})
        }
    }

    @Test
    fun `companion card with planned times`() {
        val details = savedDetails()
        val ui = CompanionCardUi(true, details, CompanionPlanModel.stops(details))
        captureAll("carte-accompagnateur") { CompanionCardScreen(ui, onBack = {}, zone = ZoneOffset.UTC) }
    }

    @Test
    fun `companion card with real times`() {
        val saved = savedDetails()
        val started = saved.copy(
            session = saved.session.copy(status = SessionStatus.RUNNING, startedAt = plannedStart + 4 * min)
        )
        val ui = CompanionCardUi(true, started, CompanionPlanModel.stops(started))
        captureAll("carte-accompagnateur-reelle") { CompanionCardScreen(ui, onBack = {}, zone = ZoneOffset.UTC) }
    }

    private fun live(screen: String, elapsedMin: Long) {
        val saved = savedDetails()
        val start = plannedStart + 4 * min
        val session = saved.session.copy(status = SessionStatus.RUNNING, startedAt = start)
        val details = saved.copy(session = session)
        val ui = LiveSessionUi(
            loading = false,
            session = session,
            intakes = details.orderedIntakes(),
            stops = CompanionPlanModel.stops(details)
        )
        captureAll(screen) { LiveSessionContent(ui, nowMs = start + elapsedMin * min, actions = LiveScreenActions()) }
    }

    @Test
    fun `live session without reminders, next stop`() = live("seance-en-cours", elapsedMin = 72)

    @Test
    fun `live session without reminders, now`() = live("seance-en-cours-maintenant", elapsedMin = 92)

    @Test
    fun `live session without reminders, after the last stop`() = live("seance-en-cours-fin", elapsedMin = 170)

    @Test
    fun `home card of a session without intakes`() {
        val calculation = swim(120.0, WaterVenue.POOL, feedSupport = false)
        val clock = Clock.fixed(Instant.parse("2026-12-09T18:00:00Z"), ZoneOffset.UTC)
        val planned = PlannedSession(
            calculation.toSessionEntity(plannedStart - 60 * min, WeatherSource.NONE)
                .copy(id = 1, originName = "Piscine du matin", status = SessionStatus.PLANNED),
            hasPlan = false,
            nothingDuring = true,
            advice = calculation.advice
        )
        captureAll("accueil-sans-prise") {
            HomeScreen(
                planned = listOf(planned),
                upcoming = UpcomingUi(),
                actions = HomeActions(onOpen = {}),
                today = LocalDate.of(2026, 12, 9),
                clock = clock,
                onNewSession = {}
            )
        }
    }

    @Test
    fun `result of open water 3 h with feed support, stops block`() {
        val scroll = ScrollState(0)
        captureAll("resultat-eau-libre-arrets", scroll) {
            ResultContent(
                swim(180.0, WaterVenue.OPEN_WATER, feedSupport = true),
                SaveStatus.NEW,
                saving = false,
                onBack = {},
                onDetail = {},
                onSave = {},
                onCompose = {},
                scrollState = scroll
            )
        }
    }

    /** BUG-208 : fiche de l'historique, prévu seul, arrêts sans statut de suivi, conseils « Après ». */
    private fun captureRecord(screen: String, details: SessionDetails) {
        val ui = SessionRecordUi(loading = false, record = recordWithTargetsOf(details, UserProfile()))
        captureAll(screen) { SessionRecordContent(ui) }
    }

    @Test
    @Config(qualifiers = "w360dp-h1600dp-xxhdpi")
    fun `history record of a finished open water swim`() {
        val saved = savedDetails()
        val start = plannedStart + 4 * min
        val session = saved.session.copy(status = SessionStatus.DONE, startedAt = start, endedAt = start + 181 * min)
        captureRecord("historique-natation-terminee", saved.copy(session = session))
    }

    @Test
    @Config(qualifiers = "w360dp-h1400dp-xxhdpi")
    fun `history record of a past pool session`() {
        val session = swim(60.0, WaterVenue.POOL, feedSupport = false)
            .toSessionEntity(plannedStart - 24 * 60 * min, WeatherSource.NONE)
            .copy(id = 1, originName = "Piscine du matin", status = SessionStatus.PLANNED)
        captureRecord("historique-piscine-passee", SessionDetails(session, emptyList(), emptyList(), null))
    }
}

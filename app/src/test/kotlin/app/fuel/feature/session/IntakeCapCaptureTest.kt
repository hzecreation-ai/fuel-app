package app.fuel.feature.session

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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toFuelItem
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import app.fuel.engine.composition.PlanComposer
import app.fuel.feature.fueling.ScheduleMessage
import app.fuel.feature.fueling.ScheduleRoute
import app.fuel.feature.fueling.ScheduleViewModel
import app.fuel.feature.fueling.SessionTargets
import app.fuel.feature.live.CompanionCardScreen
import app.fuel.feature.live.CompanionCardUi
import app.fuel.feature.settings.MethodScreen
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.util.TimeZone
import kotlin.math.roundToInt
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
 * Captures de contrôle du ticket 119 (`119-*.png`, CA11) : résultat et détail d'une eau libre 1 h 35 niveau Course
 * avec ravitaillement (plafonnée), horaires d'une 3 h Course intestin entraîné à 45 min (repère et avertissement
 * « grosse prise »), horaires d'une 1 h 31 Seuil à 40 min (aucun arrêt), paragraphe de la page méthode ; BUG-209 : horaires
 * et carte accompagnateur du plan proposé pour une 2 h 10 Seuil (aucun arrêt au-delà de 60 g / 300 mL). Clair, sombre,
 * police à 200 %, 360 dp de large ; heures en UTC. Ignoré sauf si `FUEL_CAPTURES_DIR` est définie.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xxhdpi")
class IntakeCapCaptureTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir: String? = System.getenv("FUEL_CAPTURES_DIR")
    private val viewModels = ViewModelTracker()
    private var db: FuelDatabase? = null
    private val previousZone: TimeZone = TimeZone.getDefault()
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

    private fun swim(minutes: Double, level: IntensityLevel, trainedGut: Boolean = false) = SessionRequest(
        sport = waterSport,
        intensityMode = IntensityMode.LEVEL,
        durationMinutes = minutes,
        level = level,
        bodyMassKg = 70.0,
        trainedGut = trainedGut,
        waterVenue = WaterVenue.OPEN_WATER,
        waterTemperatureCelsius = 22.0,
        wetsuit = true,
        feedSupport = true
    )

    private fun calculate(request: SessionRequest): SessionCalculation =
        (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation

    private fun save(name: String) {
        val file = File(outDir, name)
        file.parentFile?.mkdirs()
        composeRule.waitForIdle()
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * Chaque variante ; avec [scroll], pages successives (recouvrement de 15 %) jusqu'en bas ; avec [anchor], un écran
     * centré sur ce texte.
     */
    private fun captureAll(
        screen: String,
        scroll: ScrollState? = null,
        anchor: String? = null,
        prepare: () -> Unit = {},
        content: @Composable () -> Unit
    ) {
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
            prepare()
            composeRule.waitForIdle()
            when {
                anchor != null -> {
                    composeRule.onNodeWithText(anchor, substring = true).performScrollTo()
                    save("119-$screen-${variant.tag}.png")
                }

                scroll == null -> save("119-$screen-${variant.tag}.png")

                else -> {
                    var page = 1
                    runBlocking { scroll.scrollTo(0) }
                    while (true) {
                        save("119-$screen-${variant.tag}-%02d.png".format(page))
                        if (scroll.value >= scroll.maxValue || page >= MAX_PAGES) break
                        val next = scroll.value + (scroll.viewportSize * PAGE_STEP).roundToInt()
                        runBlocking { scroll.scrollTo(next) }
                        page++
                    }
                }
            }
        }
    }

    @Test
    fun `result of open water 1 h 35 race, capped`() {
        val scroll = ScrollState(0)
        captureAll("resultat-1h35-course", scroll) {
            ResultContent(
                calculate(swim(95.0, IntensityLevel.RACE)),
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

    @Test
    fun `calculation detail of open water 1 h 35 race`() {
        val scroll = ScrollState(0)
        captureAll("detail-1h35-course", scroll) {
            DetailContent(calculate(swim(95.0, IntensityLevel.RACE)), onBack = {}, scrollState = scroll)
        }
    }

    private fun schedule(request: SessionRequest, gels: Double, drinks: Double, interval: Int): ScheduleViewModel {
        val database = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext()).also { db = it }
        val sessions = SessionRepository(database.sessionDao())
        val products = ProductRepository(database.productDao())
        val id = runBlocking {
            val library = products.products.first()
            val gel = library.first { it.builtInKey == "generic_gel_25g" }
            val drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
            sessions.create(
                calculate(request).toSessionEntity(plannedStart, WeatherSource.NONE).copy(originName = "Tour du lac"),
                items =
                    listOf(PlannedItem(gel, gels)) +
                        if (drinks > 0.0) listOf(PlannedItem(drink, drinks)) else emptyList()
            )
        }
        val vm = viewModels.track(ScheduleViewModel(id, sessions, inMemoryProfileRepository(), SavedStateHandle()))
        composeRule.waitFor { !vm.state.value.loading && vm.state.value.schedule != null }
        vm.setIntervalText(interval.toString())
        vm.generate()
        return vm
    }

    @Test
    @Config(qualifiers = "w360dp-h1600dp-xxhdpi")
    fun `schedule of 3 h race with a trained gut at 45 min, large intakes`() {
        val vm = schedule(swim(180.0, IntensityLevel.RACE, trainedGut = true), gels = 8.0, drinks = 1.0, interval = 45)
        // Vue « Liste » : repère « Grosse prise d'un coup » sous chaque prise signalée.
        captureAll("horaires-45min-grosse-prise", prepare = { composeRule.onNodeWithText("Liste").performClick() }) {
            ScheduleRoute(vm, onExit = {}, onStart = {}, onCompanionCard = {})
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h1400dp-xxhdpi")
    fun `schedule of 1 h 31 threshold at 40 min, no stop`() {
        val vm = schedule(swim(91.0, IntensityLevel.THRESHOLD), gels = 2.0, drinks = 0.0, interval = 40)
        captureAll("horaires-1h31-40min-aucun-arret") {
            ScheduleRoute(vm, onExit = {}, onStart = {}, onCompanionCard = {})
        }
    }

    /**
     * BUG-209 : eau libre 2 h 10 Seuil, eau 22 °C. Plan proposé par le moteur sur les produits intégrés (gel 25 g, barre
     * 40 g, boisson 500 mL à 60 g/L, pastille de sel), comme « Proposer un plan » : aucun arrêt au-delà de 60 g / 300 mL.
     */
    private fun proposedTwoHoursTen(): Pair<Long, SessionRepository> {
        val database = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext()).also { db = it }
        val sessions = SessionRepository(database.sessionDao())
        val products = ProductRepository(database.productDao())
        val entity = calculate(swim(130.0, IntensityLevel.THRESHOLD)).toSessionEntity(plannedStart, WeatherSource.NONE)
            .copy(originName = "Tour du lac")
        val id = runBlocking {
            val keys =
                setOf("generic_gel_25g", "generic_bar_40g", "generic_drink_500ml_60gpl", "generic_salt_tablet_200mg")
            val library = products.products.first().filter { it.builtInKey in keys }
            val targets = SessionTargets.of(entity).targets
            val result = PlanComposer().proposePlan(library.map { it.toFuelItem() }, targets)
            val proposal = (result as EngineResult.Success).value
            val items = proposal.lines.map { line ->
                PlannedItem(library.first { it.id.toString() == line.item.id }, line.quantity)
            }
            sessions.create(entity, items = items)
        }
        return id to sessions
    }

    @Test
    @Config(qualifiers = "w360dp-h1400dp-xxhdpi")
    fun `schedule of the proposed plan for 2 h 10 threshold, at most 60 g per stop`() {
        val (id, sessions) = proposedTwoHoursTen()
        val vm = viewModels.track(ScheduleViewModel(id, sessions, inMemoryProfileRepository(), SavedStateHandle()))
        composeRule.waitFor { !vm.state.value.loading && vm.state.value.schedule != null }
        check(vm.state.value.schedule!!.intakes.all { it.carbsGrams <= 60.0 + 1e-9 && it.waterMl <= 300.0 + 1e-9 })
        captureAll("horaires-2h10-seuil", prepare = { composeRule.onNodeWithText("Liste").performClick() }) {
            ScheduleRoute(vm, onExit = {}, onStart = {}, onCompanionCard = {})
        }
    }

    @Test
    fun `companion card of the proposed plan for 2 h 10 threshold`() {
        val (id, sessions) = proposedTwoHoursTen()
        val vm = viewModels.track(ScheduleViewModel(id, sessions, inMemoryProfileRepository(), SavedStateHandle()))
        composeRule.waitFor { !vm.state.value.loading && vm.state.value.schedule != null }
        vm.save()
        composeRule.waitFor { vm.state.value.message == ScheduleMessage.SAVED }
        val details = runBlocking { sessions.getDetails(id)!! }
        val ui = CompanionCardUi(true, details, CompanionPlanModel.stops(details))
        captureAll("carte-accompagnateur-2h10-seuil") { CompanionCardScreen(ui, onBack = {}, zone = ZoneOffset.UTC) }
    }

    @Test
    fun `method page, per-stop paragraph of the swimming section`() {
        val scroll = ScrollState(0)
        val anchor = "Chaque arrêt se prend d"
        captureAll("methode-natation-par-arret", anchor = anchor) { MethodScreen(onBack = {}, scrollState = scroll) }
        // Le texte vient bien de la chaîne T7.
        check(composeRule.activity.getString(R.string.method_swimming_per_intake, "60", "300").startsWith(anchor))
    }

    private companion object {
        const val PAGE_STEP = 0.85f
        const val MAX_PAGES = 12
    }
}

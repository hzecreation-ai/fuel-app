package app.fuel.feature.fueling

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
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
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
import app.fuel.engine.composition.FuelItem
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.feature.live.CompanionCardScreen
import app.fuel.feature.live.CompanionCardUi
import app.fuel.feature.session.SessionFormat
import app.fuel.feature.session.text
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ticket 119 (CA5, CA7, CA11) : écran Horaires d'une natation en eau libre avec ravitaillement. Repère « grosse prise
 * d'un coup » (T5a), avertissement et ses variantes (T5b : glucides ou eau, intervalle ou modifié à la main), texte
 * « aucun arrêt possible » (T6) ; vélo, course, trail gardent leurs textes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IntakeCapScheduleTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val resources get() = composeRule.activity.resources
    private val parameters = EngineParameters.DEFAULT
    private val waterSport = Sport.entries.first { it.waterVenues.isNotEmpty() }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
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
        feedSupport = true
    )

    /** Séance enregistrée avec [gels] gels de 25 g et [drinks] bidons de 500 mL (30 g). */
    private fun save(request: SessionRequest, gels: Double, drinks: Double = 0.0): Long = runBlocking {
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val library = products.products.first()
        val gel = library.first { it.builtInKey == "generic_gel_25g" }
        val drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
        sessions.create(
            calculation.toSessionEntity(0L, WeatherSource.NONE),
            items =
                listOf(PlannedItem(gel, gels)) + if (drinks > 0.0) listOf(PlannedItem(drink, drinks)) else emptyList()
        )
    }

    private fun ready(id: Long): ScheduleViewModel {
        val vm = viewModels.track(ScheduleViewModel(id, sessions, inMemoryProfileRepository(), SavedStateHandle()))
        composeRule.waitFor { !vm.state.value.loading && vm.state.value.schedule != null }
        return vm
    }

    private fun ScheduleViewModel.withInterval(minutes: Int) = apply {
        setIntervalText(minutes.toString())
        generate()
    }

    @Test
    fun `3 h race at 45 min - large carbs intake, line marker and the interval variant`() {
        val vm = ready(save(swim(180.0, IntensityLevel.RACE, trainedGut = true), gels = 8.0, drinks = 1.0))
            .withInterval(45)
        val state = vm.state.value
        val schedule = state.schedule!!
        assertEquals(45.0, schedule.intervalMinutes, 0.0)
        assertTrue(WarningCode.LARGE_INTAKE in schedule.warnings)
        assertFalse("calculé à cet intervalle : pas « à la main »", state.largeIntakeByHand)
        val biggest = schedule.intakes.filter { schedule.largeCarbsIntake(it) }.maxOf { it.carbsGrams }
        assertEquals(
            resources.getString(
                R.string.engine_warning_large_intake_carbs,
                SessionFormat.number(biggest, 0)
            ),
            schedule.largeIntakeWarningText(resources, byHand = false)
        )
        val marked = schedule.intakes.filter { schedule.largeIntakeLineText(resources, it) != null }
        assertTrue(marked.isNotEmpty())
        assertEquals("Grosse prise d'un coup", schedule.largeIntakeLineText(resources, marked.first()))
        // À 30 min (intervalle du sport) : aucune grosse prise.
        vm.withInterval(30)
        assertFalse(WarningCode.LARGE_INTAKE in vm.state.value.schedule!!.warnings)
    }

    @Test
    fun `two gels merged by hand - the by-hand variant`() {
        val vm = ready(save(swim(180.0, IntensityLevel.TEMPO), gels = 3.0))
        val schedule = vm.state.value.schedule!!
        assertFalse(WarningCode.LARGE_INTAKE in schedule.warnings)
        // Trois gels sur une seule prise : 75 g.
        val first = schedule.intakes.first().atMinutes.toInt()
        while (vm.state.value.schedule!!.intakes.size > 1) {
            assertTrue(vm.move(vm.state.value.schedule!!.intakes.last().index, first))
        }
        val state = vm.state.value
        assertTrue(WarningCode.LARGE_INTAKE in state.schedule!!.warnings)
        assertTrue(state.largeIntakeByHand)
        assertEquals(
            "Grosse prise d'un coup (75 g de glucides) : répartis-la sur plusieurs arrêts ou raccourcis l'intervalle.",
            state.schedule!!.largeIntakeWarningText(resources, state.largeIntakeByHand)!!.replace(NBSP, ' ')
        )
    }

    @Test
    fun `water variants when only the water is above its threshold`() {
        val scheduler = IntakeScheduler(parameters.scheduleFor(waterSport))
        val gel = FuelItem("gel", carbsGrams = 25.0)
        val water = FuelItem("water", carbsGrams = 0.0, waterMl = 500.0)
        val built = (
            scheduler.schedule(listOf(PlanLine(gel, 2.0)), 180.0, mapOf("gel" to "Gel", "water" to "Eau"), 30.0) as
                EngineResult.Success
            ).value
        val first = built.intakes.first().atMinutes
        val added = (scheduler.add(built, first, listOf(PlanLine(water, 1.0))) as EngineResult.Success).value
        assertTrue(added.intakes.any { added.largeWaterIntake(it) })
        assertTrue(added.intakes.none { added.largeCarbsIntake(it) })
        assertEquals(
            "Grosse prise d'un coup (500 mL) : raccourcis l'intervalle pour la répartir sur plus d'arrêts.",
            added.largeIntakeWarningText(resources, byHand = false)!!.replace(NBSP, ' ')
        )
        assertEquals(
            "Grosse prise d'un coup (500 mL) : répartis-la sur plusieurs arrêts ou raccourcis l'intervalle.",
            added.largeIntakeWarningText(resources, byHand = true)!!.replace(NBSP, ' ')
        )
    }

    /** CA7 : 1 h 31 et 1 h 34 Seuil à 40 min, aucun arrêt, texte T6 à l'écran ; carte accompagnateur sans plantage. */
    @Test
    fun `1 h 31 and 1 h 34 threshold at 40 min - no stop text on screen, companion card opens`() {
        // Un seul `setContent` par test : l'écran affiché change par cet état.
        val screen = mutableStateOf<@Composable () -> Unit>({})
        composeRule.setContent { FuelTheme { screen.value() } }
        for (minutes in listOf(91.0, 94.0)) {
            val id = save(swim(minutes, IntensityLevel.THRESHOLD), gels = 2.0)
            val vm = ready(id).withInterval(40)
            val state = vm.state.value
            val schedule = state.schedule!!
            assertTrue(schedule.intakes.isEmpty())
            assertTrue(WarningCode.ITEMS_NOT_SCHEDULED in schedule.warnings)
            val text = schedule.noStopsText(resources, state.sportInterval!!.toDouble())!!
            assertEquals(
                "Aucun arrêt possible toutes les 40 min sur cette durée (pas de prise avant 45 min ni " +
                    "dans les 15 dernières minutes) : choisis 30 min pour placer tes prises.",
                text.replace(NBSP, ' ')
            )

            screen.value = { ScheduleRoute(vm, onExit = {}, onStart = {}, onCompanionCard = {}) }
            composeRule.waitForIdle()
            composeRule.onNodeWithText(text, substring = true).performScrollTo().assertExists()
            composeRule.onNodeWithText(WarningCode.ITEMS_NOT_SCHEDULED.text(resources, parameters), substring = true)
                .assertDoesNotExist()

            val details = runBlocking { sessions.getDetails(id)!! }
            screen.value = {
                CompanionCardScreen(
                    CompanionCardUi(true, details, CompanionPlanModel.stops(details)),
                    onBack = {},
                    zone = ZoneOffset.UTC
                )
            }
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `land sports - no large intake, generic text for unplaced products`() {
        for (sport in listOf(Sport.CYCLING, Sport.RUNNING, Sport.TRAIL)) {
            val schedule = parameters.scheduleFor(sport)
            assertNull(schedule.largeIntakeCarbsGrams)
            assertNull(schedule.largeIntakeWaterMl)
            val scheduler = IntakeScheduler(schedule)
            val gel = FuelItem("gel", carbsGrams = 25.0)
            // 10 min : trop court pour un créneau ; le texte « aucun arrêt » ne s'applique pas à terre.
            val short = (
                scheduler.schedule(
                    listOf(PlanLine(gel, 4.0)),
                    10.0,
                    mapOf("gel" to "Gel"),
                    null
                ) as EngineResult.Success
                ).value
            assertTrue(WarningCode.ITEMS_NOT_SCHEDULED in short.warnings)
            assertNull(short.noStopsText(resources, 30.0))
            assertNull(short.largeIntakeWarningText(resources, byHand = false))
        }
    }

    private companion object {
        const val NBSP = '\u00A0'
    }
}

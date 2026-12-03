package app.fuel.feature.session

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.R
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.model.IntakeKind
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOriginInfo
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.toSessionEntity
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.location.CoarseLocationProvider
import app.fuel.location.Coordinates
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.network.weather.WeatherForecast
import app.fuel.network.weather.WeatherProvider
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.NoLocationPermission
import app.fuel.testing.UnusedWeatherProvider
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.assertHoldsFor
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import app.fuel.testing.waitFor
import app.fuel.ui.theme.FuelTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * QA de BUG-054 : cas non couverts par les tests du développeur.
 * - modification d'une séance enregistrée **avec horaires** (023) : retour pendant le calcul sans toucher la base,
 *   puis calcul complet et confirmation avant d'effacer les horaires ;
 * - retour **système** pendant le calcul, et depuis un résultat ouvert de l'accueil (022) ;
 * - rotation (recréation de l'écran, même ViewModel) pendant le calcul ;
 * - calcul annulé puis relancé aussitôt (robustesse du `finally`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CalculatingQaTest {
    @get:Rule(order = 0)
    val mainDispatcher = MainDispatcherRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profiles = inMemoryProfileRepository()
    private val zone = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), zone)
    private val start = ZonedDateTime.of(2026, 11, 26, 9, 30, 0, 0, zone).toInstant().toEpochMilli()

    /** Chaque appel attend [gate] si elle est posée (une barrière par appel). */
    private class GatedWeather : WeatherProvider {
        override val attributionUrl = "https://open-meteo.com/"
        var gate: CompletableDeferred<Unit>? = null
        var calls = 0

        override suspend fun forecastAt(
            latitude: Double,
            longitude: Double,
            startAt: Instant
        ): NetworkResult<WeatherForecast> {
            calls++
            gate?.let {
                gate = null
                it.await()
            }
            return NetworkResult.Success(WeatherForecast(24.0, 55.0, startAt))
        }
    }

    private object Here : CoarseLocationProvider {
        override fun hasPermission() = true

        override suspend fun current() = Coordinates(48.86, 2.35)
    }

    private val weather = GatedWeather()

    private val ride = PlannedWorkout(
        id = "92000001", name = "Sortie longue Z2", category = "WORKOUT", typeLabel = "Ride", sport = Sport.CYCLING,
        start = LocalDateTime.parse("2026-11-26T09:30:00"), durationMinutes = 150, intensityFactor = 0.72,
        level = IntensityLevel.EASY, ftpWatts = 250, plannedWorkJoules = 1_620_000.0, distanceKm = null,
        trainingLoad = null, carbsPerHour = null, missing = emptySet()
    )

    private fun text(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210) } }
    }

    @After
    fun tearDown() {
        weather.gate?.complete(Unit)
        viewModels.stopAll()
        db.close()
    }

    private fun newViewModel(
        editSessionId: Long? = null,
        intervalsWorkout: PlannedWorkout? = null,
        withWeather: Boolean = true
    ) = viewModels.track(
        newSessionViewModel(
            profiles,
            sessions,
            clock,
            savedState = SavedStateHandle(),
            weatherProvider = if (withWeather) weather else UnusedWeatherProvider,
            locationProvider = if (withWeather) Here else NoLocationPermission,
            editSessionId = editSessionId,
            intervalsWorkout = intervalsWorkout
        )
    )

    /** Séance prévue avec un plan (2 gels) et deux prises enregistrées (horaires). */
    private fun savedSessionWithSchedule(): Long = runBlocking {
        val request = SessionRequest(
            sport = Sport.CYCLING,
            intensityMode = IntensityMode.IF,
            durationMinutes = 120.0,
            ftpWatts = 210.0,
            intensityFactor = 0.70,
            sweatProfile = SweatProfile.MEDIUM
        )
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        val entity = calculation.toSessionEntity(
            start,
            WeatherSource.NONE,
            SessionOriginInfo(SessionOrigin.MANUAL, null, null)
        )
        val gel = products.get(products.add(ProductEntity(name = "Gel", type = ProductType.GEL, carbsG = 25.0)))!!
        val id = sessions.create(entity, listOf(PlannedItem(gel, 2.0)))
        sessions.replaceSchedule(
            id,
            listOf(PlannedItem(gel, 2.0)),
            listOf(PlannedIntake(0, intake(1800)), PlannedIntake(0, intake(3600))),
            intervalMinutes = 30
        )
        id
    }

    private fun intake(offsetSec: Int) = ScheduledIntakeEntity(
        sessionId = 0,
        plannedOffsetSec = offsetSec,
        kind = IntakeKind.EAT,
        label = "Gel",
        carbsG = 25.0,
        waterMl = 0.0,
        sodiumMg = 0.0
    )

    private fun details(id: Long) = runBlocking { sessions.getDetails(id)!! }

    /** Durée passée à 3 h, puis « Récupérer la météo » retenue et « Calculer » : écran bloqué. */
    private fun NewSessionViewModel.calculateEditedWhileForecastLoads(): CompletableDeferred<Unit> {
        awaitCondition { state.value.form != null }
        edit { it.copy(durationHoursText = "3", durationMinutesText = "0") }
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        fetchWeather()
        calculate()
        assertTrue("écran bloqué pendant le calcul (023)", state.value.calculating)
        return gate
    }

    @Test
    fun `editing a session with a schedule then back during the calculation leaves the database untouched`() {
        val id = savedSessionWithSchedule()
        val before = details(id)
        val vm = newViewModel(editSessionId = id)
        val gate = vm.calculateEditedWhileForecastLoads()

        assertFalse("retour : écran quitté", vm.back())
        gate.complete(Unit)
        assertHoldsFor("aucun résultat après l'annulation") {
            !vm.state.value.calculating && vm.state.value.calculation == null
        }

        assertFalse(vm.state.value.calculating)
        assertNull("aucun résultat après l'annulation", vm.state.value.calculation)
        assertFalse(vm.state.value.edit.confirmScheduleReset)
        val after = details(id)
        assertEquals("séance inchangée", before.session, after.session)
        assertEquals("horaires conservés", listOf(1800, 3600), after.intakes.map { it.plannedOffsetSec })
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
    }

    @Test
    fun `editing a session with a schedule, the calculation ends then saving still asks before clearing it`() {
        val id = savedSessionWithSchedule()
        val vm = newViewModel(editSessionId = id)
        val gate = vm.calculateEditedWhileForecastLoads()
        vm.requestDelete()
        assertFalse(vm.state.value.edit.confirmDelete)

        gate.complete(Unit)
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        assertFalse(vm.state.value.calculating)
        val calculation = requireNotNull(vm.state.value.calculation)
        assertEquals(180.0, calculation.durationMinutes, 1e-9)
        assertEquals("prévision attendue puis utilisée", 24.0, calculation.request.temperatureCelsius!!, 1e-9)

        vm.save()
        awaitCondition { vm.state.value.edit.confirmScheduleReset }
        assertEquals("horaires intacts avant confirmation", 2, details(id).intakes.size)
        vm.confirmScheduleReset()
        awaitCondition { vm.state.value.saveStatus == SaveStatus.SAVED }
        assertTrue(details(id).intakes.isEmpty())
        assertEquals(1, runBlocking { sessions.sessions().first() }.size)
    }

    @Test
    fun `cancelled calculation followed by a new one keeps the screen locked until the new result`() {
        val vm = newViewModel()
        vm.edit {
            it.copy(
                startTimeText = "10:00",
                durationHoursText = "2",
                durationMinutesText = "30",
                intensityMode = IntensityMode.LEVEL,
                level = IntensityLevel.TEMPO
            )
        }
        val first = CompletableDeferred<Unit>()
        weather.gate = first
        vm.fetchWeather()
        vm.calculate()
        assertTrue(vm.state.value.calculating)
        assertFalse(vm.back())
        // Nouveau calcul aussitôt (même ViewModel) : la fin du calcul annulé ne doit pas le débloquer.
        vm.calculate()
        assertHoldsFor("nouveau calcul toujours bloqué") { vm.state.value.calculating }
        first.complete(Unit)
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        assertFalse(vm.state.value.calculating)
    }

    @Test
    fun `intervals workout picked from the list locks the screen while its forecast loads (CA4)`() {
        val vm = newViewModel()
        awaitCondition { vm.state.value.form != null }
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        // Choix dans la liste : la météo du départ est récupérée aussitôt (position autorisée), retenue ici.
        vm.pickWorkout(ride)
        assertEquals(WeatherFetch.Loading, vm.state.value.weather)
        vm.calculate()
        assertTrue(vm.state.value.calculating)
        vm.useIntervalsFtp()
        vm.edit { it.copy(durationHoursText = "5") }
        assertEquals("saisie ignorée", "2", vm.state.value.form!!.durationHoursText)

        gate.complete(Unit)
        awaitCondition { vm.state.value.step == SessionStep.RESULT }
        assertFalse(vm.state.value.calculating)
        assertEquals(SessionOrigin.INTERVALS, vm.state.value.form!!.origin.origin)
        assertEquals(1, weather.calls)
    }

    /** Écran affiché, dispatcher de retour système récupéré. */
    private fun showRoute(vm: NewSessionViewModel, onExit: () -> Unit): OnBackPressedDispatcher {
        var dispatcher: OnBackPressedDispatcher? = null
        composeRule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            FuelTheme { NewSessionRoute(vm, onExit = onExit) }
        }
        composeRule.waitForIdle()
        return requireNotNull(dispatcher)
    }

    private fun systemBack(dispatcher: OnBackPressedDispatcher) {
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun NewSessionViewModel.fillAndMoveStart() {
        edit {
            it.copy(
                startTimeText = "10:00",
                durationHoursText = "2",
                durationMinutesText = "30",
                intensityMode = IntensityMode.LEVEL,
                level = IntensityLevel.TEMPO
            )
        }
        fetchWeather()
        awaitCondition { state.value.weather != WeatherFetch.Loading }
        edit { it.copy(startTimeText = "14:00") }
    }

    @Test
    fun `system back during the calculation leaves the screen and saves nothing`() {
        var exits = 0
        val vm = newViewModel()
        val dispatcher = showRoute(vm) { exits++ }
        vm.fillAndMoveStart()
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitForIdle()
        assertTrue(vm.state.value.calculating)

        systemBack(dispatcher)
        // BUG-112 (ticket 075) : calcul annulé, puis confirmation avant de perdre la saisie.
        composeRule.waitForIdle()
        assertEquals(0, exits)
        composeRule.onNodeWithText(text(R.string.session_leave_quit)).performClick()
        composeRule.waitForIdle()

        assertEquals("retour système : une seule sortie", 1, exits)
        assertFalse(vm.state.value.calculating)
        gate.complete(Unit)
        assertHoldsFor("aucun résultat après le retour système") { vm.state.value.step == SessionStep.FORM }
        assertTrue(runBlocking { sessions.sessions().first() }.isEmpty())
    }

    @Test
    fun `system back from a result opened from home leaves the flow, from the detail it returns to the result`() {
        var exits = 0
        val vm = newViewModel(intervalsWorkout = ride, withWeather = false)
        awaitCondition { !vm.state.value.autoCalculating }
        assertTrue(vm.state.value.openedOnResult)
        val dispatcher = showRoute(vm) { exits++ }

        vm.showDetail()
        composeRule.waitForIdle()
        systemBack(dispatcher)
        assertEquals("détail ⇒ résultat", SessionStep.RESULT, vm.state.value.step)
        assertEquals(0, exits)

        systemBack(dispatcher)
        assertEquals("résultat ouvert depuis l'accueil ⇒ sortie (022 CA3)", 1, exits)
        assertTrue("rien d'enregistré", runBlocking { sessions.sessions().first() }.isEmpty())
    }

    @Test
    fun `system back from the result after edit parameters returns to the form (022 CA3b)`() {
        var exits = 0
        val vm = newViewModel(intervalsWorkout = ride, withWeather = false)
        awaitCondition { !vm.state.value.autoCalculating }
        val dispatcher = showRoute(vm) { exits++ }
        vm.editParameters()
        vm.calculate()
        composeRule.waitForIdle()
        assertEquals(SessionStep.RESULT, vm.state.value.step)

        systemBack(dispatcher)
        assertEquals(SessionStep.FORM, vm.state.value.step)
        assertEquals(0, exits)
    }

    @Test
    fun `rotation during the calculation keeps the screen locked, then shows the result`() {
        val vm = newViewModel()
        val tester = StateRestorationTester(composeRule)
        tester.setContent { FuelTheme { NewSessionRoute(vm, onExit = {}) } }
        composeRule.waitForIdle()
        vm.fillAndMoveStart()
        val gate = CompletableDeferred<Unit>()
        weather.gate = gate
        composeRule.onNodeWithText(text(R.string.session_calculate)).performClick()
        composeRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertTrue(vm.state.value.calculating)
        composeRule.onNodeWithContentDescription(text(R.string.session_calculating))
            .assertIsDisplayed()
            .assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.session_duration_hours)).performScrollTo().assertIsNotEnabled()

        gate.complete(Unit)
        composeRule.waitFor { vm.state.value.step == SessionStep.RESULT }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.nutrient_name_carbs)).assertIsDisplayed()
        assertFalse(vm.state.value.calculating)
    }
}

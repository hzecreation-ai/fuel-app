package app.fuel.feature.fueling

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.EngineParameters
import app.fuel.engine.InputError
import app.fuel.engine.WarningCode
import app.fuel.feature.session.SessionCalculator
import app.fuel.feature.session.SessionOutcome
import app.fuel.feature.session.SessionRequest
import app.fuel.feature.session.toSessionEntity
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Horaires des prises sur une vraie séance enregistrée (Room en mémoire) — ticket 014. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScheduleViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profiles = inMemoryProfileRepository()
    private var sessionId = 0L
    private lateinit var gel: ProductEntity
    private lateinit var drink: ProductEntity

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        products = ProductRepository(db.productDao())
        // Vélo 2 h ; plan : 4 gels de 25 g et 2 bidons de 500 mL à 30 g.
        val request = SessionRequest(Sport.CYCLING, IntensityMode.RPE, durationMinutes = 120.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        runBlocking {
            val library = products.products.first()
            gel = library.first { it.builtInKey == "generic_gel_25g" }
            drink = library.first { it.builtInKey == "generic_drink_500ml_60gpl" }
            sessionId = sessions.create(
                calculation.toSessionEntity(0L, WeatherSource.NONE),
                items = listOf(PlannedItem(gel, 4.0), PlannedItem(drink, 2.0))
            )
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun <T : Any> await(block: () -> T?): T = runBlocking {
        withTimeout(5_000) {
            var value = block()
            while (value == null) {
                delay(10)
                value = block()
            }
            value
        }
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle(), id: Long = sessionId) =
        viewModels.track(ScheduleViewModel(id, sessions, profiles, handle))

    private fun ready(vm: ScheduleViewModel): ScheduleUiState = await { vm.state.value.takeIf { !it.loading } }

    private fun rows(): List<ScheduledIntakeEntity> = runBlocking { sessions.getDetails(sessionId)!!.orderedIntakes() }

    private fun saveAndWait(vm: ScheduleViewModel) {
        vm.save()
        await { vm.state.value.takeIf { !it.saving && it.message != null } }
        assertEquals(ScheduleMessage.SAVED, vm.state.value.message)
        vm.onMessageShown()
    }

    @Test
    fun `schedule is generated from the saved plan every 20 minutes by default`() {
        val state = ready(viewModel())
        val schedule = state.schedule!!
        assertEquals("20", state.intervalText)
        // Ticket 028 : les gels gardent leurs créneaux, les bidons passent sur la piste hydratation.
        assertEquals(listOf(20.0, 40.0, 80.0, 100.0), schedule.intakes.map { it.atMinutes })
        assertEquals(100.0, schedule.carbsGrams, 1e-9)
        assertEquals(0.0, schedule.waterMl, 1e-9)
        val hydration = state.hydration!!
        assertTrue(hydration.planned)
        assertEquals(10.0, hydration.rhythmMinutes, 1e-9)
        assertEquals(1_000.0, hydration.totalMl, 1e-9)
        assertEquals(500.0, hydration.mlPerHour, 1e-9)
        assertEquals(listOf(60.0, 120.0), hydration.containers.map { it.finishAtMinutes })
        // Tout le plan est couvert : 4 × 25 g en prises + 2 × 30 g en boisson.
        assertEquals(state.planTotals.carbsGrams, schedule.carbsGrams + hydration.carbsGrams, 1e-9)
        assertFalse(state.totalsBelowPlan || state.totalsAbovePlan)
        assertTrue(schedule.warnings.isEmpty())
        assertTrue(state.editable && state.dirty && state.canSave && !state.hasSaved)
    }

    @Test
    fun `interval can be changed for the session and saved as the global default`() {
        val vm = viewModel()
        ready(vm)
        vm.setIntervalText("30 min")
        assertEquals("30", vm.state.value.intervalText)
        vm.generate()
        assertEquals(listOf(30.0, 60.0, 90.0), vm.state.value.schedule!!.intakes.map { it.atMinutes })
        vm.setIntervalText("2")
        vm.generate()
        // Hors bornes : l'échéancier en cours est gardé, seule l'erreur s'affiche (revue 014, remarque 4) ; pas de
        // bouton « réglage global » (BUG-026).
        assertEquals(listOf(30.0, 60.0, 90.0), vm.state.value.schedule!!.intakes.map { it.atMinutes })
        assertFalse(vm.state.value.canSaveDefaultInterval)
        assertEquals(listOf(InputError.INTERVAL_OUT_OF_RANGE), vm.state.value.errors)
        vm.setIntervalText("")
        vm.generate()
        assertTrue(vm.state.value.intervalFormatError)

        vm.setIntervalText("30")
        vm.saveIntervalAsDefault()
        await { vm.state.value.message }
        assertEquals(30, runBlocking { profiles.current().reminderIntervalMin })
        // Séance suivante : l'intervalle par défaut est le réglage global.
        assertEquals("30", ready(viewModel(id = runBlocking { copySession() })).intervalText)
    }

    private suspend fun copySession(): Long {
        val details = sessions.getDetails(sessionId)!!
        return sessions.create(details.session, listOf(PlannedItem(gel, 2.0)))
    }

    @Test
    fun `move, remove and add recalculate totals and warnings`() {
        val vm = viewModel()
        val before = ready(vm).schedule!!
        // Déplacer la 1re prise à 5 min : acceptée mais signalée (RAV-4 CA2, modification manuelle).
        assertTrue(vm.move(1, 5))
        val moved = vm.state.value.schedule!!
        assertEquals(5.0, moved.intakes.first().atMinutes, 1e-9)
        assertTrue(WarningCode.INTAKE_IN_NO_CARB_WINDOW in moved.warnings)
        // Hors de la séance : refusé, erreur traduite dans le dialogue.
        assertFalse(vm.move(1, 500))
        assertEquals(listOf(InputError.INTAKE_TIME_OUT_OF_RANGE), vm.state.value.editErrors)

        val first = moved.intakes.first()
        assertTrue(vm.remove(1))
        val removed = vm.state.value.schedule!!
        assertEquals(before.intakes.size - 1, removed.intakes.size)
        assertEquals(before.carbsGrams - first.carbsGrams, removed.carbsGrams, 1e-9)
        assertFalse(WarningCode.INTAKE_IN_NO_CARB_WINDOW in removed.warnings)

        assertTrue(vm.add(PlanItem.keyOf(gel), 1.0, 50))
        val added = vm.state.value.schedule!!
        assertEquals(removed.carbsGrams + 25.0, added.carbsGrams, 1e-9)
        assertTrue(added.intakes.any { it.atMinutes == 50.0 && it.carbsGrams == 25.0 })
        assertTrue(vm.state.value.dirty)
    }

    @Test
    fun `saved intakes are pending, with their minutes, and come back on reopening`() {
        val vm = viewModel()
        ready(vm)
        vm.move(2, 45)
        val edited = vm.state.value.schedule!!
        saveAndWait(vm)
        assertTrue(vm.state.value.readyToStart)

        val saved = rows()
        assertEquals(edited.intakes.map { (it.atMinutes * 60).toInt() }, saved.map { it.plannedOffsetSec })
        assertTrue(saved.all { it.status == IntakeStatus.PENDING && it.sessionItemId != null })
        assertTrue(saved.all { it.label.length <= ScheduledIntakeEntity.LABEL_MAX_LENGTH })
        assertEquals(edited.carbsGrams, saved.sumOf { it.carbsG }, 1e-9)

        val reopened = ready(viewModel())
        val schedule = reopened.schedule!!
        assertTrue(reopened.restoredFromSave && !reopened.dirty && reopened.readyToStart)
        assertEquals(edited.intakes.map { it.atMinutes }, schedule.intakes.map { it.atMinutes })
        assertEquals(edited.intakes.map { it.label }, schedule.intakes.map { it.label })
        assertEquals(edited.waterMl, schedule.waterMl, 1e-9)
    }

    @Test
    fun `saving twice does not double the plan quantities`() {
        val vm = viewModel()
        ready(vm)
        saveAndWait(vm)
        val again = viewModel()
        ready(again)
        again.remove(1)
        saveAndWait(again)
        val details = runBlocking { sessions.getDetails(sessionId)!! }
        assertEquals(listOf(4.0, 2.0), FuelingPlanOps.fromSession(details.items).map { it.quantity })
        assertEquals(3, details.intakes.size)
        // Plan rechargé intact par la composition.
        assertEquals(160.0, ready(viewModel()).planTotals.carbsGrams, 1e-9)
    }

    @Test
    fun `schedule in progress survives process death`() {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        ready(vm)
        vm.setIntervalText("30")
        vm.generate()
        vm.remove(1)
        val expected = vm.state.value.schedule
        val restored = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        val state = ready(viewModel(restored))
        assertEquals(expected, state.schedule)
        assertEquals("30", state.intervalText)
        assertTrue(state.dirty)
    }

    @Test
    fun `products without an allowed slot are reported`() {
        // 25 min : aucun créneau entre 10 min et la fin − 15 min ; gels et boisson sucrée non placés.
        val shortId = runBlocking {
            val session = sessions.getDetails(sessionId)!!.session
            sessions.create(session.copy(durationMin = 25), listOf(PlannedItem(gel, 1.0)))
        }
        val state = ready(viewModel(id = shortId))
        val schedule = state.schedule!!
        assertTrue(schedule.intakes.isEmpty())
        assertEquals(1, schedule.unplaced.size)
        assertEquals(listOf(WarningCode.ITEMS_NOT_SCHEDULED), schedule.warnings)
        assertFalse(state.canSave)
    }

    @Test
    fun `started session and unknown session are read only`() {
        runBlocking { sessions.updateStatus(sessionId, SessionStatus.RUNNING) }
        val state = ready(viewModel())
        assertFalse(state.editable)
        assertFalse(state.canSave)
        assertNotNull(state.schedule)
        assertTrue(ready(viewModel(id = 9_999)).notFound)
    }

    @Test
    fun `the session interval is stored with the schedule and found again after manual edits (BUG-027)`() {
        val vm = viewModel()
        ready(vm)
        vm.setIntervalText("30")
        vm.generate()
        assertTrue(vm.move(1, 5))
        assertTrue(vm.add(PlanItem.keyOf(gel), 1.0, 70))
        saveAndWait(vm)
        assertEquals(30, runBlocking { sessions.getDetails(sessionId)!!.session.intakeIntervalMin })
        assertEquals("30", ready(viewModel()).intervalText)
        // Le réglage global (20 min) n'est pas touché.
        assertEquals(20, runBlocking { profiles.current().reminderIntervalMin })
    }

    @Test
    fun `an out of range interval is never saved as the default (BUG-026)`() {
        val vm = viewModel()
        ready(vm)
        vm.setIntervalText("200")
        assertFalse(vm.state.value.canSaveDefaultInterval)
        vm.saveIntervalAsDefault()
        assertEquals(listOf(InputError.INTERVAL_OUT_OF_RANGE), vm.state.value.errors)
        assertEquals(20, runBlocking { profiles.current().reminderIntervalMin })
        // Une valeur hors bornes déjà stockée est ramenée au défaut à la lecture du profil.
        runBlocking { profiles.update { it.copy(reminderIntervalMin = 999) } }
        assertEquals(20, runBlocking { profiles.current().reminderIntervalMin })
    }

    @Test
    fun `gap with the plan is reported as below or above`() {
        val vm = viewModel()
        ready(vm)
        assertFalse(vm.state.value.totalsBelowPlan || vm.state.value.totalsAbovePlan)
        vm.add(PlanItem.keyOf(gel), 1.0, 50)
        assertTrue(vm.state.value.totalsAbovePlan)
        assertFalse(vm.state.value.totalsBelowPlan)
        vm.remove(1)
        vm.remove(1)
        assertTrue(vm.state.value.totalsBelowPlan)
    }

    /** Ticket 028, CA3 : rythme par séance (défaut du profil), total horaire inchangé, enregistré avec la séance. */
    @Test
    fun `hydration rhythm is chosen per session and saved with it`() {
        runBlocking { profiles.update { it.copy(hydrationRhythmMin = 15) } }
        val vm = viewModel()
        val state = ready(vm)
        assertEquals(15, state.rhythm)
        val before = state.hydration!!
        assertEquals(15.0, before.rhythmMinutes, 1e-9)
        vm.setRhythm(20)
        val after = vm.state.value.hydration!!
        assertEquals(20.0, after.rhythmMinutes, 1e-9)
        assertEquals(before.mlPerHour, after.mlPerHour, 1e-9)
        assertEquals(before.sipMl * 20.0 / 15.0, after.sipMl, 1e-9)
        vm.setRhythm(12)
        assertEquals(20, vm.state.value.rhythm)
        saveAndWait(vm)
        assertEquals(20, runBlocking { sessions.get(sessionId)!!.hydrationRhythmMin })
        assertEquals(20, ready(viewModel()).rhythm)
        // « Pour mes prochaines séances » : le profil prend le rythme choisi.
        vm.saveRhythmAsDefault()
        await { vm.state.value.message }
        assertEquals(20, runBlocking { profiles.current().hydrationRhythmMin })
    }

    /** Ticket 028, CA4 : rappels prévus — prises « + boire », bidon 1 à finir, pas de gorgées par défaut. */
    @Test
    fun `planned reminders merge the drink into intakes`() {
        val state = ready(viewModel())
        val reminders = state.reminders
        assertEquals(state.schedule!!.intakes.size + 1, reminders.size)
        assertTrue(reminders.filter { it.intake != null }.all { it.drink })
        assertEquals(60.0, reminders.single { it.intake == null }.atMinutes, 1e-9)
        assertTrue(reminders.none { it.sipMl != null })
    }

    /**
     * Ticket 028, CA5 : séance de 45 min enregistrée avec les paramètres de la version 5 (seuil 60 min) ⇒ pas de plan
     * de boisson imposé, même avec une boisson au plan (règle de la séance gardée, ADR 006).
     */
    @Test
    fun `short session saved with version 5 parameters has no imposed drink plan`() {
        val entity = shortSessionEntity()
        val v5 = EngineParameters.DEFAULT.copy(
            schedule = EngineParameters.DEFAULT.schedule.copy(minHydrationPlanMinutes = 60.0)
        )
        val shortId = runBlocking {
            sessions.create(
                entity.copy(paramsJson = PersistenceJson.encodeToString(EngineParameters.serializer(), v5)),
                items = listOf(PlannedItem(drink, 1.0))
            )
        }
        val state = ready(viewModel(id = shortId))
        val hydration = state.hydration!!
        assertTrue(hydration.shortSession)
        assertFalse(hydration.planned)
        assertTrue(state.reminders.isEmpty())
    }

    /** BUG-082 : depuis la version 6, la boisson au plan d'une sortie de 45 min est suivie (piste, rappels). */
    @Test
    fun `short session with a drink has a drink plan`() {
        val shortId = runBlocking {
            sessions.create(shortSessionEntity(), items = listOf(PlannedItem(drink, 1.0)))
        }
        val state = ready(viewModel(id = shortId))
        val hydration = state.hydration!!
        assertFalse(hydration.shortSession)
        assertTrue(hydration.planned)
        assertTrue(hydration.containers.isNotEmpty())
    }

    private fun shortSessionEntity(): SessionEntity {
        val request = SessionRequest(Sport.RUNNING, IntensityMode.RPE, durationMinutes = 45.0, rpe = 5)
        val calculation = (SessionCalculator().calculate(request) as SessionOutcome.Success).calculation
        return calculation.toSessionEntity(0L, WeatherSource.NONE)
    }
}

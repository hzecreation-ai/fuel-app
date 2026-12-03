package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionEditing
import app.fuel.domain.SessionForm
import app.fuel.domain.SessionForm.Companion.prefilled
import app.fuel.domain.SessionOutcome
import app.fuel.domain.SessionRequest
import app.fuel.domain.blocksAveragePowerWatts
import app.fuel.domain.storedRequest
import app.fuel.domain.toPrefill
import app.fuel.engine.AssumptionCode
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.network.common.NetworkResult
import app.fuel.network.intervals.PlannedWorkout
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MockIntervals
import app.fuel.testing.MockIntervals.Companion.json
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * QA du ticket 096 (revue + QA du 02/12/2026) : replis identiques au calcul d'avant, FTP différentes entre
 * Intervals.icu et le profil, effacement du nouveau champ par le ViewModel (BUG-024), séances enregistrées relues
 * à l'identique (`inputsJson` sans le champ) et édition d'une séance enregistrée.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BlocksAveragePowerQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()

    private val clock = Clock.fixed(Instant.parse("2026-12-02T08:00:00Z"), ZoneId.of("Europe/Paris"))
    private val profile = UserProfile(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0)

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        sessions = SessionRepository(db.sessionDao())
        runBlocking { profiles.update { it.copy(mainSport = Sport.CYCLING, ftpW = 210, weightKg = 70.0) } }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    /** Événement vélo de 60 min, IF 0,76, `icu_ftp` donné ; [doc] : contenu du `workout_doc` (ou rien). */
    private fun event(id: Int, doc: String?, icuFtp: Int = 210, intensity: Double = 76.0) = buildString {
        append("""{"id": $id, "name": "Séance $id", "category": "WORKOUT", "type": "VirtualRide",""")
        append(""" "start_date_local": "2026-12-03T18:00:00", "moving_time": 3600,""")
        append(""" "icu_intensity": $intensity, "icu_ftp": $icuFtp""")
        if (doc != null) append(""", "workout_doc": $doc""")
        append("}")
    }

    private fun load(vararg events: String): List<PlannedWorkout> = runBlocking {
        val intervals = MockIntervals(clock) { json(events.joinToString(",", "[", "]")) }
        intervals.connect()
        (intervals.source.week() as NetworkResult.Success).value
    }

    private fun form(workout: PlannedWorkout, p: UserProfile = profile): SessionForm =
        SessionForm.initial(p, clock.instant(), clock.zone)
            .prefilled(workout.toPrefill(p, clock.zone), p, clock.instant(), clock.zone)

    private fun calculate(form: SessionForm, p: UserProfile = profile): SessionCalculation =
        (SessionCalculator().calculate(requireNotNull(form.toRequest(p))) as SessionOutcome.Success).calculation

    private val strides = """{"steps":[
        {"duration":600,"ramp":true,"power":{"units":"%ftp","start":50,"end":70}},
        {"duration":1200,"power":{"units":"%ftp","start":70,"end":80}},
        {"reps":4,"steps":[{"duration":30,"power":{"units":"%ftp","value":120}},
                           {"duration":60,"power":{"units":"%ftp","value":55}}]},
        {"duration":840,"power":{"units":"%ftp","start":70,"end":80}},
        {"duration":600,"ramp":true,"power":{"units":"%ftp","start":65,"end":45}}
    ]}"""

    @Test
    fun `every fallback gives exactly the calculation without blocks (CA3)`() {
        val fallbacks = mapOf(
            "bloc libre" to """{"steps":[{"duration":3500,"power":{"value":70}},{"duration":100,"freeride":true}]}""",
            "distance" to
                """{"steps":[{"duration":3400,"power":{"value":70}},{"distance":2000,"power":{"value":70}}]}""",
            "< 90 %" to
                """{"steps":[{"duration":3000,"power":{"value":70}},{"duration":600,"hr":{"value":80,"units":"%lthr"}}]}""",
            "durée + 6 %" to """{"steps":[{"duration":3816,"power":{"value":70}}]}""",
            "durée − 6 %" to """{"steps":[{"duration":3384,"power":{"value":70}}]}""",
            "VI < 1,0" to """{"steps":[{"duration":3600,"power":{"value":80}}]}""",
            "VI > 1,3" to """{"steps":[{"duration":3600,"power":{"value":55}}]}""",
            "zone" to """{"steps":[{"duration":3600,"power":{"value":2,"units":"power_zone"}}]}""",
            "illisible" to """{"steps":"oops"}""",
            "vide" to """{}"""
        )
        val events = fallbacks.values.mapIndexed { i, doc -> event(96100 + i, doc) } + event(96199, null)
        val workouts = load(*events.toTypedArray())
        val reference = workouts.single { it.id == "96199" }
        val referenceCalc = calculate(form(reference))
        assertTrue(AssumptionCode.DEFAULT_VARIABILITY_INDEX in referenceCalc.assumptions)
        fallbacks.keys.forEachIndexed { i, name ->
            val workout = workouts.single { it.id == "${96100 + i}" }
            assertNull("$name : fraction", workout.blocksPowerFraction)
            val prefill = workout.toPrefill(profile, clock.zone)
            assertNull("$name : travail prévu", prefill.plannedWorkJoules)
            assertNull("$name : puissance des blocs", prefill.blocksAveragePowerWatts)
            val calc = calculate(form(workout))
            // Même entrée moteur (hors identité de la séance) et même résultat, sans message ajouté.
            assertEquals("$name : entrée moteur", referenceCalc.request, calc.request)
            assertEquals("$name : glucides", referenceCalc.carbs, calc.carbs)
            assertEquals("$name : hydratation", referenceCalc.hydration, calc.hydration)
            assertEquals("$name : hypothèses", referenceCalc.assumptions, calc.assumptions)
            assertEquals("$name : avertissements", referenceCalc.warnings, calc.warnings)
        }
    }

    @Test
    fun `different FTP in Intervals and in the profile keep the relative blocks and no inconsistency warning`() {
        // %ftp : Intervals.icu à 250 W, profil à 210 W ⇒ même fraction, appliquée à la FTP du profil.
        val pct = load(event(96201, strides, icuFtp = 250)).single()
        val form = form(pct)
        assertEquals(0.6933 * 210, form.blocksAveragePowerWatts!!, 0.1)
        val calc = calculate(form)
        assertEquals(26.0, calc.carbs.values.targetGramsPerHour, 1.0)
        assertFalse(WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calc.warnings)
        // NP du moteur = IF × FTP du profil = 159,6 W ; VI implicite = 159,6 / 145,6 ≈ 1,10 (celui des blocs).
        assertEquals(159.6, calc.carbs.step(StepId.NORMALIZED_POWER)!!, 0.1)

        // Watts : 150 W constants pour `icu_ftp` 200 (75 %), IF 0,78 ; profil à 250 W ⇒ 187,5 W.
        val watts = load(
            event(96202, """{"steps":[{"duration":3600,"power":{"value":150,"units":"w"}}]}""", icuFtp = 200, 78.0)
        ).single()
        val high = profile.copy(ftpW = 250)
        val wattsForm = form(watts, high)
        assertEquals(187.5, wattsForm.blocksAveragePowerWatts!!, 1e-6)
        assertFalse(WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calculate(wattsForm, high).warnings)
    }

    @Test
    fun `implied VI of 1,3 at the edge is accepted without engine warning`() {
        // 60 % FTP de moyenne, IF 0,78 : VI implicite 1,30 (borne incluse).
        val edge = load(event(96301, """{"steps":[{"duration":3600,"power":{"value":60}}]}""", intensity = 78.0))
            .single()
        assertNotNull(edge.blocksPowerFraction)
        val calc = calculate(form(edge))
        assertFalse(WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY in calc.warnings)
        assertTrue(AssumptionCode.PLANNED_WORK_USED in calc.assumptions)
    }

    private fun ride(fraction: Double?, joules: Double? = null) = PlannedWorkout(
        id = "96400001", name = "Endurance + Strides 60min", category = "WORKOUT", typeLabel = "VirtualRide",
        sport = Sport.CYCLING, start = LocalDateTime.parse("2026-12-03T18:00:00"), durationMinutes = 60,
        intensityFactor = 0.76, level = IntensityLevel.EASY, ftpWatts = 210, plannedWorkJoules = joules,
        distanceKm = null, trainingLoad = null, carbsPerHour = null, missing = emptySet(),
        blocksPowerFraction = fraction
    )

    private fun viewModel(workout: PlannedWorkout) = viewModels.track(
        newSessionViewModel(profiles, sessions, clock, savedState = SavedStateHandle(), intervalsWorkout = workout)
    )

    @Test
    fun `view model drops the blocks power with the planned work when duration or IF change (BUG-024)`() {
        listOf<(SessionForm) -> SessionForm>(
            { it.copy(durationHoursText = "1", durationMinutesText = "30") },
            { it.copy(intensityFactorText = "0,80") }
        ).forEach { change ->
            val vm = viewModel(ride(0.6933))
            awaitCondition { !vm.state.value.autoCalculating }
            assertEquals(145.6, vm.state.value.calculation!!.request.blocksAveragePowerWatts!!, 0.1)

            vm.editParameters()
            vm.edit(change)
            val form = vm.state.value.form!!
            assertNull(form.plannedWorkJoules)
            assertNull(form.blocksAveragePowerWatts)
            assertNull(form.plannedWorkBasis)
            // Retour à la valeur d'origine : le travail ne revient pas (comme `joules`, BUG-024).
            vm.edit { it.copy(durationHoursText = "1", durationMinutesText = "0", intensityFactorText = "0,76") }
            vm.calculate()
            val request = vm.state.value.calculation!!.request
            assertNull(request.plannedWorkJoules)
            assertNull(request.blocksAveragePowerWatts)
            assertTrue(AssumptionCode.DEFAULT_VARIABILITY_INDEX in vm.state.value.calculation!!.assumptions)
        }
    }

    @Test
    fun `a start change keeps the blocks power`() {
        val vm = viewModel(ride(0.6933))
        awaitCondition { !vm.state.value.autoCalculating }
        vm.editParameters()
        vm.edit { it.copy(startTimeText = "19:00") }
        vm.calculate()
        assertEquals(145.6, vm.state.value.calculation!!.request.blocksAveragePowerWatts!!, 0.1)
    }

    @Test
    fun `saved session keeps the blocks power, and its edit form gives back the same request`() {
        val vm = viewModel(ride(0.6933))
        awaitCondition { !vm.state.value.autoCalculating }
        vm.save()
        awaitCondition { vm.state.value.saveStatus == SaveStatus.SAVED }
        val saved = runBlocking { sessions.sessions().first() }.single()
        val stored = saved.storedRequest()
        assertEquals(145.6, stored.blocksAveragePowerWatts!!, 0.1)
        assertEquals(vm.state.value.calculation!!.request, stored)

        val edit = SessionEditing.formOf(saved, hasFtp = true, clock.instant(), clock.zone)
        assertEquals(stored, edit.toRequest(profile))
        // Édition : une nouvelle durée efface aussi la puissance des blocs dans la requête.
        assertNull(edit.copy(durationHoursText = "2").toRequest(profile)!!.blocksAveragePowerWatts)
    }

    @Test
    fun `inputs saved before 096 are read back unchanged, without blocks power`() {
        // `inputsJson` d'une version antérieure (pas de champ `blocksAveragePowerWatts`).
        val old = """{"sport":"CYCLING","intensityMode":"IF","durationMinutes":60.0,"ftpWatts":210.0,
            "intensityFactor":0.76,"plannedWorkJoules":540000.0,"formatVersion":1}"""
        val request = PersistenceJson.decodeFromString(SessionRequest.serializer(), old)
        assertNull(request.blocksAveragePowerWatts)
        assertEquals(540_000.0, request.plannedWorkJoules!!, 0.0)
        // Un aller-retour garde le nouveau champ.
        val withBlocks = request.copy(plannedWorkJoules = 524_160.0, blocksAveragePowerWatts = 145.6)
        val again = PersistenceJson.decodeFromString(
            SessionRequest.serializer(),
            PersistenceJson.encodeToString(SessionRequest.serializer(), withBlocks)
        )
        assertEquals(withBlocks, again)
    }

    @Test
    fun `joules present and blocks readable, saved session has no blocks power (CA4)`() {
        val vm = viewModel(ride(0.6933, joules = 540_000.0))
        awaitCondition { !vm.state.value.autoCalculating }
        val request = vm.state.value.calculation!!.request
        assertEquals(540_000.0, request.plannedWorkJoules!!, 0.0)
        assertNull(request.blocksAveragePowerWatts)
        assertEquals(WeatherSource.NONE, vm.state.value.form!!.weatherSource)
    }
}

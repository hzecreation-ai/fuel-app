package app.fuel.feature.session

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.IntensityMode
import app.fuel.data.repository.SessionRepository
import app.fuel.domain.SessionField
import app.fuel.engine.InputError
import app.fuel.engine.Sport
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import app.fuel.testing.newSessionViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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

/** Corrections après revue du ticket 010 : doublons (BUG-014), mort du processus (R4), profil suivi (R13). */
@RunWith(RobolectricTestRunner::class)
class NewSessionViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private val profiles = inMemoryProfileRepository()
    private val clock = Clock.fixed(Instant.parse("2026-11-25T08:07:00Z"), ZoneId.of("Europe/Paris"))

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

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) =
        viewModels.track(newSessionViewModel(profiles, sessions, clock, savedState = handle))

    /**
     * Attend la fin d'un enregistrement (Room écrit sur ses propres fils) ; avec [handle], attend aussi que la
     * séance enregistrée y soit écrite (BUG-036 : `persist()` suit la mise à jour de l'état, sur le fil de Room).
     */
    private fun NewSessionViewModel.awaitSaved(handle: SavedStateHandle? = null) =
        awaitCondition("séance enregistrée") {
            val persisted = handle == null || handle.get<String>("new_session_saved_record") != null
            !state.value.saving && state.value.savedRecord != null && persisted
        }

    private fun allSessions() = runBlocking { sessions.sessions().first() }

    @Test
    fun `saving the same session twice creates a single row, a change updates it (BUG-014)`() {
        val vm = viewModel()
        vm.edit { it.copy(durationHoursText = "1", durationMinutesText = "25", intensityFactorText = "0,70") }
        vm.calculate()
        assertEquals(SaveStatus.NEW, vm.state.value.saveStatus)
        vm.save()
        vm.awaitSaved()
        assertEquals(SaveStatus.SAVED, vm.state.value.saveStatus)

        // Retour, nouveau calcul identique : déjà enregistrée, aucune nouvelle ligne.
        vm.back()
        vm.calculate()
        assertEquals(SaveStatus.SAVED, vm.state.value.saveStatus)
        vm.save()
        assertEquals(1, allSessions().size)

        // Saisie modifiée : « Mettre à jour la séance » sur la même ligne.
        vm.back()
        vm.edit { it.copy(intensityFactorText = "0,80") }
        vm.calculate()
        assertEquals(SaveStatus.CHANGED, vm.state.value.saveStatus)
        val id = vm.state.value.savedRecord!!.id
        vm.save()
        awaitCondition("mise à jour enregistrée") { vm.state.value.saveStatus == SaveStatus.SAVED }
        val rows = allSessions()
        assertEquals(1, rows.size)
        assertEquals(id, rows.single().id)
        assertEquals(0.80, rows.single().intensityValue1!!, 0.0)
    }

    @Test
    fun `unsaved changes follow the form and the last save (BUG-029)`() {
        val vm = viewModel()
        assertFalse(vm.state.value.hasUnsavedChanges)
        vm.edit { it.copy(durationHoursText = "1", intensityFactorText = "0,70") }
        assertTrue(vm.state.value.hasUnsavedChanges)
        vm.calculate()
        vm.save()
        vm.awaitSaved()
        assertFalse(vm.state.value.hasUnsavedChanges)
        vm.back()
        vm.edit { it.copy(intensityFactorText = "0,80") }
        assertTrue(vm.state.value.hasUnsavedChanges)
    }

    @Test
    fun `unsaved changes are still flagged after process death (BUG-029)`() {
        val handle = SavedStateHandle()
        val first = viewModel(handle)
        first.edit { it.copy(durationHoursText = "1", intensityFactorText = "0,70") }

        // Nouveau processus : la saisie restaurée reste « non enregistrée » (référence sauvegardée elle aussi).
        val second = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
        val restored = viewModel(second)
        assertEquals("1", restored.state.value.form!!.durationHoursText)
        assertTrue(restored.state.value.hasUnsavedChanges)

        // Après enregistrement puis mort du processus : plus rien à confirmer.
        restored.calculate()
        restored.save()
        restored.awaitSaved(second)
        val again = viewModel(SavedStateHandle(second.keys().associateWith { second.get<Any>(it) }))
        assertFalse(again.state.value.hasUnsavedChanges)
    }

    @Test
    fun `form, step and saved session survive process death (R4)`() {
        val handle = SavedStateHandle()
        val first = viewModel(handle)
        first.edit { it.copy(durationHoursText = "2", intensityFactorText = "0,65") }
        first.calculate()
        first.showDetail()
        first.save()
        first.awaitSaved(handle)

        // Nouveau processus : nouveau ViewModel avec l'état sauvegardé par le système.
        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        val state = restored.state.value
        assertEquals("2", state.form!!.durationHoursText)
        assertEquals(SessionStep.DETAIL, state.step)
        assertNotNull(state.calculation)
        assertEquals(SaveStatus.SAVED, state.saveStatus)
    }

    @Test
    fun `profile changes are followed - FTP removed hides power modes (R13)`() {
        val vm = viewModel()
        assertEquals(IntensityMode.IF, vm.state.value.form!!.intensityMode)
        runTest { profiles.update { it.copy(ftpW = null) } }
        assertNull(vm.state.value.profile.ftpW)
        assertEquals(IntensityMode.LEVEL, vm.state.value.form!!.intensityMode)
    }

    @Test
    fun `a refused calculation designates the first field to fix (BUG-016)`() {
        val vm = viewModel()
        vm.edit { it.copy(startTimeText = "25:00", durationHoursText = "1", intensityFactorText = "0,7") }
        vm.calculate()
        assertEquals(SessionField.START_TIME, vm.state.value.firstErrorField)
        assertEquals(1, vm.state.value.errorFocusRequest)

        vm.edit { it.copy(startTimeText = "7h", intensityFactorText = "2", temperatureText = "60") }
        vm.calculate()
        assertEquals(
            listOf(InputError.INTENSITY_FACTOR_OUT_OF_RANGE, InputError.TEMPERATURE_OUT_OF_RANGE),
            vm.state.value.engineErrors
        )
        assertEquals(SessionField.INTENSITY_FACTOR, vm.state.value.firstErrorField)
        assertEquals(2, vm.state.value.errorFocusRequest)
    }
}

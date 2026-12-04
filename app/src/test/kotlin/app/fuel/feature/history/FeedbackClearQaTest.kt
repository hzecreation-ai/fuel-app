package app.fuel.feature.history

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.backup.BackupCheck
import app.fuel.data.backup.DataBackup
import app.fuel.data.backup.ImportResult
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.awaitCondition
import app.fuel.testing.inMemoryProfileRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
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
import org.robolectric.shadows.ShadowLooper

/**
 * QA ticket 104 : retrait d'une réponse du ressenti par le ViewModel, cas limites. Modification d'un ressenti dont on
 * retire toutes les réponses (rien n'est écrit, l'ancien reste), retrait puis mort du processus en création, retrait
 * en modification puis export et import sur un autre appareil, ancien confort digestif, affichage de la fiche (CA5).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FeedbackClearQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val viewModels = ViewModelTracker()
    private val now = Instant.parse("2026-11-29T14:00:00Z")
    private val clock = Clock.fixed(now, ZoneId.of("Europe/Paris"))
    private val dbs = mutableListOf<FuelDatabase>()
    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var profile: ProfileRepository

    private fun newDb() = FuelDatabase.createInMemory(ApplicationProvider.getApplicationContext()).also { dbs += it }

    @Before
    fun setUp() {
        db = newDb()
        sessions = SessionRepository(db.sessionDao(), clock = { now.toEpochMilli() })
        profile = inMemoryProfileRepository()
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        dbs.forEach { it.close() }
    }

    private fun createDone(): Long = runBlocking {
        val start = now.toEpochMilli() - 2 * 24 * 3_600_000L
        sessions.create(
            LiveFixtures.session(id = 0, status = SessionStatus.DONE, startedAt = start).copy(
                plannedStartAt = start,
                endedAt = start + 2 * 3_600_000L
            ),
            intakes = emptyList()
        )
    }

    private fun feedbackVm(id: Long, savedState: SavedStateHandle = SavedStateHandle()): FeedbackViewModel =
        viewModels.track(FeedbackViewModel(id, sessions, profile, savedState, clock)).also { vm ->
            viewModels.launchInBackground { vm.state.collect {} }
        }

    /** CA2 en modification : retirer la seule réponse enregistrée ne supprime ni n'écrase le ressenti. */
    @Test
    fun `clearing every answer of a saved feedback saves nothing and keeps the saved one`() {
        val id = createDone()
        val saved = FeedbackEntity(id, effort = 3, createdAt = 42)
        runBlocking { sessions.saveFeedback(saved) }
        val vm = feedbackVm(id)
        awaitCondition("pré-rempli") { vm.state.value.form.effort == 3 }

        vm.select(FeedbackScale.EFFORT, 3)
        awaitCondition("retiré") { vm.state.value.form == FeedbackForm() }
        assertFalse(vm.state.value.form.canSave)
        assertTrue("saisie différente de l'enregistré : sortie confirmée", vm.state.value.hasUnsavedChanges)

        var left = false
        vm.save { left = true }
        ShadowLooper.idleMainLooper()
        assertFalse("bouton inactif : rien ne se passe", left)
        assertEquals(saved, runBlocking { sessions.getDetails(id)!!.feedback })
    }

    /** « Séance terminée » : choisir puis retirer revient à « rien saisi » (sortie sans confirmation). */
    @Test
    fun `after session, choosing then clearing leaves no unsaved change`() {
        val id = createDone()
        val vm = feedbackVm(id)
        awaitCondition("chargé") { vm.state.value.record != null }
        vm.select(FeedbackScale.FORM, 5)
        awaitCondition("choisi") { vm.state.value.hasUnsavedChanges }
        vm.select(FeedbackScale.FORM, 5)
        awaitCondition("retiré") { !vm.state.value.hasUnsavedChanges }
        assertEquals(FeedbackForm(), vm.state.value.form)
    }

    /** Création : retrait puis mort du processus ⇒ formulaire restauré vide, puis la même réponse se choisit. */
    @Test
    fun `a clear before process death is restored and the answer can be chosen again`() {
        val id = createDone()
        val savedState = SavedStateHandle()
        val vm = feedbackVm(id, savedState)
        awaitCondition("chargé") { vm.state.value.record != null }
        vm.select(FeedbackScale.DIGESTION, 1)
        vm.select(FeedbackScale.EFFORT, 2)
        vm.select(FeedbackScale.DIGESTION, 1)
        awaitCondition("digestion retirée") { vm.state.value.form == FeedbackForm(effort = 2) }

        val restored = feedbackVm(id, savedState)
        ShadowLooper.idleMainLooper()
        assertEquals(FeedbackForm(effort = 2), restored.state.value.form)
        restored.select(FeedbackScale.DIGESTION, 1)
        awaitCondition("choisie de nouveau") { restored.state.value.form.digestion == 1 }
        restored.select(FeedbackScale.EFFORT, 2)
        awaitCondition("effort retiré") { restored.state.value.form == FeedbackForm(digestion = 1) }
    }

    /** Ancien ressenti (avant 034) : retirer la forme laisse l'ancien confort seul, qui ne suffit pas à enregistrer. */
    @Test
    fun `a legacy feedback emptied of its answers keeps the legacy comfort but cannot be saved`() {
        val id = createDone()
        val legacy = FeedbackEntity(id, form = 4, digestiveComfortLegacy = 2, createdAt = 7)
        runBlocking { sessions.saveFeedback(legacy) }
        val vm = feedbackVm(id)
        awaitCondition("pré-rempli") { vm.state.value.form.form == 4 }
        vm.select(FeedbackScale.FORM, 4)
        awaitCondition("retiré") { vm.state.value.form.form == null }
        assertEquals(FeedbackForm(legacyDigestiveComfort = 2), vm.state.value.form)
        assertFalse(vm.state.value.form.canSave)
        // Une digestion choisie puis retirée ne fait pas perdre l'ancien confort.
        vm.select(FeedbackScale.DIGESTION, 3)
        vm.select(FeedbackScale.DIGESTION, 3)
        vm.select(FeedbackScale.EFFORT, 5)
        awaitCondition("effort") { vm.state.value.form.effort == 5 }
        var saved = false
        vm.save { saved = true }
        awaitCondition("enregistré") { saved }
        assertEquals(
            FeedbackEntity(id, effort = 5, digestiveComfortLegacy = 2, createdAt = 7),
            runBlocking { sessions.getDetails(id)!!.feedback }
        )
    }

    /** Retrait en modification, enregistrement, export puis import ailleurs : question absente du fichier, jamais 0. */
    @Test
    fun `a partially cleared feedback survives export and import`() {
        val id = createDone()
        runBlocking {
            sessions.saveFeedback(
                FeedbackEntity(id, effort = 4, form = 2, digestion = 3, symptoms = setOf(Symptom.CRAMPS), createdAt = 9)
            )
        }
        val vm = feedbackVm(id)
        awaitCondition("pré-rempli") { vm.state.value.form.digestion == 3 }
        vm.select(FeedbackScale.DIGESTION, 3)
        vm.select(FeedbackScale.FORM, 2)
        awaitCondition("retirés") { vm.state.value.form.form == null && vm.state.value.form.digestion == null }
        var saved = false
        vm.save { saved = true }
        awaitCondition("enregistré") { saved }
        val expected = FeedbackEntity(id, effort = 4, symptoms = setOf(Symptom.CRAMPS), createdAt = 9)
        assertEquals(expected, runBlocking { sessions.getDetails(id)!!.feedback })

        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun backupOf(database: FuelDatabase) = DataBackup(
            database.backupDao(),
            inMemoryProfileRepository(),
            MemorySecretStore(),
            { BuiltInProducts.all(context) }
        ) { now.toEpochMilli() }
        val exported = runBlocking { backupOf(db).export() }
        val feedbackJson = Json.parseToJsonElement(exported).jsonObject["sessions"]!!.jsonArray
            .map { it.jsonObject }
            .single { (it["id"] as JsonPrimitive).content == id.toString() }["feedback"] as JsonObject
        listOf("form", "digestion").forEach { key ->
            val value = feedbackJson[key]
            assertTrue("$key absent ou nul, jamais 0 : $value", value == null || value.toString() == "null")
        }

        val other = newDb()
        val check = backupOf(other).check(exported)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
        assertTrue(
            runBlocking {
                backupOf(other).restore((check as BackupCheck.Valid).backup)
            } is ImportResult.Imported
        )
        val imported = runBlocking { other.backupDao().readAll().feedbacks }.single()
        assertEquals(expected, imported)
        // CA5 : la fiche montre « — » pour les questions retirées (Aucun symptôme n'est pas concerné : crampes cochées).
        assertEquals(
            listOf(
                FeelingDisplay.Level(FeedbackScale.EFFORT, 4),
                FeelingDisplay.NotRated(FeedbackScale.FORM),
                FeelingDisplay.NotRated(FeedbackScale.DIGESTION)
            ),
            FeelingDisplay.of(imported)
        )
        assertNull(imported.digestion)
    }
}

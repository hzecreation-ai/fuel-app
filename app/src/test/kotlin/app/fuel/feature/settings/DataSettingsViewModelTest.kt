package app.fuel.feature.settings

import android.app.Application
import android.net.Uri
import app.fuel.data.backup.BACKUP_FORMAT_VERSION
import app.fuel.data.backup.BackupCheck
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.BackupSummary
import app.fuel.data.backup.DataBackup
import app.fuel.data.backup.ImportResult
import app.fuel.data.backup.ParsedBackup
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Réglages › Mes données (ticket 017) : export, import confirmé, refus clairs, double confirmation de suppression. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataSettingsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val viewModels = ViewModelTracker()
    private lateinit var db: FuelDatabase
    private lateinit var backup: DataBackup
    private val target: Uri = Uri.parse("content://docs/export.json")
    private val source: Uri = Uri.parse("content://docs/import.json")

    /** Vrai format (`DataBackup`), opérations d'écriture enregistrées. */
    private inner class FakeManagement : DataManagement {
        val imported = mutableListOf<ParsedBackup>()
        var wipes = 0
        var sessionInProgress = false
        var checkFails = false

        override suspend fun export(): String = backup.export()

        override fun check(text: String): BackupCheck {
            if (checkFails) error("erreur inattendue")
            return backup.check(text)
        }

        override suspend fun import(backup: ParsedBackup): ImportResult {
            if (sessionInProgress) return ImportResult.Failed(BackupError.SESSION_IN_PROGRESS)
            imported += backup
            return ImportResult.Imported(backup.summary)
        }

        override suspend fun wipeAll() {
            wipes++
        }
    }

    private class FakeFiles : DocumentFiles {
        val documents = mutableMapOf<Uri, String>()
        var failWrite = false
        var failRead = false

        override suspend fun write(uri: Uri, text: String) {
            if (failWrite) throw IOException("plein")
            documents[uri] = text
        }

        override suspend fun read(uri: Uri, maxBytes: Int): String? {
            if (failRead) throw IOException("illisible")
            return documents[uri]?.takeIf { it.length <= maxBytes }
        }
    }

    private val management = FakeManagement()
    private val files = FakeFiles()
    private val viewModel by lazy {
        viewModels.track(
            DataSettingsViewModel(
                management,
                files,
                clock = { 1_795_957_200_000L }, // 29/11/2026 13:00 UTC
                zone = { ZoneId.of("Europe/Paris") }
            )
        )
    }

    @Before
    fun setUp() {
        db = FuelDatabase.createInMemory(context)
        val profiles = inMemoryProfileRepository()
        runBlocking { profiles.update { UserProfile(mainSport = Sport.CYCLING, ftpW = 210) } }
        backup = DataBackup(db.backupDao(), profiles, MemorySecretStore(), { BuiltInProducts.all(context) }) {
            1_795_957_200_000L
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        db.close()
    }

    private fun exported(): String = runBlocking { backup.export() }

    /** Attend la fin de l'opération lancée (lecture Room sur ses propres fils). */
    private fun settle() {
        val deadline = System.currentTimeMillis() + 5_000
        while (viewModel.ui.value.busy != null) {
            check(System.currentTimeMillis() < deadline) { "opération toujours en cours" }
            Thread.sleep(2)
        }
    }

    @Test
    fun `the suggested file name carries the date`() {
        assertEquals("fuel-export-20261129.json", viewModel.exportFileName())
    }

    @Test
    fun `export writes the file to the chosen document`() {
        viewModel.onExportTarget(target)
        settle()
        assertEquals(exported(), files.documents[target])
        assertEquals(DataMessage.Exported, viewModel.ui.value.message)
        assertNull(viewModel.ui.value.busy)
    }

    @Test
    fun `cancelled picker does nothing, failed write is reported`() {
        viewModel.onExportTarget(null)
        settle()
        assertTrue(files.documents.isEmpty())
        assertNull(viewModel.ui.value.message)
        files.failWrite = true
        viewModel.onExportTarget(target)
        settle()
        assertEquals(DataMessage.ExportFailed, viewModel.ui.value.message)
    }

    @Test
    fun `a valid file is only imported after confirmation`() {
        files.documents[source] = exported()
        viewModel.onImportSource(source)
        settle()
        val summary = viewModel.ui.value.pendingImport
        assertEquals(BackupSummary(1_795_957_200_000L, 0, 0, 0), summary)
        assertTrue(management.imported.isEmpty())

        viewModel.confirmImport()
        settle()

        assertEquals(1, management.imported.size)
        assertNull(viewModel.ui.value.pendingImport)
        assertEquals(DataMessage.Imported(summary!!), viewModel.ui.value.message)
    }

    @Test
    fun `cancelling the confirmation imports nothing`() {
        files.documents[source] = exported()
        viewModel.onImportSource(source)
        settle()
        viewModel.cancelImport()
        viewModel.confirmImport()
        settle()
        assertTrue(management.imported.isEmpty())
        assertNull(viewModel.ui.value.pendingImport)
    }

    @Test
    fun `invalid, future, too large or unreadable files are refused with a clear reason`() {
        fun refusal(text: String?): DataMessage? {
            if (text == null) files.documents.remove(source) else files.documents[source] = text
            viewModel.onImportSource(source)
            settle()
            return viewModel.ui.value.message
        }
        assertEquals(DataMessage.ImportRefused(BackupError.INVALID), refusal("{\"hello\": 1}"))
        val future = exported().replace("\"formatVersion\": $BACKUP_FORMAT_VERSION", "\"formatVersion\": 42")
        assertEquals(DataMessage.ImportRefused(BackupError.FUTURE_VERSION), refusal(future))
        assertEquals(DataMessage.ImportRefused(BackupError.TOO_LARGE), refusal(null))
        files.failRead = true
        assertEquals(DataMessage.ImportRefused(BackupError.IO), refusal("{}"))
        assertNull(viewModel.ui.value.pendingImport)
        assertTrue(management.imported.isEmpty())
    }

    @Test
    fun `an unexpected error while checking the file is reported as an invalid file (review minor 4)`() {
        management.checkFails = true
        files.documents[source] = exported()
        viewModel.onImportSource(source)
        settle()
        assertEquals(DataMessage.ImportRefused(BackupError.INVALID), viewModel.ui.value.message)
        assertNull(viewModel.ui.value.pendingImport)
    }

    @Test
    fun `import during a running session is refused`() {
        management.sessionInProgress = true
        files.documents[source] = exported()
        viewModel.onImportSource(source)
        settle()
        viewModel.confirmImport()
        settle()
        assertEquals(DataMessage.ImportRefused(BackupError.SESSION_IN_PROGRESS), viewModel.ui.value.message)
    }

    @Test
    fun `delete all needs two confirmations (ENF-4)`() {
        viewModel.confirmWipe()
        settle()
        assertEquals(0, management.wipes)
        viewModel.requestWipe()
        assertEquals(WipeStep.FIRST, viewModel.ui.value.wipeStep)
        viewModel.confirmWipe()
        settle()
        assertEquals(0, management.wipes)
        viewModel.continueWipe()
        assertEquals(WipeStep.FINAL, viewModel.ui.value.wipeStep)
        viewModel.confirmWipe()
        settle()
        assertEquals(1, management.wipes)
        assertEquals(WipeStep.NONE, viewModel.ui.value.wipeStep)
    }

    @Test
    fun `cancelling at either step deletes nothing`() {
        viewModel.requestWipe()
        viewModel.cancelWipe()
        viewModel.continueWipe()
        assertEquals(WipeStep.NONE, viewModel.ui.value.wipeStep)
        viewModel.requestWipe()
        viewModel.continueWipe()
        viewModel.cancelWipe()
        viewModel.confirmWipe()
        settle()
        assertEquals(0, management.wipes)
    }
}

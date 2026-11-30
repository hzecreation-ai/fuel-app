package app.fuel.feature.settings

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.net.Uri
import app.fuel.data.backup.BACKUP_MAX_BYTES
import app.fuel.data.backup.BackupError
import app.fuel.data.backup.DataBackup
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Sport
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.feature.onboarding.AppGate
import app.fuel.reminders.LiveSessionController
import app.fuel.reminders.StartResult
import app.fuel.testing.LiveFixtures
import app.fuel.testing.MainDispatcherRule
import app.fuel.testing.MemorySecretStore
import app.fuel.testing.ViewModelTracker
import app.fuel.testing.inMemoryProfileRepository
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * QA du ticket 017 de bout en bout : vrai ViewModel, vrai `AppDataManagement`, vrai contrôleur de rappels (effets
 * Android réels : notifications Robolectric), vrais fichiers lus par `ContentResolverFiles` (`file://`).
 * Règle BUG-036 : `viewModels.stopAll()` avant `db.close()`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataSettingsQaTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val viewModels = ViewModelTracker()
    private var now = 1_795_957_200_000L
    private var elapsed = 5_000_000L

    private lateinit var db: FuelDatabase
    private lateinit var sessions: SessionRepository
    private lateinit var products: ProductRepository
    private val profiles = inMemoryProfileRepository()
    private val secrets = MemorySecretStore()
    private lateinit var controller: LiveSessionController
    private lateinit var backup: DataBackup
    private lateinit var viewModel: DataSettingsViewModel

    @Before
    fun setUp() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        db = FuelDatabase.createInMemory(context)
        sessions = SessionRepository(db.sessionDao()) { now }
        products = ProductRepository(db.productDao()) { now }
        // Effets Android réels (notifications, service) : seul le marqueur d'appareil est celui par défaut.
        controller = LiveSessionController(context, sessions, profiles, clock = { now }, elapsedClock = { elapsed })
        backup = DataBackup(db.backupDao(), profiles, secrets, { BuiltInProducts.all(context) }) { now }
        val management = AppDataManagement(backup, controller) {}
        viewModel = viewModels.track(DataSettingsViewModel(management, ContentResolverFiles(context.contentResolver)))
        runBlocking {
            profiles.update {
                UserProfile(mainSport = Sport.CYCLING, disclaimerAcceptedVersion = 1, ftpW = 250, weightKg = 72.0)
            }
            IntervalsAccountRepository(secrets).save(IntervalsCredentials("i555", "QA-KEY-abcdef123456"))
            products.add(ProductEntity(name = "Gel QA", type = ProductType.GEL, carbsG = 22.0))
            sessions.create(LiveFixtures.plannedEntity().copy(status = SessionStatus.DONE, startedAt = 1, endedAt = 2))
        }
    }

    @After
    fun tearDown() {
        viewModels.stopAll()
        runBlocking { controller.stopAllAndRun { } }
        db.close()
    }

    private fun settle() {
        val deadline = System.currentTimeMillis() + 10_000
        while (viewModel.ui.value.busy != null) {
            check(System.currentTimeMillis() < deadline) { "opération toujours en cours" }
            Thread.sleep(2)
        }
    }

    private fun content(): DatabaseContent = runBlocking { db.backupDao().readAll() }

    private fun fileUri(bytes: ByteArray): Uri = Uri.fromFile(tmp.newFile().apply { writeBytes(bytes) })

    private fun exported(): String = runBlocking { backup.export() }

    /** Choisit [uri] à l'import : renvoie le message affiché ; vérifie que base, profil et coffre n'ont pas bougé. */
    private fun refusedUnchanged(uri: Uri): DataMessage? {
        val before = content()
        val profile = runBlocking { profiles.current() }
        val vault = secrets.values.value
        viewModel.onImportSource(uri)
        settle()
        assertNull(viewModel.ui.value.pendingImport)
        viewModel.confirmImport() // sans fichier en attente : sans effet
        settle()
        assertEquals(before, content())
        assertEquals(profile, runBlocking { profiles.current() })
        assertEquals(vault, secrets.values.value)
        return viewModel.ui.value.message
    }

    @Test
    fun `a real file export then import through the view model is the identity`() {
        val target = Uri.fromFile(tmp.newFile("fuel-export.json"))
        viewModel.onExportTarget(target)
        settle()
        assertEquals(DataMessage.Exported, viewModel.ui.value.message)
        val before = content()
        val text = File(target.path!!).readText()
        assertTrue(text.contains("Gel QA"))
        assertTrue(!text.contains("QA-KEY-abcdef123456") && !text.contains("i555"))
        // Ré-export sur un document plus long : tronqué (« wt »), pas de reste de l'ancien contenu.
        File(target.path!!).writeText(text + " ".repeat(10_000) + "RESTE")
        viewModel.onExportTarget(target)
        settle()
        assertTrue(!File(target.path!!).readText().contains("RESTE"))

        runBlocking { products.add(ProductEntity(name = "Ajout local", type = ProductType.BAR, carbsG = 30.0)) }
        viewModel.onImportSource(target)
        settle()
        assertNotNull(viewModel.ui.value.pendingImport)
        viewModel.confirmImport()
        settle()
        assertTrue(viewModel.ui.value.message is DataMessage.Imported)
        assertEquals(before, content())
    }

    @Test
    fun `corrupted real files are refused with a clear reason and change nothing`() {
        val text = exported()
        val cases = listOf(
            text.take(text.length / 3).toByteArray() to BackupError.INVALID,
            "pas du json".toByteArray() to BackupError.INVALID,
            byteArrayOf() to BackupError.INVALID,
            byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x7F) to BackupError.INVALID, // une archive zip
            text.replace("\"formatVersion\": 1", "\"formatVersion\": 7").toByteArray() to BackupError.FUTURE_VERSION
        )
        for ((bytes, error) in cases) {
            assertEquals(DataMessage.ImportRefused(error), refusedUnchanged(fileUri(bytes)))
        }
    }

    @Test
    fun `a file over 20 MB is refused as too large, nothing changes`() {
        val big = ByteArray(BACKUP_MAX_BYTES + 1) { ' '.code.toByte() }
        assertEquals(DataMessage.ImportRefused(BackupError.TOO_LARGE), refusedUnchanged(fileUri(big)))
        val missing = Uri.fromFile(File(tmp.root, "absent.json"))
        assertEquals(DataMessage.ImportRefused(BackupError.IO), refusedUnchanged(missing))
    }

    @Test
    fun `a valid file of exactly 20 MB is accepted`() {
        val text = exported()
        val padded = text.replaceFirst("{", "{\"pad\": \"\",") // garde un JSON valide
        val bytes = padded.toByteArray()
        val full = bytes.copyOf(BACKUP_MAX_BYTES).also { it.fill(' '.code.toByte(), bytes.size, BACKUP_MAX_BYTES) }
        viewModel.onImportSource(fileUri(full))
        settle()
        assertNotNull(viewModel.ui.value.message?.toString(), viewModel.ui.value.pendingImport)
    }

    /** BUG-041 : le BOM UTF-8 annoncé n'est pas retiré (constante vide) : un fichier valide avec BOM est refusé. */
    @Ignore("BUG-041")
    @Test
    fun `a valid file starting with a UTF-8 BOM is accepted`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        viewModel.onImportSource(fileUri(bom + exported().toByteArray()))
        settle()
        assertNotNull(viewModel.ui.value.pendingImport)
    }

    @Test
    fun `BUG-041 reproduction - a valid file with a UTF-8 BOM is refused as invalid`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertEquals(
            DataMessage.ImportRefused(BackupError.INVALID),
            refusedUnchanged(fileUri(bom + exported().toByteArray()))
        )
    }

    private fun startSession(): Long = runBlocking {
        val id = sessions.create(LiveFixtures.plannedEntity(), intakes = LiveFixtures.plannedIntakes(4))
        assertEquals(StartResult.Started, controller.start(id))
        id
    }

    @Test
    fun `import is refused end to end while a session runs, alarms keep running`() {
        val file = fileUri(exported().toByteArray())
        val id = startSession()
        val alarms = shadowOf(alarmManager).scheduledAlarms.size
        assertTrue(alarms > 0)
        val before = content()
        viewModel.onImportSource(file)
        settle()
        assertNotNull(viewModel.ui.value.pendingImport)
        viewModel.confirmImport()
        settle()
        assertEquals(DataMessage.ImportRefused(BackupError.SESSION_IN_PROGRESS), viewModel.ui.value.message)
        assertEquals(before, content())
        assertEquals(SessionStatus.RUNNING, runBlocking { sessions.get(id) }!!.status)
        assertEquals(alarms, shadowOf(alarmManager).scheduledAlarms.size)
    }

    @Test
    fun `an exported running session comes back interrupted, without any alarm`() {
        val id = startSession()
        val file = fileUri(exported().toByteArray())
        runBlocking { controller.stopAllAndRun { } } // la séance n'est plus active sur ce téléphone
        runBlocking { sessions.update(sessions.get(id)!!.copy(status = SessionStatus.DONE)) }
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        viewModel.onImportSource(file)
        settle()
        viewModel.confirmImport()
        settle()
        assertTrue(viewModel.ui.value.message.toString(), viewModel.ui.value.message is DataMessage.Imported)
        assertEquals(SessionStatus.ABANDONED, runBlocking { sessions.get(id) }!!.status)
        assertNull(runBlocking { sessions.activeSession() })
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        assertNull(controller.live.value)
    }

    @Test
    fun `delete all through the two confirmations clears everything and returns to onboarding`() {
        val id = startSession()
        // Une prise échue : notification « Prise » réellement affichée.
        now += 21 * 60_000L
        elapsed += 21 * 60_000L
        val key = controller.live.value!!.reminders.first().key
        runBlocking { controller.onAlarm(id, key) }
        assertTrue("notification attendue", shadowOf(notifications).allNotifications.isNotEmpty())
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isNotEmpty())

        // Annulation à la première étape, puis à la seconde : rien n'est effacé.
        viewModel.requestWipe()
        viewModel.cancelWipe()
        viewModel.requestWipe()
        viewModel.continueWipe()
        viewModel.cancelWipe()
        viewModel.confirmWipe()
        settle()
        assertNotNull(runBlocking { sessions.get(id) })
        assertEquals(AppGate.READY, AppGate.of(runBlocking { profiles.current() }))

        viewModel.requestWipe()
        viewModel.continueWipe()
        viewModel.confirmWipe()
        settle()
        assertNull(viewModel.ui.value.message)

        val c = content()
        assertTrue(c.sessions.isEmpty() && c.templates.isEmpty() && c.intakes.isEmpty() && c.feedbacks.isEmpty())
        assertEquals(
            BuiltInProducts.all(context).map {
                it.builtInKey
            }.toSet(),
            c.products.map { it.builtInKey }.toSet()
        )
        assertEquals(UserProfile(), runBlocking { profiles.current() })
        assertEquals(AppGate.ONBOARDING, AppGate.of(runBlocking { profiles.current() }))
        assertTrue(secrets.values.value.isEmpty())
        assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())
        assertTrue(shadowOf(notifications).allNotifications.isEmpty())
        assertNull(controller.live.value)
        assertNull(runBlocking { sessions.activeSession() })
    }
}

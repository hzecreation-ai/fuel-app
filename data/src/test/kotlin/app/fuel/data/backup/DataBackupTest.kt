package app.fuel.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionOrigin
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.data.model.UserProfile
import app.fuel.data.model.WeatherSource
import app.fuel.data.repository.PlanTemplateRepository
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.data.secrets.IntervalsAccountRepository
import app.fuel.data.secrets.IntervalsCredentials
import app.fuel.data.secrets.SecretStore
import app.fuel.engine.IntensityLevel
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 017 sur de vraies bases Room en mémoire : aller-retour export → import sur un autre « appareil » = identité
 * (HIS-5 CA2), remplacement complet, import transactionnel, aucun secret exporté, suppression totale (ENF-4).
 */
@RunWith(RobolectricTestRunner::class)
class DataBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = 1_764_000_000_000L

    /** DataStore en mémoire (le stockage fichier du DataStore est testé ailleurs). */
    private class MemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(state.value).also { state.value = it } }
    }

    /** Coffre en mémoire (le chiffrement réel est testé par `SecretStoreTest`). */
    private class MemorySecretStore : SecretStore {
        val values = MutableStateFlow<Map<String, String>>(emptyMap())
        override val names: Flow<Set<String>> = values.map { it.keys }
        override val wasReset = false

        override suspend fun get(name: String) = values.value[name]

        override suspend fun put(name: String, value: String) {
            values.value += name to value
        }

        override suspend fun remove(name: String) {
            values.value -= name
        }

        override suspend fun clear() {
            values.value = emptyMap()
        }
    }

    /** Un téléphone : base, profil, coffre. */
    private inner class Device {
        val db: FuelDatabase = FuelDatabase.createInMemory(context)
        val profiles = ProfileRepository(MemoryDataStore())
        val secrets = MemorySecretStore()
        val backup = DataBackup(db.backupDao(), profiles, secrets, { BuiltInProducts.all(context) }, clock = { now })
        val products = ProductRepository(db.productDao()) { now }
        val templates = PlanTemplateRepository(db.planTemplateDao()) { now }
        val sessions = SessionRepository(db.sessionDao()) { now }

        fun content(): DatabaseContent = runBlocking { db.backupDao().readAll() }
    }

    private val devices = mutableListOf<Device>()

    private fun device() = Device().also { devices += it }

    @After
    fun tearDown() = devices.forEach { it.db.close() }

    private val secretKey = "SECRET-KEY-0123456789abcdef"

    /** Données variées : produits (icône, accent, supprimé), modèle, séances terminée, prévue, interrompue… */
    private fun Device.fill() = runBlocking {
        profiles.update {
            UserProfile(
                mainSport = Sport.CYCLING,
                sports = setOf(Sport.CYCLING, Sport.RUNNING),
                ftpW = 210,
                weightKg = 68.5,
                sweatProfile = SweatProfile.HEAVY,
                reminderIntervalMin = 25,
                disclaimerAcceptedVersion = 1,
                intervalsAthleteId = "i424242",
                hydrationRhythmMin = 15,
                sipRemindersEnabled = true
            )
        }
        IntervalsAccountRepository(secrets).save(IntervalsCredentials("i424242", secretKey))
        val gel = products.add(
            ProductEntity(
                name = "Gel « maison » été",
                type = ProductType.GEL,
                carbsG = 25.0,
                sodiumMg = 50.0,
                caffeineMg = 75.0,
                fructoseRatio = 0.8,
                isFavorite = true,
                icon = ProductIcon.FLASK,
                accent = ProductAccent.TEAL
            )
        )
        val drink = products.add(
            ProductEntity(name = "Boisson 500", type = ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)
        )
        val old = products.add(ProductEntity(name = "Barre ancienne", type = ProductType.BAR, carbsG = 30.0))
        templates.save("Sortie longue 3 h", Sport.CYCLING, 180, mapOf(gel to 3.0, old to 0.5))
        products.delete(old)
        val gelEntity = products.get(gel)!!
        val drinkEntity = products.get(drink)!!
        val done = sessions.create(
            TestData.session().copy(
                status = SessionStatus.DONE,
                startedAt = 1_000_000L,
                endedAt = 9_000_000L,
                pausedTotalMs = 120_000L,
                origin = SessionOrigin.INTERVALS,
                originExternalId = "evt-77",
                originName = "Endurance Z2",
                tempC = 27.5,
                humidityPct = 60.0,
                weatherSource = WeatherSource.AUTO,
                inputsJson = """{"sport":"CYCLING","durationMin":180,"ifValue":0.7,"ftp":210}""",
                paramsJson = """{"engineVersion":1,"softCapGph":120.0,"table":[[0.5,0.3],[0.7,0.45]]}""",
                calcDetailsJson = """[{"label":"kJ/h","value":529.2},{"label":"facteur","value":0.265}]""",
                intakeIntervalMin = 20,
                hydrationRhythmMin = 15,
                sipRemindersEnabled = true
            ),
            items = listOf(
                PlannedItem(gel, ProductSnapshot.of(gelEntity), 3.0),
                PlannedItem(drink, ProductSnapshot.of(drinkEntity), 1.0)
            ),
            intakes = listOf(
                PlannedIntake(0, TestData.intake(1200, 25.0, status = IntakeStatus.TAKEN).copy(actedAt = 2_000_000L)),
                PlannedIntake(0, TestData.intake(2400, 25.0, status = IntakeStatus.SKIPPED)),
                PlannedIntake(1, TestData.intake(3600, 40.0, 500.0, 300.0, IntakeStatus.MISSED)),
                PlannedIntake(null, TestData.intake(4000, 10.0, status = IntakeStatus.TAKEN))
            )
        )
        sessions.saveFeedback(
            FeedbackEntity(done, 4, 2, 3, null, setOf(Symptom.CRAMPS, Symptom.NAUSEA), "Trop chaud", 9_500_000L)
        )
        sessions.create(
            TestData.session(Sport.TRAIL, plannedStartAt = now + 86_400_000L).copy(
                status = SessionStatus.PLANNED,
                intensityMode = IntensityMode.LEVEL,
                intensityValue1 = null,
                intensityLevel = IntensityLevel.TEMPO,
                distanceKm = 21.1,
                elevationGainM = 900.0
            ),
            items = listOf(PlannedItem(gel, ProductSnapshot.of(gelEntity), 2.0)),
            intakes = listOf(PlannedIntake(0, TestData.intake(1800, 25.0)))
        )
        sessions.create(
            TestData.session(Sport.RUNNING).copy(status = SessionStatus.ABANDONED, startedAt = 3_000L, endedAt = 9_000L)
        )
    }

    @Test
    fun `export then import on another device restores the same data (HIS-5 CA2)`() {
        val phone = device().apply { fill() }
        val text = runBlocking { phone.backup.export() }

        val other = device()
        val check = other.backup.check(text)
        assertTrue(check is BackupCheck.Valid)
        val result = runBlocking { other.backup.restore((check as BackupCheck.Valid).backup) }
        assertTrue(result is ImportResult.Imported)

        // Toutes les tables, identifiants compris (génériques et produit supprimé inclus).
        assertEquals(phone.content(), other.content())
        val expectedProfile = runBlocking { phone.profiles.current() }
            .copy(disclaimerAcceptedVersion = null, intervalsAthleteId = null)
        assertEquals(expectedProfile, runBlocking { other.profiles.current() })
        // Un nouvel export du second appareil est identique au premier (même horloge).
        assertEquals(text, runBlocking { other.backup.export() })
    }

    /** Ticket 106 CA5 : ressenti supprimé puis export → import : la séance revient, sans ressenti. */
    @Test
    fun `a deleted feedback stays deleted after export then import`() {
        val phone = device().apply { fill() }
        val done = phone.content().feedbacks.single().sessionId
        runBlocking { phone.sessions.deleteFeedback(done) }
        val text = runBlocking { phone.backup.export() }

        val other = device()
        runBlocking { other.backup.restore((other.backup.check(text) as BackupCheck.Valid).backup) }

        assertEquals(phone.content(), other.content())
        assertTrue(other.content().feedbacks.isEmpty())
        val details = runBlocking { other.sessions.getDetails(done) }
        assertEquals(done, details!!.session.id)
        assertNull(details.feedback)
    }

    @Test
    fun `the exported file never contains the Intervals key nor the athlete id`() {
        val phone = device().apply { fill() }
        val text = runBlocking { phone.backup.export() }
        assertFalse(text.contains(secretKey))
        assertFalse(text.contains("i424242"))
        assertFalse(text.contains("apiKey", ignoreCase = true))
        // L'import ne touche pas au coffre de l'appareil qui importe.
        val other = device()
        runBlocking { other.secrets.put("intervals_api_key", "OTHER-KEY-123456") }
        runBlocking { other.backup.restore((other.backup.check(text) as BackupCheck.Valid).backup) }
        assertEquals(mapOf("intervals_api_key" to "OTHER-KEY-123456"), other.secrets.values.value)
    }

    @Test
    fun `import replaces local data instead of merging, and keeps the local disclaimer acceptance`() {
        val phone = device().apply { fill() }
        val text = runBlocking { phone.backup.export() }
        val other = device()
        runBlocking {
            other.profiles.update { UserProfile(mainSport = Sport.TRAIL, disclaimerAcceptedVersion = 3) }
            other.products.add(ProductEntity(name = "Local", type = ProductType.BAR, carbsG = 10.0))
            other.sessions.create(TestData.session(Sport.TRAIL).copy(status = SessionStatus.DONE))
            other.backup.restore((other.backup.check(text) as BackupCheck.Valid).backup)
        }
        val content = other.content()
        assertTrue(content.products.none { it.name == "Local" })
        assertEquals(phone.content().sessions, content.sessions)
        val profile = runBlocking { other.profiles.current() }
        assertEquals(Sport.CYCLING, profile.mainSport)
        assertEquals(3, profile.disclaimerAcceptedVersion)
    }

    @Test
    fun `a failing import changes nothing (transaction)`() {
        val phone = device().apply { fill() }
        val before = phone.content()
        val profileBefore = runBlocking { phone.profiles.current() }
        // Contenu passé outre la vérification : deux génériques de même clé violent l'index unique en base.
        val generic = before.products.first { it.isBuiltIn }
        val broken = ParsedBackup(
            BackupProfile(mainSport = Sport.RUNNING),
            DatabaseContent(products = listOf(generic.copy(id = 500), generic.copy(id = 501))),
            BackupSummary(0, 0, 0, 0)
        )
        val result = runBlocking { phone.backup.restore(broken) }
        assertEquals(ImportResult.Failed(BackupError.INVALID), result)
        assertEquals(before, phone.content())
        assertEquals(profileBefore, runBlocking { phone.profiles.current() })
    }

    @Test
    fun `an invalid or future file is refused before anything is written`() {
        val phone = device().apply { fill() }
        val text = runBlocking { phone.backup.export() }
        val future = text.replace("\"formatVersion\": $BACKUP_FORMAT_VERSION", "\"formatVersion\": 99")
        assertEquals(BackupCheck.Invalid(BackupError.FUTURE_VERSION), phone.backup.check(future))
        assertEquals(BackupCheck.Invalid(BackupError.INVALID), phone.backup.check(text.take(text.length / 2)))
    }

    @Test
    fun `missing built-in products are added back after an import`() {
        val phone = device().apply { fill() }
        val text = runBlocking { phone.backup.export() }
        val parsed = (phone.backup.check(text) as BackupCheck.Valid).backup
        val withoutGenerics = ParsedBackup(
            parsed.profile,
            parsed.content.copy(products = parsed.content.products.filterNot { it.isBuiltIn }),
            parsed.summary
        )
        val other = device()
        runBlocking { other.backup.restore(withoutGenerics) }
        val keys = other.content().products.mapNotNull { it.builtInKey }.toSet()
        assertEquals(BuiltInProducts.all(context).mapNotNull { it.builtInKey }.toSet(), keys)
    }

    @Test
    fun `delete all my data empties the database, profile and vault (ENF-4)`() {
        val phone = device().apply { fill() }
        runBlocking { phone.backup.wipeAll() }
        val content = phone.content()
        assertTrue(content.sessions.isEmpty())
        assertTrue(content.templates.isEmpty())
        assertTrue(content.intakes.isEmpty() && content.sessionItems.isEmpty() && content.feedbacks.isEmpty())
        // Ne restent que les génériques, comme au premier lancement.
        assertTrue(content.products.all { it.isBuiltIn })
        assertEquals(BuiltInProducts.all(context).size, content.products.size)
        assertEquals(UserProfile(), runBlocking { phone.profiles.current() })
        assertTrue(phone.secrets.values.value.isEmpty())
        assertNull(runBlocking { IntervalsAccountRepository(phone.secrets).credentials() })
        assertTrue(runBlocking { phone.sessions.history().first() }.isEmpty())
    }
}

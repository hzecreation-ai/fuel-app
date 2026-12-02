package app.fuel.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.model.Symptom
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.secrets.SecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA ticket 034 (CA6, CA7) : import d'un **vrai** export au format 1, produit par le code du ticket 017 (`develop`
 * avant 034) et versionné en ressource `backup/export-format1-ticket017.json`, puis aller-retour au format 2, et
 * modification d'un ancien ressenti suivie d'un export/import.
 */
@RunWith(RobolectricTestRunner::class)
class FeedbackBackupQaTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private class MemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        private val mutex = Mutex()
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(state.value).also { state.value = it } }
    }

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

    private inner class Device {
        val db: FuelDatabase = FuelDatabase.createInMemory(context)
        val backup = DataBackup(
            db.backupDao(),
            ProfileRepository(MemoryDataStore()),
            MemorySecretStore(),
            { BuiltInProducts.all(context) },
            clock = { 1_800_000_000_000L }
        )

        fun feedbacks(): List<FeedbackEntity> = runBlocking { db.backupDao().readAll().feedbacks }.sortedBy {
            it.sessionId
        }

        fun import(text: String) = runBlocking {
            val check = backup.check(text)
            assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
            assertTrue(backup.restore((check as BackupCheck.Valid).backup) is ImportResult.Imported)
        }
    }

    private val devices = mutableListOf<Device>()

    private fun device() = Device().also { devices += it }

    @After
    fun tearDown() = devices.forEach { it.db.close() }

    private val format1: String =
        requireNotNull(javaClass.classLoader?.getResource("backup/export-format1-ticket017.json")).readText()

    /** Contenu attendu du fichier format 1 (énergie, confort) par séance. */
    private val expectedV1 = mapOf(1L to (1 to 1), 2L to (2 to 3), 3L to (3 to 5), 4L to (4 to 2), 5L to (5 to 4))

    @Test
    fun `a real ticket 017 export (format 1) is imported with the documented mapping`() {
        val root = Json.parseToJsonElement(format1).jsonObject
        assertEquals(JsonPrimitive(1), root["formatVersion"])
        assertEquals(JsonPrimitive(6), root["schemaVersion"])

        val phone = device()
        phone.import(format1)
        val feedbacks = phone.feedbacks()
        assertEquals(5, feedbacks.size)
        feedbacks.forEach { f ->
            val (energy, comfort) = expectedV1.getValue(f.sessionId)
            assertEquals(energy, f.form)
            assertEquals(comfort, f.digestiveComfortLegacy)
            assertNull(f.effort)
            assertNull(f.digestion)
        }
        assertEquals(setOf(Symptom.NAUSEA, Symptom.URGENCY), feedbacks[0].symptoms)
        assertEquals("Vomi au km 80, \"gel\" trop sucré", feedbacks[0].comment)
        assertEquals(Symptom.entries.toSet(), feedbacks[4].symptoms)
        assertEquals("é".repeat(500), feedbacks[4].comment)
    }

    @Test
    fun `format 1 import then format 2 export and reimport is lossless`() {
        val first = device()
        first.import(format1)
        val exported = runBlocking { first.backup.export() }
        val root = Json.parseToJsonElement(exported).jsonObject
        assertEquals(JsonPrimitive(BACKUP_FORMAT_VERSION), root["formatVersion"])
        assertEquals(JsonPrimitive(FuelDatabase.SCHEMA_VERSION), root["schemaVersion"])
        val second = device()
        second.import(exported)
        assertEquals(first.feedbacks(), second.feedbacks())
    }

    @Test
    fun `legacy feedback edited then exported and imported keeps the new answers and drops the legacy one`() {
        val phone = device()
        phone.import(format1)
        val legacy = phone.feedbacks().first { it.sessionId == 3L }
        // Ce que fait `FeedbackForm.toEntity` après modification : forme gardée, effort et digestion choisis.
        val edited = legacy.copy(effort = 4, form = 2, digestion = 3, digestiveComfortLegacy = null)
        runBlocking { phone.db.sessionDao().upsertFeedback(edited) }
        val exported = runBlocking { phone.backup.export() }
        val feedback = Json.parseToJsonElement(exported).jsonObject["sessions"]!!.jsonArray
            .map { it.jsonObject }
            .first { (it["id"] as JsonPrimitive).content == "3" }["feedback"] as JsonObject
        assertEquals(JsonPrimitive(4), feedback["effort"])
        assertEquals(JsonPrimitive(3), feedback["digestion"])
        val other = device()
        other.import(exported)
        assertEquals(edited, other.feedbacks().first { it.sessionId == 3L })
        assertEquals(phone.feedbacks(), other.feedbacks())
    }

    @Test
    fun `format 1 file with an out-of-range or non numeric energy is refused clearly`() {
        val phone = device()
        val outOfRange = format1.replace("\"energy\": 3,", "\"energy\": 9,")
        assertEquals(BackupCheck.Invalid(BackupError.INVALID), phone.backup.check(outOfRange))
        val legacyComfortZero = format1.replace("\"digestiveComfort\": 5,", "\"digestiveComfort\": 0,")
        assertEquals(BackupCheck.Invalid(BackupError.INVALID), phone.backup.check(legacyComfortZero))
        val text = format1.replace("\"energy\": 3,", "\"energy\": \"trois\",")
        assertEquals(BackupCheck.Invalid(BackupError.INVALID), phone.backup.check(text))
        // Version de format future : signalée comme telle.
        val future = format1.replace("\"formatVersion\": 1,", "\"formatVersion\": 3,")
        assertEquals(BackupCheck.Invalid(BackupError.FUTURE_VERSION), phone.backup.check(future))
    }

    /**
     * QA ticket 099 (CA2, CA5) : des ressentis partiels (une seule réponse, symptômes seuls, note seule, ancien confort
     * gardé sans réponse à la digestion) s'exportent et se réimportent à l'identique ; une question absente n'est
     * jamais écrite 0 dans le fichier.
     */
    @Test
    fun `partial feedbacks are exported and reimported unchanged`() {
        val phone = device()
        phone.import(format1)
        val partials = listOf(
            FeedbackEntity(1, effort = 4, createdAt = 11),
            FeedbackEntity(2, symptoms = setOf(Symptom.CRAMPS), createdAt = 12),
            FeedbackEntity(3, comment = "Chaud", createdAt = 13),
            FeedbackEntity(4, effort = 2, digestiveComfortLegacy = 4, createdAt = 14),
            FeedbackEntity(5, digestion = 1, createdAt = 15)
        )
        runBlocking { partials.forEach { phone.db.sessionDao().upsertFeedback(it) } }
        assertEquals(partials, phone.feedbacks())
        val exported = runBlocking { phone.backup.export() }
        val onlyEffort = Json.parseToJsonElement(exported).jsonObject["sessions"]!!.jsonArray
            .map { it.jsonObject }
            .first { (it["id"] as JsonPrimitive).content == "1" }["feedback"] as JsonObject
        assertEquals(JsonPrimitive(4), onlyEffort["effort"])
        listOf("form", "digestion").forEach { key ->
            val value = onlyEffort[key]
            assertTrue("$key absent ou nul, jamais 0 : $value", value == null || value.toString() == "null")
        }
        val other = device()
        other.import(exported)
        assertEquals(partials, other.feedbacks())
    }
}

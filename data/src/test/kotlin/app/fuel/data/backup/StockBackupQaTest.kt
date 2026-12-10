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
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.model.IntakePortion
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Stock
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.ProductRepository
import app.fuel.data.repository.ProfileRepository
import app.fuel.data.repository.SessionRepository
import app.fuel.data.secrets.SecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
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
 * QA ticket 049 (CA5) : import d'un **vrai** export du ticket 017 (ressource `backup/export-format1-ticket017.json`,
 * format 1, base v6), auquel on ajoute une prise « Pris » au format de l'époque (sans `portions`) ; aller-retour
 * complet d'un export v8 avec stock entre deux appareils, puis annulation d'une prise importée.
 */
@RunWith(RobolectricTestRunner::class)
class StockBackupQaTest {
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
        val products = ProductRepository(db.productDao(), clock = { NOW })
        val sessions = SessionRepository(db.sessionDao(), clock = { NOW })
        val backup = DataBackup(
            db.backupDao(),
            ProfileRepository(MemoryDataStore()),
            MemorySecretStore(),
            { BuiltInProducts.all(context) },
            clock = { NOW }
        )

        fun import(text: String) = runBlocking {
            val check = backup.check(text)
            assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
            assertTrue(backup.restore((check as BackupCheck.Valid).backup) is ImportResult.Imported)
        }

        fun stockOf(id: Long): Double? = runBlocking { products.get(id)!!.stock }
    }

    private val devices = mutableListOf<Device>()

    private fun device() = Device().also { devices += it }

    @After
    fun tearDown() = devices.forEach { it.db.close() }

    private val format1: String =
        requireNotNull(javaClass.classLoader?.getResource("backup/export-format1-ticket017.json")).readText()

    /** Le fichier du 017 avec une prise « Pris » du gel 10 dans la séance 1, telle que l'écrivait le 017. */
    private val format1WithTakenIntake: String by lazy {
        val root = Json.parseToJsonElement(format1).jsonObject
        val sessions = root.getValue("sessions").jsonArray
        val first = sessions[0].jsonObject
        val intake = JsonObject(
            mapOf(
                "id" to JsonPrimitive(500),
                "sessionItemId" to JsonNull,
                "plannedOffsetSec" to JsonPrimitive(1200),
                "kind" to JsonPrimitive("EAT"),
                "label" to JsonPrimitive("Gel citron"),
                "carbsG" to JsonPrimitive(25.0),
                "waterMl" to JsonPrimitive(0.0),
                "sodiumMg" to JsonPrimitive(50.0),
                "status" to JsonPrimitive("TAKEN"),
                "firedAtElapsed" to JsonNull,
                "firedAtWall" to JsonNull,
                "actedAt" to JsonPrimitive(1700086500000)
            )
        )
        val newFirst = JsonObject(first + ("intakes" to JsonArray(listOf(intake))))
        JsonObject(root + ("sessions" to JsonArray(listOf(newFirst) + sessions.drop(1)))).toString()
    }

    @Test
    fun `a real ticket 017 export is imported with no stock tracked and its intakes never counted`() {
        val phone = device()
        phone.import(format1WithTakenIntake)

        val all = runBlocking { phone.db.productDao().getAll() }
        assertTrue(all.isNotEmpty())
        all.forEach {
            assertNull("stock de ${it.name}", it.stock)
            assertNull("seuil de ${it.name}", it.stockAlertThreshold)
        }
        val intake = runBlocking { phone.db.sessionDao().getIntake(500)!! }
        assertEquals(IntakeStatus.TAKEN, intake.status)
        assertNull(intake.portionsJson)

        // Stock saisi après l'import : les anciennes prises n'y touchent jamais, dans un sens ni dans l'autre.
        runBlocking { phone.products.setStock(10, 6.0) }
        runBlocking { phone.sessions.correctIntake(1, 500, taken = false) }
        assertEquals(6.0, phone.stockOf(10)!!, 0.0)
        runBlocking { phone.sessions.markAllTaken(1) }
        assertEquals(6.0, phone.stockOf(10)!!, 0.0)
    }

    @Test
    fun `a v8 export with stock moves to another phone and an imported taken intake gives back exactly once`() {
        val phone = device()
        val gel = runBlocking {
            phone.products.add(
                ProductEntity(
                    name = "Gel",
                    type = ProductType.GEL,
                    carbsG = 25.0,
                    stock = 1.0,
                    stockAlertThreshold = 2.0
                )
            )
        }
        val (sessionId, intakeId) = runBlocking {
            val id = phone.sessions.create(
                TestData.session().copy(status = SessionStatus.RUNNING, startedAt = NOW),
                intakes = listOf(
                    PlannedIntake(
                        null,
                        TestData.intake(offsetSec = 1200, carbsG = 50.0)
                            .copy(portionsJson = Stock.encode(listOf(IntakePortion(gel, 2.0))))
                    )
                )
            )
            id to phone.sessions.getDetails(id)!!.orderedIntakes().single().id
        }
        runBlocking {
            phone.sessions.setIntakeStatus(intakeId, IntakeStatus.TAKEN, NOW)
            phone.sessions.updateStatus(sessionId, SessionStatus.DONE)
        }
        assertEquals(0.0, phone.stockOf(gel)!!, 0.0)
        val text = runBlocking { phone.backup.export() }

        val other = device()
        other.import(text)
        assertEquals(0.0, other.stockOf(gel)!!, 0.0)
        assertEquals(2.0, runBlocking { other.products.get(gel)!!.stockAlertThreshold!! }, 0.0)
        assertEquals(
            listOf(IntakePortion(gel, 2.0, deducted = 1.0)),
            Stock.decode(runBlocking { other.db.sessionDao().getIntake(intakeId)!!.portionsJson })
        )
        runBlocking {
            other.sessions.correctIntake(sessionId, intakeId, taken = false)
            other.sessions.correctIntake(sessionId, intakeId, taken = false)
        }
        assertEquals(1.0, other.stockOf(gel)!!, 0.0)
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}

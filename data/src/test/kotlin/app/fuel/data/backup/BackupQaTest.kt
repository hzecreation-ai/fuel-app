package app.fuel.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.BuiltInProducts
import app.fuel.data.db.FuelDatabase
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
import app.fuel.data.model.Sport
import app.fuel.data.model.SweatProfile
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QA du ticket 017 : aller-retour sur une base réaliste et riche, recherche brute des secrets, fichiers corrompus
 * (chaque refus laisse la base et le profil strictement inchangés).
 */
@RunWith(RobolectricTestRunner::class)
class BackupQaTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = 1_795_957_200_000L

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
        val profiles = ProfileRepository(MemoryDataStore())
        val secrets = MemorySecretStore()
        val backup = DataBackup(db.backupDao(), profiles, secrets, { BuiltInProducts.all(context) }, clock = { now })
        val products = ProductRepository(db.productDao()) { now }
        val templates = PlanTemplateRepository(db.planTemplateDao()) { now }
        val sessions = SessionRepository(db.sessionDao()) { now }

        fun content(): DatabaseContent = runBlocking { db.backupDao().readAll() }

        fun profile(): UserProfile = runBlocking { profiles.current() }
    }

    private val devices = mutableListOf<Device>()

    private fun device() = Device().also { devices += it }

    @After
    fun tearDown() = devices.forEach { it.db.close() }

    private val apiKey = "QA-API-KEY-zz9plural-ZZ"
    private val athleteId = "i987654321"
    private val weird = "Gel \"citron\" \\ é ü 🍌 </script> \n ligne 2 \t ${"x".repeat(300)}"

    /** Base riche : générique dans un modèle, produits modifiés/supprimés/icônes, modèles, 60 séances de tous statuts. */
    private fun Device.fillRich(withPaused: Boolean) = runBlocking {
        profiles.update {
            UserProfile(
                mainSport = Sport.TRAIL,
                sports = setOf(Sport.TRAIL, Sport.RUNNING, Sport.CYCLING),
                ftpW = 305,
                weightKg = 81.25,
                sweatProfile = SweatProfile.LIGHT,
                reminderIntervalMin = 35,
                disclaimerAcceptedVersion = 1,
                intervalsAthleteId = athleteId,
                hydrationRhythmMin = 20,
                sipRemindersEnabled = false
            )
        }
        IntervalsAccountRepository(secrets).save(IntervalsCredentials(athleteId, apiKey))
        val generics = content().products.filter { it.isBuiltIn }
        // Les génériques ne sont pas modifiables (ticket 029) : on en référence un dans un modèle.
        val ids = (1..12).map { n ->
            products.add(
                ProductEntity(
                    name = if (n == 1) weird else "Produit $n",
                    type = ProductType.entries[n % ProductType.entries.size],
                    carbsG = 10.0 + n * 1.5,
                    sodiumMg = if (n % 2 == 0) 100.0 * n else null,
                    volumeMl = if (n % 3 == 0) 500.0 else null,
                    caffeineMg = if (n % 4 == 0) 75.0 else null,
                    fructoseRatio = if (n % 5 == 0) 0.8 else null,
                    isFavorite = n % 2 == 1,
                    icon = ProductIcon.entries[n % ProductIcon.entries.size],
                    accent = ProductAccent.entries[n % ProductAccent.entries.size]
                )
            )
        }
        // Produit modifié après coup, produits supprimés logiquement (l'un est encore référencé par un modèle).
        products.update(products.get(ids[2])!!.copy(name = "Barre renommée", carbsG = 33.3, icon = ProductIcon.FLASK))
        templates.save("Ultra 8 h", Sport.TRAIL, 480, mapOf(ids[0] to 6.0, ids[5] to 2.5, generics.first().id to 1.0))
        templates.save("Vide", Sport.RUNNING, 45, emptyMap())
        templates.save("Z2 3 h", Sport.CYCLING, 180, mapOf(ids[7] to 3.0))
        products.delete(ids[5])
        products.delete(ids[11])
        val entities = ids.map { products.get(it)!! }
        val statuses = listOf(SessionStatus.DONE, SessionStatus.ABANDONED, SessionStatus.PLANNED, SessionStatus.DRAFT)
        repeat(60) { n ->
            val status = statuses[n % statuses.size]
            val ended = status == SessionStatus.DONE || status == SessionStatus.ABANDONED
            val id = sessions.create(
                TestData.session(Sport.entries[n % Sport.entries.size], plannedStartAt = now - n * 86_400_000L).copy(
                    status = status,
                    startedAt = if (ended) now - n * 86_400_000L + 60_000L else null,
                    endedAt = if (ended) now - n * 86_400_000L + 7_200_000L else null,
                    pausedTotalMs = if (ended) 30_000L * n else 0,
                    origin = if (n % 3 == 0) SessionOrigin.INTERVALS else SessionOrigin.MANUAL,
                    originExternalId = if (n % 3 == 0) "evt-$n" else null,
                    originName = if (n % 3 == 0) "Séance « Intervals » $n" else null,
                    intensityMode = if (n % 2 == 0) IntensityMode.IF else IntensityMode.LEVEL,
                    intensityLevel = if (n % 2 == 0) null else IntensityLevel.entries[n % IntensityLevel.entries.size],
                    tempC = if (n % 5 == 0) 41.5 else -8.0,
                    humidityPct = 95.0,
                    weatherSource = WeatherSource.entries[n % WeatherSource.entries.size],
                    inputsJson = """{"name":"café \"x\" \\ 🍌","v":1.0E-5,"z":-0.0,"n":$n,"l":[1,2.5,{"k":null}]}""",
                    paramsJson = """{"engineVersion":1,"table":[[0.5,0.3],[0.7,0.45]],"big":12345678901234}""",
                    calcDetailsJson = """[{"label":"kJ/h","value":529.2},{"label":"é","value":0.265}]""",
                    intakeIntervalMin = 15 + n % 4,
                    hydrationRhythmMin = 10,
                    sipRemindersEnabled = n % 2 == 0
                ),
                items = listOf(
                    PlannedItem(ids[n % 12], ProductSnapshot.of(entities[n % 12]), 1.0 + n % 3),
                    PlannedItem(null, ProductSnapshot.of(entities[(n + 1) % 12]), 0.5)
                ),
                intakes = listOf(
                    PlannedIntake(0, TestData.intake(600, 20.0, status = IntakeStatus.TAKEN).copy(actedAt = now)),
                    PlannedIntake(0, TestData.intake(1200, 20.0, status = IntakeStatus.SKIPPED)),
                    PlannedIntake(1, TestData.intake(1800, 0.0, 250.0, 150.0, IntakeStatus.MISSED)),
                    PlannedIntake(null, TestData.intake(2400, 12.0, status = IntakeStatus.TAKEN))
                )
            )
            if (status == SessionStatus.DONE) {
                sessions.saveFeedback(
                    FeedbackEntity(id, 1 + n % 5, 5 - n % 5, Symptom.entries.take(n % 4).toSet(), weird, now)
                )
            }
        }
        if (withPaused) {
            val id = sessions.create(
                TestData.session(Sport.CYCLING, plannedStartAt = now - 3_600_000L).copy(
                    status = SessionStatus.PAUSED,
                    startedAt = now - 3_600_000L,
                    pausedAt = now - 600_000L,
                    pausedTotalMs = 60_000L
                ),
                items = listOf(PlannedItem(ids[0], ProductSnapshot.of(entities[0]), 2.0)),
                intakes = listOf(
                    PlannedIntake(0, TestData.intake(600, 25.0, status = IntakeStatus.TAKEN).copy(actedAt = now)),
                    PlannedIntake(0, TestData.intake(1200, 25.0, status = IntakeStatus.FIRED)),
                    PlannedIntake(0, TestData.intake(5000, 25.0))
                )
            )
            check(id > 0)
        }
    }

    /** Compare table par table et nomme la première ligne différente (message lisible). */
    private fun assertSameContent(expected: DatabaseContent, actual: DatabaseContent) {
        val tables = listOf(
            "products" to (expected.products to actual.products),
            "templates" to (expected.templates to actual.templates),
            "templateItems" to (expected.templateItems to actual.templateItems),
            "sessions" to (expected.sessions to actual.sessions),
            "sessionItems" to (expected.sessionItems to actual.sessionItems),
            "intakes" to (expected.intakes to actual.intakes),
            "feedbacks" to (expected.feedbacks to actual.feedbacks)
        )
        for ((name, pair) in tables) {
            val (e, a) = pair
            assertEquals("$name : nombre de lignes", e.size, a.size)
            e.zip(a).forEachIndexed { i, (x, y) -> assertEquals("$name[$i]", x, y) }
        }
    }
    private fun Device.exportText(): String = runBlocking { backup.export() }

    private fun Device.import(text: String): ImportResult {
        val check = backup.check(text)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
        return runBlocking { backup.restore((check as BackupCheck.Valid).backup) }
    }

    @Test
    fun `rich realistic database round trip is the identity, twice`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val text = phone.exportText()
        val other = device()
        assertTrue(other.import(text) is ImportResult.Imported)
        assertSameContent(phone.content(), other.content())
        val third = device()
        assertTrue(third.import(other.exportText()) is ImportResult.Imported)
        assertSameContent(phone.content(), third.content())
        assertEquals(text, third.exportText())
        assertEquals(
            phone.profile().copy(disclaimerAcceptedVersion = null, intervalsAthleteId = null),
            third.profile()
        )
        // Contrôle de présence : 60 séances, un générique dans un modèle, le produit au nom exotique.
        assertEquals(60, other.content().sessions.size)
        assertTrue(other.content().products.any { it.name == weird })
        val genericIds = other.content().products.filter { it.isBuiltIn }.map { it.id }.toSet()
        assertTrue(other.content().templateItems.any { it.productId in genericIds })
    }

    @Test
    fun `a paused session in the file comes back interrupted and the rest is identical`() {
        val phone = device().apply { fillRich(withPaused = true) }
        val other = device()
        assertTrue(other.import(phone.exportText()) is ImportResult.Imported)
        val src = phone.content()
        val dst = other.content()
        val paused = src.sessions.single { it.status == SessionStatus.PAUSED }
        val imported = dst.sessions.single { it.id == paused.id }
        assertEquals(SessionStatus.ABANDONED, imported.status)
        assertEquals(paused.pausedAt, imported.endedAt)
        assertEquals(null, imported.pausedAt)
        assertTrue(dst.sessions.none { it.status == SessionStatus.RUNNING || it.status == SessionStatus.PAUSED })
        val intakes = dst.intakes.filter { it.sessionId == paused.id }.map { it.status }
        assertEquals(listOf(IntakeStatus.TAKEN, IntakeStatus.MISSED, IntakeStatus.MISSED), intakes)
        assertEquals(src.sessions.filter { it.id != paused.id }, dst.sessions.filter { it.id != paused.id })
        assertEquals(src.products, dst.products)
        assertEquals(src.templates to src.templateItems, dst.templates to dst.templateItems)
        assertEquals(src.feedbacks, dst.feedbacks)
    }

    @Test
    fun `raw text search finds neither the api key nor the athlete id`() {
        val phone = device().apply { fillRich(withPaused = true) }
        val text = phone.exportText()
        assertFalse(text.contains(apiKey))
        assertFalse(text.contains("zz9plural"))
        assertFalse(text.contains(athleteId))
        assertFalse(text.contains("987654321"))
        assertFalse(text.contains("athlete", ignoreCase = true))
        assertFalse(text.contains("disclaimer", ignoreCase = true))
        // Les identifiants d'événements Intervals.icu (non secrets) restent, pour l'historique.
        assertTrue(text.contains("evt-3"))
    }

    /** Base et profil avant / après chaque fichier refusé : strictement identiques. */
    private fun assertRefusedAndUnchanged(phone: Device, text: String, expected: BackupError, label: String) {
        val before = phone.content()
        val profile = phone.profile()
        val secrets = phone.secrets.values.value
        val check = phone.backup.check(text)
        assertEquals(label, BackupCheck.Invalid(expected), check)
        assertEquals(label, before, phone.content())
        assertEquals(label, profile, phone.profile())
        assertEquals(label, secrets, phone.secrets.values.value)
    }

    @Test
    fun `truncated files at many cut points are all refused, nothing changes`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val text = phone.exportText()
        val cuts = (0 until 40).map { (text.length.toLong() * it / 40).toInt() } + listOf(text.length - 1, 1)
        for (cut in cuts.distinct()) {
            assertRefusedAndUnchanged(phone, text.take(cut), BackupError.INVALID, "tronqué à $cut")
        }
    }

    @Test
    fun `wrong formats are refused`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val cases = listOf(
            "",
            "   ",
            "null",
            "[]",
            "\"app.fuel.backup\"",
            "<html></html>",
            "{\"format\":\"app.fuel.backup\"}",
            "{\"format\":\"app.fuel.backup\",\"formatVersion\":\"1\",\"schemaVersion\":6}",
            "{\"format\":\"autre\",\"formatVersion\":1,\"schemaVersion\":6}",
            "{\"format\":\"app.fuel.backup\",\"formatVersion\":0,\"schemaVersion\":6,\"exportedAt\":1,\"profile\":{}}",
            "{\"format\":\"app.fuel.backup\",\"formatVersion\":1,\"schemaVersion\":-1,\"exportedAt\":1,\"profile\":{}}"
        )
        cases.forEach { assertRefusedAndUnchanged(phone, it, BackupError.INVALID, it) }
    }

    @Test
    fun `future versions are reported as future, nothing changes`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val text = phone.exportText()
        val future = text.replace("\"formatVersion\": 1", "\"formatVersion\": 2")
        val schema = text.replace("\"schemaVersion\": ${FuelDatabase.SCHEMA_VERSION}", "\"schemaVersion\": 99")
        assertRefusedAndUnchanged(phone, future, BackupError.FUTURE_VERSION, "format 2")
        assertRefusedAndUnchanged(phone, schema, BackupError.FUTURE_VERSION, "schéma 99")
    }

    @Test
    fun `a file from an older schema version with the same format is accepted`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val text = phone.exportText()
            .replace("\"schemaVersion\": ${FuelDatabase.SCHEMA_VERSION}", "\"schemaVersion\": 5")
        val other = device()
        assertTrue(other.import(text) is ImportResult.Imported)
        assertSameContent(phone.content(), other.content())
    }

    /** Fichier minimal valide, dont chaque partie peut être remplacée (texte JSON compact, facile à altérer). */
    private fun minimal(
        product: String = """{"id":100,"name":"Gel","type":"GEL","carbsG":25.0}""",
        template: String = """{"id":1,"name":"M","sport":"CYCLING","durationMin":60,"createdAt":1,""" +
            """"items":[{"productId":100,"quantity":1.0}]}""",
        sessionFields: String = """"durationMin":60""",
        item: String = """{"id":1,"productId":100,"product":{"name":"Gel","type":"GEL","carbsG":25.0},""" +
            """"quantity":1.0}""",
        intake: String = """{"id":1,"sessionItemId":1,"plannedOffsetSec":600,"kind":"EAT","label":"P",""" +
            """"carbsG":25.0,"waterMl":0.0,"sodiumMg":0.0,"status":"TAKEN"}""",
        profile: String = """{"mainSport":"CYCLING","weightKg":70.0}"""
    ): String = """{"format":"app.fuel.backup","formatVersion":1,"schemaVersion":6,"exportedAt":1,""" +
        """"profile":$profile,"products":[$product],"templates":[$template],""" +
        """"sessions":[{"id":1,"sport":"CYCLING","plannedStartAt":1,$sessionFields,"intensityMode":"IF",""" +
        """"status":"DONE","engineVersion":1,"inputs":{},"params":{},"calcDetails":[],"targetCarbsGph":60.0,""" +
        """"targetCarbsTotalG":60.0,"targetWaterMlph":500.0,"targetSodiumMgph":400.0,""" +
        """"items":[$item],"intakes":[$intake]}]}"""

    @Test
    fun `the minimal fixture itself is valid`() {
        val phone = device()
        assertTrue(phone.backup.check(minimal()) is BackupCheck.Valid)
    }

    @Test
    fun `duplicated ids and dangling product references are refused`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val p = """{"id":100,"name":"Gel","type":"GEL","carbsG":25.0}"""
        val cases = mapOf(
            "produits dupliqués" to minimal(product = "$p,$p"),
            "modèle → produit inexistant" to minimal(
                template = """{"id":1,"name":"M","sport":"CYCLING","durationMin":60,"createdAt":1,""" +
                    """"items":[{"productId":999,"quantity":1.0}]}"""
            ),
            "élément de séance → produit inexistant" to minimal(
                item = """{"id":1,"productId":999,"product":{"name":"Gel","type":"GEL","carbsG":25.0},"quantity":1.0}"""
            ),
            "prise → élément inexistant" to minimal(
                intake = """{"id":1,"sessionItemId":42,"plannedOffsetSec":600,"kind":"EAT","label":"P",""" +
                    """"carbsG":25.0,"waterMl":0.0,"sodiumMg":0.0}"""
            ),
            "identifiant nul" to minimal(product = """{"id":0,"name":"Gel","type":"GEL","carbsG":25.0}""")
        )
        cases.forEach { (label, text) -> assertRefusedAndUnchanged(phone, text, BackupError.INVALID, label) }
    }

    @Test
    fun `NaN and infinite numbers are refused`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val cases = mapOf(
            "NaN" to minimal(product = """{"id":100,"name":"Gel","type":"GEL","carbsG":NaN}"""),
            "Infinity" to minimal(product = """{"id":100,"name":"Gel","type":"GEL","carbsG":Infinity}"""),
            "1e400" to minimal(product = """{"id":100,"name":"Gel","type":"GEL","carbsG":1e400}"""),
            "\"NaN\"" to minimal(product = """{"id":100,"name":"Gel","type":"GEL","carbsG":"NaN"}""")
        )
        cases.forEach { (label, text) -> assertRefusedAndUnchanged(phone, text, BackupError.INVALID, label) }
    }

    /**
     * Valeurs négatives ou nulles impossibles à saisir dans l'appli (BUG-040) : elles devraient être refusées comme un
     * fichier abîmé, au lieu d'être écrites en base (glucides négatifs dans les totaux, durée négative…).
     */
    private fun impossibleValues() = mapOf(
        "glucides du produit négatifs" to
            minimal(product = """{"id":100,"name":"Gel","type":"GEL","carbsG":-25.0}"""),
        "durée de séance négative" to minimal(sessionFields = """"durationMin":-60"""),
        "quantité emportée négative" to minimal(
            item = """{"id":1,"productId":100,"product":{"name":"Gel","type":"GEL","carbsG":25.0},"quantity":-3.0}"""
        ),
        "glucides de prise négatifs" to minimal(
            intake = """{"id":1,"sessionItemId":1,"plannedOffsetSec":600,"kind":"EAT","label":"P",""" +
                """"carbsG":-25.0,"waterMl":0.0,"sodiumMg":0.0,"status":"TAKEN"}"""
        ),
        "poids négatif" to minimal(profile = """{"mainSport":"CYCLING","weightKg":-70.0}""")
    )

    @Ignore("BUG-040")
    @Test
    fun `negative or impossible quantities are refused (BUG-040)`() {
        val phone = device().apply { fillRich(withPaused = false) }
        impossibleValues().forEach { (label, text) ->
            assertRefusedAndUnchanged(phone, text, BackupError.INVALID, label)
        }
    }

    @Test
    fun `BUG-040 reproduction - negative values are accepted and written to the database`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val accepted = impossibleValues().filter { (_, text) -> phone.backup.check(text) is BackupCheck.Valid }.keys
        assertEquals(impossibleValues().keys, accepted)
        val text = impossibleValues().getValue("glucides du produit négatifs")
        assertTrue(phone.import(text) is ImportResult.Imported)
        assertEquals(-25.0, phone.content().products.single { it.id == 100L }.carbsG, 0.0)
        // La base d'origine (60 séances) a été remplacée par ce fichier.
        assertEquals(1, phone.content().sessions.size)
    }

    @Test
    fun `a very large valid file (several MB) still round trips`() {
        val phone = device().apply { fillRich(withPaused = false) }
        val text = phone.exportText()
        // ~ 60 séances → on mesure la taille pour estimer des années d'historique.
        assertTrue("taille ${text.length}", text.length in 10_000..BACKUP_MAX_BYTES)
        val padded = text.replaceFirst("{", "{\"padding\": \"${"a".repeat(5_000_000)}\",")
        val other = device()
        assertTrue(other.import(padded) is ImportResult.Imported)
        assertSameContent(phone.content(), other.content())
    }
}

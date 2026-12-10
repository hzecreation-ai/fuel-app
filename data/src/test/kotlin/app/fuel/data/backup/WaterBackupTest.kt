package app.fuel.data.backup

import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ticket 084-d (CA3, CA4, CA5) : variante et conditions d'eau des séances de natation dans l'export (format 2,
 * champs facultatifs, schéma 9) ; fichiers du schéma 8 toujours importables ; un fichier du schéma 9 refusé en bloc
 * (« version plus récente ») par une version qui ne connaît que le schéma 8 ; séances à terre exportées comme avant.
 */
class WaterBackupTest {
    private val schema = FuelDatabase.SCHEMA_VERSION
    private val waterKeys = listOf("waterVenue", "waterTempC", "wetsuit", "feedSupport")

    private val pool = TestData.session(sport = Sport.SWIMMING).copy(
        id = 3,
        durationMin = 60,
        status = SessionStatus.DONE,
        startedAt = 1_000_000L,
        endedAt = 4_600_000L,
        waterVenue = WaterVenue.POOL,
        waterTempC = 27.5,
        wetsuit = false,
        feedSupport = false
    )
    private val openWaterFed = TestData.session(sport = Sport.SWIMMING, plannedStartAt = 9_000_000L).copy(
        id = 4,
        durationMin = 240,
        waterVenue = WaterVenue.OPEN_WATER,
        waterTempC = 18.0,
        wetsuit = true,
        feedSupport = true
    )
    private val ride = TestData.session().copy(id = 5)

    private fun content(vararg sessions: SessionEntity) = DatabaseContent(
        products = emptyList(),
        templates = emptyList(),
        templateItems = emptyList(),
        sessions = sessions.toList(),
        sessionItems = emptyList(),
        intakes = emptyList(),
        feedbacks = emptyList()
    )

    private fun encode(c: DatabaseContent, profile: UserProfile = UserProfile(), schemaVersion: Int = schema) =
        BackupCodec.encode(profile, c, schemaVersion, 1_234L)

    private fun decode(text: String, supported: Int = schema): BackupCheck = BackupCodec.decode(text, supported)

    private fun valid(text: String): ParsedBackup {
        val check = decode(text)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
        return (check as BackupCheck.Valid).backup
    }

    private fun sessionsOf(text: String) = Json.parseToJsonElement(text).jsonObject.getValue("sessions").jsonArray

    /** Modifie la première séance du fichier. */
    private fun editSession(text: String, edit: (MutableMap<String, JsonElement>) -> Unit): String {
        val root = Json.parseToJsonElement(text).jsonObject
        val first = sessionsOf(text)[0].jsonObject.toMutableMap().also(edit)
        return JsonObject(root + ("sessions" to JsonArray(listOf(JsonObject(first))))).toString()
    }

    @Test
    fun `the header carries the current schema 11 and the format stays 2`() {
        val root = Json.parseToJsonElement(encode(content(pool))).jsonObject
        // Schéma 9 au 084-d, 10 au 085-b, 11 depuis le 085-d3 (ADR 014 § 5 : format d'export toujours 2).
        assertEquals(11, FuelDatabase.SCHEMA_VERSION)
        assertEquals(JsonPrimitive(11), root["schemaVersion"])
        assertEquals(JsonPrimitive(2), root["formatVersion"])
        assertEquals(2, BACKUP_FORMAT_VERSION)
    }

    @Test
    fun `a pool session and a fed open water session round trip with their water conditions`() {
        val text = encode(content(pool, openWaterFed))
        val exported = sessionsOf(text).map { it.jsonObject }
        assertEquals(JsonPrimitive("POOL"), exported[0]["waterVenue"])
        assertEquals(JsonPrimitive(27.5), exported[0]["waterTempC"])
        assertEquals(JsonPrimitive(false), exported[0]["wetsuit"])
        assertEquals(JsonPrimitive(false), exported[0]["feedSupport"])
        assertEquals(JsonPrimitive("OPEN_WATER"), exported[1]["waterVenue"])
        assertEquals(JsonPrimitive(true), exported[1]["wetsuit"])
        assertEquals(JsonPrimitive(true), exported[1]["feedSupport"])

        assertEquals(content(pool, openWaterFed), valid(text).content)
    }

    @Test
    fun `a land session is exported without any water key, as with schema 8`() {
        val session = sessionsOf(encode(content(ride))).single().jsonObject
        for (key in waterKeys) assertFalse(key, key in session)
        val imported = valid(encode(content(ride))).content.sessions.single()
        assertEquals(ride, imported)
    }

    @Test
    fun `a schema 8 file without the water fields is imported with empty water columns`() {
        // Fichier du schéma 8 : aucune clé d'eau ; une séance de natation y est possible (084-c, masquée) sans elles.
        val swimV8 = pool.copy(waterVenue = null, waterTempC = null, wetsuit = null, feedSupport = null)
        val v8 = encode(content(ride, swimV8), schemaVersion = 8)
        assertEquals(JsonPrimitive(8), Json.parseToJsonElement(v8).jsonObject["schemaVersion"])
        sessionsOf(v8).forEach { s -> for (key in waterKeys) assertFalse(key, key in s.jsonObject) }

        val imported = valid(v8).content.sessions
        assertEquals(listOf(ride, swimV8), imported)
        imported.forEach {
            assertNull(it.waterVenue)
            assertNull(it.waterTempC)
            assertNull(it.wetsuit)
            assertNull(it.feedSupport)
        }
    }

    @Test
    fun `a profile with swimming among its sports is exported and imported back`() {
        val profile = UserProfile(mainSport = Sport.SWIMMING, sports = setOf(Sport.RUNNING, Sport.SWIMMING))
        val text = encode(content(pool), profile = profile)
        assertTrue(text, text.contains("\"mainSport\": \"SWIMMING\""))

        val parsed = valid(text)
        assertEquals(profile, parsed.profile.applyTo(UserProfile()))
    }

    @Test
    fun `an unknown water venue name is imported as no venue, like an unknown product icon`() {
        val future = editSession(encode(content(pool))) { it["waterVenue"] = JsonPrimitive("LAKE_FROM_THE_FUTURE") }
        val imported = valid(future).content.sessions.single()
        assertNull(imported.waterVenue)
        assertEquals(27.5, imported.waterTempC!!, 0.0)
    }

    @Test
    fun `an unknown or absent water venue keeps its declared feed support and is imported (BUG-203)`() {
        val fed = encode(content(openWaterFed))

        val unknown = editSession(fed) { it["waterVenue"] = JsonPrimitive("SEA_FROM_THE_FUTURE") }
        val fromUnknown = valid(unknown).content.sessions.single()
        assertNull(fromUnknown.waterVenue)
        assertEquals(true, fromUnknown.feedSupport)
        assertEquals(18.0, fromUnknown.waterTempC!!, 0.0)
        assertEquals(true, fromUnknown.wetsuit)

        val absent = editSession(fed) { it.remove("waterVenue") }
        val fromAbsent = valid(absent).content.sessions.single()
        assertNull(fromAbsent.waterVenue)
        assertEquals(true, fromAbsent.feedSupport)

        // Un lieu connu qui ne permet pas de ravitaillement reste refusé.
        val poolFed = editSession(fed) { it["waterVenue"] = JsonPrimitive("POOL") }
        assertEquals(BackupCheck.Invalid(BackupError.INVALID), decode(poolFed))
    }

    @Test
    fun `water fields inconsistent with the sport are refused as a damaged file`() {
        val invalid = BackupCheck.Invalid(BackupError.INVALID)
        // Colonnes d'eau sur une séance de vélo.
        val rideFile = encode(content(ride))
        assertEquals(invalid, decode(editSession(rideFile) { it["waterVenue"] = JsonPrimitive("POOL") }))
        assertEquals(invalid, decode(editSession(rideFile) { it["waterTempC"] = JsonPrimitive(20.0) }))
        assertEquals(invalid, decode(editSession(rideFile) { it["wetsuit"] = JsonPrimitive(false) }))
        assertEquals(invalid, decode(editSession(rideFile) { it["feedSupport"] = JsonPrimitive(false) }))
        // Ravitaillement déclaré en piscine (refusé aussi par le moteur, décision D2).
        assertEquals(invalid, decode(editSession(encode(content(pool))) { it["feedSupport"] = JsonPrimitive(true) }))
        // Un type inattendu reste une erreur de lecture.
        assertEquals(invalid, decode(editSession(encode(content(pool))) { it["wetsuit"] = JsonPrimitive("oui") }))
    }

    @Test
    fun `a schema 9 file is refused as a newer version by a decoder of schema 8, before reading the sessions`() {
        val v9 = encode(content(pool, openWaterFed))
        assertEquals(BackupCheck.Invalid(BackupError.FUTURE_VERSION), decode(v9, supported = 8))

        // Séances illisibles pour la version courante elle-même : le refus « version plus récente » vient de l'en-tête,
        // lu avant toute séance (jamais d'import partiel, jamais « abîmé »).
        val unreadable = editSession(v9) { it["sport"] = JsonPrimitive("SPORT_FROM_THE_FUTURE") }
        assertEquals(BackupCheck.Invalid(BackupError.INVALID), decode(unreadable))
        assertEquals(BackupCheck.Invalid(BackupError.FUTURE_VERSION), decode(unreadable, supported = 8))
    }
}

package app.fuel.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.createInMemory
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.db.entity.SessionSegmentEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.IntensityMode
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SegmentKind
import app.fuel.data.model.SessionFormat
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.UserProfile
import app.fuel.data.repository.PlannedIntake
import app.fuel.data.repository.PlannedItem
import app.fuel.data.repository.SessionRepository
import app.fuel.engine.Sport
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Ticket 085-f : triathlons dans l'export (format 2, ajouts facultatifs, schéma 11) — aller-retour à l'identique
 * (segments, distances, `startedAt`, horaires par segment, `segmentPosition`, colonnes JSON), séance simple exportée
 * comme au schéma 9, anciens fichiers lus comme séances simples, fichiers incohérents refusés ; filtre de l'historique
 * par format (un triathlon n'apparaît pas sous « Vélo »).
 */
@RunWith(RobolectricTestRunner::class)
class TriathlonBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val schema = FuelDatabase.SCHEMA_VERSION
    private val newKeys = listOf("format", "segments")

    private val gel = ProductEntity(id = 1, name = "Gel", type = ProductType.GEL, carbsG = 25.0)
    private val drink =
        ProductEntity(id = 2, name = "Boisson", type = ProductType.DRINK, carbsG = 40.0, volumeMl = 500.0)

    /** Triathlon M : `session.sport` = vélo, durée totale, colonnes JSON non triviales. */
    private val tri = TestData.session(sport = Sport.CYCLING, plannedStartAt = 5_000_000L).copy(
        id = 7,
        durationMin = 165,
        status = SessionStatus.DONE,
        startedAt = 5_000_000L,
        endedAt = 14_900_000L,
        format = SessionFormat.MULTISPORT,
        inputsJson = """{"swim":{"durationMin":30},"t1Minutes":3.0,"bike":{"durationMin":80}}""",
        calcDetailsJson = """{"legs":[{"position":0},{"position":2},{"position":4}],"version":12}"""
    )

    private fun segments(sessionId: Long = tri.id) = listOf(
        SessionSegmentEntity(
            sessionId = sessionId, position = 0, kind = SegmentKind.SPORT, sport = Sport.SWIMMING, durationMin = 30,
            distanceKm = 1.5, intensityMode = IntensityMode.RPE, intensityValue1 = 6.0, startedAt = 5_000_000L
        ),
        SessionSegmentEntity(
            sessionId = sessionId,
            position = 1,
            kind = SegmentKind.TRANSITION,
            durationMin = 3,
            startedAt = 6_800_000L
        ),
        SessionSegmentEntity(
            sessionId = sessionId, position = 2, kind = SegmentKind.SPORT, sport = Sport.CYCLING, durationMin = 80,
            distanceKm = 40.0, elevationGainM = 320.0, intensityMode = IntensityMode.IF, intensityValue1 = 0.75,
            startedAt = 6_980_000L, intakeIntervalMin = 20, hydrationRhythmMin = 10
        ),
        SessionSegmentEntity(sessionId = sessionId, position = 3, kind = SegmentKind.TRANSITION, durationMin = 0),
        SessionSegmentEntity(
            sessionId = sessionId, position = 4, kind = SegmentKind.SPORT, sport = Sport.RUNNING, durationMin = 52,
            distanceKm = 10.0, intensityMode = IntensityMode.RPE, intensityValue1 = 7.0, intakeIntervalMin = 15
        )
    )

    private val ride = TestData.session().copy(id = 3, status = SessionStatus.DONE, startedAt = 1_000_000L)

    private fun item(id: Long, sessionId: Long, product: ProductEntity, position: Int?) = SessionItemEntity(
        id = id,
        sessionId = sessionId,
        productId = product.id,
        productSnapshotJson = ProductSnapshot.of(product).toJson(),
        quantity = 2.0,
        segmentPosition = position
    )

    private fun triContent() = DatabaseContent(
        products = listOf(gel, drink),
        sessions = listOf(ride, tri),
        sessionItems = listOf(item(1, ride.id, gel, null), item(2, tri.id, gel, 2), item(3, tri.id, drink, 4)),
        intakes = listOf(
            TestData.intake(1_200, 25.0).copy(id = 1, sessionId = ride.id, sessionItemId = 1),
            TestData.intake(2_400, 25.0, status = IntakeStatus.TAKEN)
                .copy(id = 2, sessionId = tri.id, sessionItemId = 2, segmentPosition = 2),
            TestData.intake(8_000, 20.0, waterMl = 250.0)
                .copy(id = 3, sessionId = tri.id, sessionItemId = 3, segmentPosition = 4)
        ),
        segments = segments()
    )

    private fun encode(c: DatabaseContent, schemaVersion: Int = schema) =
        BackupCodec.encode(UserProfile(), c, schemaVersion, 20_000_000L)

    private fun decode(text: String, supported: Int = schema) = BackupCodec.decode(text, supported)

    private fun valid(text: String): DatabaseContent {
        val check = decode(text)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
        return (check as BackupCheck.Valid).backup.content
    }

    private val invalid = BackupCheck.Invalid(BackupError.INVALID)

    private fun root(text: String) = Json.parseToJsonElement(text).jsonObject

    private fun sessionsOf(text: String) = root(text).getValue("sessions").jsonArray.map { it.jsonObject }

    /** Modifie la séance d'identifiant [id] du fichier. */
    private fun editSession(text: String, id: Long, edit: (MutableMap<String, JsonElement>) -> Unit): String {
        val sessions = sessionsOf(text).map { s ->
            if (s["id"] == JsonPrimitive(id)) JsonObject(s.toMutableMap().also(edit)) else s
        }
        return JsonObject(root(text) + ("sessions" to JsonArray(sessions))).toString()
    }

    /** Modifie le segment en [position] du triathlon. */
    private fun editSegment(text: String, position: Int, edit: (MutableMap<String, JsonElement>) -> Unit) =
        editSession(text, tri.id) { s ->
            s["segments"] = JsonArray(
                s.getValue("segments").jsonArray.map { seg ->
                    val obj = seg.jsonObject
                    if (obj["position"] == JsonPrimitive(position)) JsonObject(obj.toMutableMap().also(edit)) else obj
                }
            )
        }

    @Test
    fun `a triathlon round trips identically with its segments, schedules and segment positions`() {
        val text = encode(triContent())
        val exported = sessionsOf(text).single { it["id"] == JsonPrimitive(tri.id) }
        assertEquals(JsonPrimitive("MULTISPORT"), exported["format"])
        assertEquals(5, exported.getValue("segments").jsonArray.size)
        // Format toujours 2 (décision du porteur du 09/12/2026), schéma de la base.
        assertEquals(JsonPrimitive(2), root(text)["formatVersion"])
        assertEquals(JsonPrimitive(schema), root(text)["schemaVersion"])

        val imported = valid(text)
        assertEquals(triContent(), imported)
        val bike = imported.segments.single { it.position == 2 }
        assertEquals(40.0, bike.distanceKm!!, 0.0)
        assertEquals(20, bike.intakeIntervalMin)
        assertEquals(10, bike.hydrationRhythmMin)
        assertEquals(tri.inputsJson, imported.sessions.single { it.id == tri.id }.inputsJson)
        assertEquals(tri.calcDetailsJson, imported.sessions.single { it.id == tri.id }.calcDetailsJson)
        // Le fichier réimporté puis réexporté est le même.
        assertEquals(text, encode(imported))
    }

    @Test
    fun `a single session is exported without any triathlon key, as with schema 9`() {
        val text = encode(triContent())
        val single = sessionsOf(text).single { it["id"] == JsonPrimitive(ride.id) }
        for (key in newKeys) assertFalse(key, key in single)
        single.getValue("items").jsonArray.forEach { assertFalse("segmentPosition" in it.jsonObject) }
        single.getValue("intakes").jsonArray.forEach { assertFalse("segmentPosition" in it.jsonObject) }
        // Même texte qu'un export du schéma 9 d'une base sans triathlon (en-tête mis à part).
        val only = DatabaseContent(
            products = listOf(gel),
            sessions = listOf(ride),
            sessionItems = listOf(item(1, ride.id, gel, null))
        )
        assertEquals(sessionsOf(encode(only, schemaVersion = 9)), sessionsOf(encode(only)))
    }

    @Test
    fun `old files without the triathlon fields are imported as single sessions`() {
        val v9 = encode(DatabaseContent(sessions = listOf(ride)), schemaVersion = 9)
        val imported = valid(v9)
        assertEquals(listOf(ride), imported.sessions)
        assertTrue(imported.segments.isEmpty())

        // Fichier de référence du format 1 (ticket 017).
        val v1 = requireNotNull(javaClass.classLoader?.getResource("backup/export-format1-ticket017.json")).readText()
        val fromV1 = valid(v1)
        assertTrue(fromV1.sessions.isNotEmpty())
        assertTrue(fromV1.sessions.all { it.format == SessionFormat.SINGLE })
        assertTrue(fromV1.segments.isEmpty())
        assertTrue(fromV1.sessionItems.all { it.segmentPosition == null })
        assertTrue(fromV1.intakes.all { it.segmentPosition == null })
    }

    @Test
    fun `a schema 10 file is refused as a newer version by a schema 9 application`() {
        val v10 = encode(triContent(), schemaVersion = 10)
        assertEquals(BackupCheck.Invalid(BackupError.FUTURE_VERSION), decode(v10, supported = 9))
    }

    @Test
    fun `an inconsistent triathlon is refused as a damaged file`() {
        val text = encode(triContent())
        // Séance MULTISPORT sans ses 5 segments.
        assertEquals(
            invalid,
            decode(
                editSession(text, tri.id) { s ->
                    s["segments"] = JsonArray(s.getValue("segments").jsonArray.dropLast(1))
                }
            )
        )
        assertEquals(invalid, decode(editSession(text, tri.id) { it.remove("segments") }))
        // Ordre fixe : course en position 2, transition avec sport, sport inattendu.
        assertEquals(invalid, decode(editSegment(text, 2) { it["sport"] = JsonPrimitive("RUNNING") }))
        assertEquals(invalid, decode(editSegment(text, 1) { it["sport"] = JsonPrimitive("CYCLING") }))
        assertEquals(invalid, decode(editSegment(text, 3) { it["kind"] = JsonPrimitive("SPORT") }))
        // session.sport = sport du vélo.
        assertEquals(invalid, decode(editSession(text, tri.id) { it["sport"] = JsonPrimitive("RUNNING") }))
        // Segments sur une séance simple, ou séance simple marquée MULTISPORT sans segment.
        assertEquals(invalid, decode(editSession(text, tri.id) { it["format"] = JsonPrimitive("SINGLE") }))
        assertEquals(invalid, decode(editSession(text, ride.id) { it["format"] = JsonPrimitive("MULTISPORT") }))
        // Durée négative, intervalle nul.
        assertEquals(invalid, decode(editSegment(text, 4) { it["durationMin"] = JsonPrimitive(-1) }))
        assertEquals(invalid, decode(editSegment(text, 2) { it["intakeIntervalMin"] = JsonPrimitive(0) }))
    }

    @Test
    fun `a segment position must designate a sport segment of a triathlon`() {
        fun withItemPosition(sessionId: Long, position: Int) = encode(
            triContent().let { c ->
                c.copy(
                    sessionItems = c.sessionItems.map {
                        if (it.sessionId == sessionId) it.copy(segmentPosition = position) else it
                    }
                )
            }
        )
        // BUG-214 : un produit sur la natation est refusé (seuls le vélo et la course reçoivent des prises).
        assertEquals(invalid, decode(withItemPosition(tri.id, 0)))
        assertEquals(invalid, decode(withItemPosition(tri.id, 1)))
        assertEquals(invalid, decode(withItemPosition(tri.id, 5)))
        assertEquals(invalid, decode(withItemPosition(ride.id, 2)))
        val intakeOnTransition = encode(
            triContent().let { c ->
                c.copy(
                    intakes = c.intakes.map {
                        if (it.id ==
                            2L
                        ) {
                            it.copy(segmentPosition = 3)
                        } else {
                            it
                        }
                    }
                )
            }
        )
        assertEquals(invalid, decode(intakeOnTransition))
    }

    private val dbs = mutableListOf<FuelDatabase>()

    private fun db() = FuelDatabase.createInMemory(context).also { dbs += it }

    @After
    fun tearDown() = dbs.forEach { it.close() }

    @Test
    fun `a triathlon saved in Room is exported and restored identically on another phone`() = runBlocking {
        val phone = db()
        val sessions = SessionRepository(phone.sessionDao()) { 20_000_000L }
        val gelId = phone.productDao().insert(gel.copy(id = 0))
        val saved = gel.copy(id = gelId)
        val id = sessions.createMultisport(
            tri.copy(id = 0),
            segments(sessionId = 0),
            items = listOf(PlannedItem(gelId, ProductSnapshot.of(saved), 3.0, segmentPosition = 2)),
            intakes = listOf(PlannedIntake(0, TestData.intake(2_400, 25.0).copy(segmentPosition = 2)))
        )
        val before = phone.backupDao().readAll()
        assertEquals(5, before.segments.size)

        val other = db()
        val text = encode(before)
        other.backupDao().replaceAll(valid(text), builtIns = emptyList())
        val after = other.backupDao().readAll()
        assertEquals(
            before.copy(
                segments = before.segments.map {
                    it.copy(id = 0)
                }
            ),
            after.copy(segments = after.segments.map { it.copy(id = 0) })
        )
        assertEquals(segments(id), SessionRepository(other.sessionDao()).segments(id).map { it.copy(id = 0) })
        // Rouvert : même export.
        assertEquals(text, encode(after))
    }

    @Test
    fun `the history filters a triathlon out of cycling and keeps it under triathlon`() = runBlocking {
        val phone = db()
        val sessions = SessionRepository(phone.sessionDao()) { 20_000_000L }
        assertFalse(sessions.hasMultisport().first())
        val rideId = sessions.create(ride.copy(id = 0))
        val triId = sessions.createMultisport(tri.copy(id = 0), segments(sessionId = 0))
        assertTrue(sessions.hasMultisport().first())

        fun ids(sport: Sport?, format: SessionFormat?) =
            runBlocking { sessions.history(sport, nowMs = 20_000_000L, format = format).first().map { it.session.id } }
        assertEquals(listOf(triId, rideId), ids(null, null))
        assertEquals(listOf(rideId), ids(Sport.CYCLING, SessionFormat.SINGLE))
        assertEquals(listOf(triId), ids(null, SessionFormat.MULTISPORT))
    }

    // QA 085-f : compléments de la revue.

    @Test
    fun `a schema 10 file is read by this application and a newer schema is refused`() {
        val v10 = encode(DatabaseContent(sessions = listOf(ride)), schemaVersion = 10)
        assertEquals(listOf(ride), valid(v10).sessions)
        assertEquals(
            BackupCheck.Invalid(BackupError.FUTURE_VERSION),
            decode(encode(triContent(), schemaVersion = schema + 1))
        )
    }

    /** Décision du chef de projet : `null` gardé, l'appli rattache le produit au vélo et la prise par son heure. */
    @Test
    fun `a triathlon item or intake without segment position is accepted`() {
        val c = triContent()
        val text = encode(
            c.copy(
                sessionItems = c.sessionItems.map { it.copy(segmentPosition = null) },
                intakes = c.intakes.map { it.copy(segmentPosition = null) }
            )
        )
        assertTrue(decode(text) is BackupCheck.Valid)
    }

    /** BUG-214 : une prise sur la natation n'est lue par aucun segment des horaires (vélo, course) : invisible. */
    @Test
    fun `an intake on the swim segment is refused`() {
        val c = triContent()
        val text = encode(c.copy(intakes = c.intakes.map { if (it.id == 2L) it.copy(segmentPosition = 0) else it }))
        assertEquals(invalid, decode(text))
    }

    @Test
    fun `a failed restore keeps the previous triathlon intact`() = runBlocking {
        val phone = db()
        phone.backupDao().replaceAll(valid(encode(triContent())), builtIns = emptyList())
        val before = phone.backupDao().readAll()
        assertEquals(5, before.segments.size)
        // Deux segments à la même position : l'index unique fait échouer l'insertion, après le vidage.
        val broken = DatabaseContent(sessions = listOf(tri), segments = segments() + segments().first())
        val failure = runCatching { phone.backupDao().replaceAll(broken, builtIns = emptyList()) }
        assertTrue(failure.isFailure)
        assertEquals(before, phone.backupDao().readAll())
    }
}

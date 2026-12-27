package app.fuel.data.backup

import app.fuel.data.TestData
import app.fuel.data.db.FuelDatabase
import app.fuel.data.db.dao.DatabaseContent
import app.fuel.data.db.entity.FeedbackEntity
import app.fuel.data.db.entity.PlanTemplateEntity
import app.fuel.data.db.entity.PlanTemplateItemEntity
import app.fuel.data.db.entity.ProductEntity
import app.fuel.data.db.entity.ScheduledIntakeEntity
import app.fuel.data.db.entity.SessionItemEntity
import app.fuel.data.model.IntakeStatus
import app.fuel.data.model.ProductAccent
import app.fuel.data.model.ProductIcon
import app.fuel.data.model.ProductSnapshot
import app.fuel.data.model.ProductType
import app.fuel.data.model.SessionStatus
import app.fuel.data.model.Symptom
import app.fuel.data.model.UserProfile
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Format du fichier d'export (ticket 017) : versions, refus des fichiers invalides, aucun secret. Logique pure. */
class BackupFormatTest {
    private val schema = FuelDatabase.SCHEMA_VERSION
    private val gel = ProductEntity(
        id = 10,
        name = "Gel citron",
        type = ProductType.GEL,
        carbsG = 25.0,
        sodiumMg = 50.0,
        isFavorite = true,
        icon = ProductIcon.FLASK,
        accent = ProductAccent.TEAL
    )
    private val snapshotJson = ProductSnapshot.of(gel).toJson()

    private fun content(
        status: SessionStatus = SessionStatus.DONE,
        intakeStatuses: List<IntakeStatus> = listOf(IntakeStatus.TAKEN, IntakeStatus.MISSED)
    ): DatabaseContent {
        val session = TestData.session().copy(
            id = 3,
            status = status,
            startedAt = 1_000_000L,
            endedAt = if (status == SessionStatus.DONE) 5_000_000L else null,
            inputsJson = """{"sport":"CYCLING","durationMin":180,"ifValue":0.7}""",
            paramsJson = """{"engineVersion":1,"cap":120.0}""",
            calcDetailsJson = """[{"step":"kJ/h","value":529.2}]"""
        )
        return DatabaseContent(
            products = listOf(gel),
            templates = listOf(PlanTemplateEntity(1, "Sortie longue", Sport.CYCLING, 180, 42L)),
            templateItems = listOf(PlanTemplateItemEntity(1, 10, 2.0)),
            sessions = listOf(session),
            sessionItems = listOf(SessionItemEntity(7, 3, 10, snapshotJson, 3.0)),
            intakes = intakeStatuses.mapIndexed { i, s ->
                TestData.intake(offsetSec = 1200 * (i + 1), carbsG = 25.0, status = s)
                    .copy(id = 20L + i, sessionId = 3, sessionItemId = 7)
            },
            feedbacks = if (status == SessionStatus.DONE) {
                listOf(FeedbackEntity(3, 4, 3, 2, null, setOf(Symptom.CRAMPS, Symptom.BLOATING), "Chaud", 99L))
            } else {
                emptyList()
            }
        )
    }

    private val profile = UserProfile(
        mainSport = Sport.CYCLING,
        sports = setOf(Sport.CYCLING, Sport.TRAIL),
        ftpW = 210,
        weightKg = 68.5,
        sweatProfile = SweatProfile.HEAVY,
        reminderIntervalMin = 25,
        disclaimerAcceptedVersion = 1,
        intervalsAthleteId = "i123456",
        hydrationRhythmMin = 15,
        sipRemindersEnabled = true
    )

    private fun encode(c: DatabaseContent = content()) = BackupCodec.encode(profile, c, schema, 1_234L)

    private fun valid(text: String): ParsedBackup {
        val check = BackupCodec.decode(text, schema)
        assertTrue("fichier refusé : $check", check is BackupCheck.Valid)
        return (check as BackupCheck.Valid).backup
    }

    private fun error(text: String): BackupError? = (BackupCodec.decode(text, schema) as? BackupCheck.Invalid)?.error

    /** Modifie l'objet racine du fichier. */
    private fun edit(text: String, change: (MutableMap<String, kotlinx.serialization.json.JsonElement>) -> Unit) =
        JsonObject(Json.parseToJsonElement(text).jsonObject.toMutableMap().also(change)).toString()

    @Test
    fun `encode then decode restores exactly the same tables`() {
        val parsed = valid(encode())
        assertEquals(content(), parsed.content)
        assertEquals(BackupSummary(exportedAt = 1_234L, products = 1, templates = 1, sessions = 1), parsed.summary)
    }

    @Test
    fun `the file is readable and versioned (format, format version, schema version)`() {
        val text = encode()
        val root = Json.parseToJsonElement(text).jsonObject
        assertEquals(JsonPrimitive(BACKUP_FORMAT_ID), root["format"])
        assertEquals(JsonPrimitive(BACKUP_FORMAT_VERSION), root["formatVersion"])
        assertEquals(JsonPrimitive(schema), root["schemaVersion"])
        assertTrue("indenté, lisible", text.contains("\n    \"profile\": {"))
        // Colonnes JSON et instantané imbriqués, pas en chaînes échappées ; énumérations par leur nom.
        assertTrue(text.contains("\"ifValue\": 0.7"))
        assertTrue(text.contains("\"icon\": \"FLASK\""))
        assertTrue(text.contains("\"status\": \"TAKEN\""))
        assertFalse(text.contains("\\\""))
    }

    @Test
    fun `no secret nor account identifier in the file, disclaimer kept on the device`() {
        val text = encode()
        assertFalse(text.contains("i123456"))
        assertFalse(text.contains("intervalsAthleteId", ignoreCase = true))
        assertFalse(text.contains("apiKey", ignoreCase = true))
        assertFalse(text.contains("disclaimer", ignoreCase = true))
        val current = UserProfile(disclaimerAcceptedVersion = 2, intervalsAthleteId = "0")
        val restored = valid(text).profile.applyTo(current)
        assertEquals(profile.copy(disclaimerAcceptedVersion = 2, intervalsAthleteId = "0"), restored)
    }

    /** Ticket 086 : le profil de sudation du fichier 017 reste le nom de l'entrée, relu à l'identique. */
    @Test
    fun `sweat profile is exported by name and read back unchanged (ticket 086)`() {
        for (sweat in SweatProfile.entries) {
            val text = BackupCodec.encode(profile.copy(sweatProfile = sweat), content(), schema, 1_234L)
            assertTrue(text.contains("\"sweatProfile\": \"${sweat.name}\""))
            assertEquals(sweat, valid(text).profile.applyTo(UserProfile()).sweatProfile)
        }
    }

    @Test
    fun `plan products setting is exported and imported, off when the file predates it (ticket 081)`() {
        val on = BackupCodec.encode(profile.copy(showPlanProducts = true), content(), schema, 1_234L)
        assertTrue(on.contains("\"showPlanProducts\": true"))
        assertTrue(valid(on).profile.applyTo(UserProfile()).showPlanProducts)

        val off = BackupCodec.encode(profile, content(), schema, 1_234L)
        assertFalse(valid(off).profile.applyTo(UserProfile(showPlanProducts = true)).showPlanProducts)

        // Fichier d'avant le 081 : la clé manque, le réglage revient à « désactivé ».
        val older = edit(on) { root ->
            root["profile"] = JsonObject(root.getValue("profile").jsonObject - "showPlanProducts")
        }
        assertFalse(older.contains("showPlanProducts"))
        assertFalse(valid(older).profile.applyTo(UserProfile(showPlanProducts = true)).showPlanProducts)
    }

    @Test
    fun `trained gut setting is exported and imported, off when the file predates it (ticket 097)`() {
        val on = BackupCodec.encode(profile.copy(trainedGut = true), content(), schema, 1_234L)
        assertTrue(on.contains("\"trainedGut\": true"))
        assertTrue(valid(on).profile.applyTo(UserProfile()).trainedGut)

        val off = BackupCodec.encode(profile, content(), schema, 1_234L)
        assertTrue(off.contains("\"trainedGut\": false"))
        assertFalse(valid(off).profile.applyTo(UserProfile(trainedGut = true)).trainedGut)

        // Fichier d'avant le 097 : la clé manque, le réglage revient à « désactivé », sans changement de version.
        val older = edit(on) { root ->
            root["profile"] = JsonObject(root.getValue("profile").jsonObject - "trainedGut")
        }
        assertFalse(older.contains("trainedGut"))
        assertFalse(valid(older).profile.applyTo(UserProfile(trainedGut = true)).trainedGut)
        assertEquals(
            JsonPrimitive(BACKUP_FORMAT_VERSION),
            Json.parseToJsonElement(on).jsonObject["formatVersion"]
        )
    }

    @Test
    fun `departure reminder setting is exported and imported, on when the file predates it (ticket 126)`() {
        val off = BackupCodec.encode(profile.copy(departureReminderEnabled = false), content(), schema, 1_234L)
        assertTrue(off.contains("\"departureReminderEnabled\": false"))
        assertFalse(valid(off).profile.applyTo(UserProfile()).departureReminderEnabled)

        val on = BackupCodec.encode(profile, content(), schema, 1_234L)
        assertTrue(on.contains("\"departureReminderEnabled\": true"))
        assertTrue(valid(on).profile.applyTo(UserProfile(departureReminderEnabled = false)).departureReminderEnabled)

        // Fichier d'avant le 126 : la clé manque, le réglage revient à « actif » (son défaut), sans changement de version.
        val older = edit(off) { root ->
            root["profile"] = JsonObject(root.getValue("profile").jsonObject - "departureReminderEnabled")
        }
        assertFalse(older.contains("departureReminderEnabled"))
        assertTrue(valid(older).profile.applyTo(UserProfile(departureReminderEnabled = false)).departureReminderEnabled)
        assertEquals(
            JsonPrimitive(BACKUP_FORMAT_VERSION),
            Json.parseToJsonElement(off).jsonObject["formatVersion"]
        )
    }

    @Test
    fun `QA 081 a file from a newer app with an unknown profile setting still imports (no version change)`() {
        // Le 081 ajoute une clé au profil sans changer de version : une version plus ancienne doit ignorer les clés
        // qu'elle ne connaît pas (BackupJson.ignoreUnknownKeys, depuis le 017). Simulé ici par une clé future.
        val newer = edit(BackupCodec.encode(profile.copy(showPlanProducts = true), content(), schema, 1_234L)) { root ->
            root["profile"] = JsonObject(
                root.getValue("profile").jsonObject + ("futureDisplaySetting" to JsonPrimitive(true))
            )
        }
        val parsed = valid(newer)
        assertTrue(parsed.profile.applyTo(UserProfile()).showPlanProducts)
        assertEquals(
            JsonPrimitive(BACKUP_FORMAT_VERSION),
            Json.parseToJsonElement(newer).jsonObject["formatVersion"]
        )
    }

    @Test
    fun `the schema version written matches the latest exported Room schema`() {
        val schemas = File("schemas/app.fuel.data.db.FuelDatabase").listFiles().orEmpty()
            .mapNotNull { it.nameWithoutExtension.toIntOrNull() }
        assertEquals(schemas.max(), FuelDatabase.SCHEMA_VERSION)
    }

    @Test
    fun `not json, not an object or another file is invalid`() {
        assertEquals(BackupError.INVALID, error(""))
        assertEquals(BackupError.INVALID, error("{ pas du json"))
        assertEquals(BackupError.INVALID, error("[1, 2]"))
        assertEquals(BackupError.INVALID, error("""{"name": "autre appli"}"""))
        assertEquals(BackupError.INVALID, error(edit(encode()) { it["format"] = JsonPrimitive("bike.backup") }))
        assertEquals(BackupError.INVALID, error(edit(encode()) { it.remove("formatVersion") }))
        assertEquals(BackupError.INVALID, error(edit(encode()) { it["schemaVersion"] = JsonPrimitive("six") }))
    }

    @Test
    fun `a future format or schema version is reported as such, even with an unknown body`() {
        val future = edit(encode()) { it["formatVersion"] = JsonPrimitive(BACKUP_FORMAT_VERSION + 1) }
        assertEquals(BackupError.FUTURE_VERSION, error(future))
        val newerSchema = edit(encode()) { it["schemaVersion"] = JsonPrimitive(schema + 1) }
        assertEquals(BackupError.FUTURE_VERSION, error(newerSchema))
        val unknownBody = """{"format":"$BACKUP_FORMAT_ID","formatVersion":${BACKUP_FORMAT_VERSION + 1},
            |"schemaVersion":1,"data":{"x":1}}
        """.trimMargin()
        assertEquals(BackupError.FUTURE_VERSION, error(unknownBody))
        // Une version plus ancienne du schéma reste lisible.
        valid(edit(encode()) { it["schemaVersion"] = JsonPrimitive(1) })
    }

    @Test
    fun `missing fields, unknown enum values and broken references are invalid`() {
        val text = encode()
        assertEquals(BackupError.INVALID, error(edit(text) { it.remove("profile") }))
        assertEquals(BackupError.INVALID, error(text.replace("\"type\": \"GEL\"", "\"type\": \"POTION\"")))
        // Ligne de modèle vers un produit absent.
        val orphan = content().copy(products = emptyList(), sessionItems = emptyList(), intakes = emptyList())
        assertEquals(BackupError.INVALID, error(encode(orphan)))
        // Prise rattachée à l'élément d'une autre séance.
        val other = content().copy(intakes = content().intakes.map { it.copy(sessionItemId = 999) })
        assertEquals(BackupError.INVALID, error(encode(other)))
        // Identifiants en double.
        assertEquals(BackupError.INVALID, error(encode(content().copy(products = listOf(gel, gel)))))
        // Note de ressenti hors de son échelle (digestion 1–4, ticket 034).
        val badNote = content().copy(feedbacks = content().feedbacks.map { it.copy(digestion = 5) })
        assertEquals(BackupError.INVALID, error(encode(badNote)))
        // Instantané produit illisible.
        val badSnapshot =
            content().copy(sessionItems = content().sessionItems.map { it.copy(productSnapshotJson = "{}") })
        assertEquals(BackupError.INVALID, error(encode(badSnapshot)))
    }

    @Test
    fun `unknown icon or accent falls back to the type icon and green`() {
        val text = encode().replace("\"icon\": \"FLASK\"", "\"icon\": \"ROCKET\"")
            .replace("\"accent\": \"TEAL\"", "\"accent\": \"PINK\"")
        val product = valid(text).content.products.single()
        assertNull(product.icon)
        assertNull(product.accent)
        assertEquals(ProductIcon.GEL, product.displayIcon)
    }

    @Test
    fun `a running or paused session in the file is imported interrupted, never active`() {
        for (status in listOf(SessionStatus.RUNNING, SessionStatus.PAUSED)) {
            val statuses = listOf(IntakeStatus.TAKEN, IntakeStatus.FIRED, IntakeStatus.PENDING, IntakeStatus.SKIPPED)
            val c = content(status, statuses)
            val paused = if (status == SessionStatus.PAUSED) 2_000_000L else null
            val sessions = c.sessions.map { it.copy(pausedAt = paused, pausedTotalMs = 300_000L) }
            val text = BackupCodec.encode(profile, c.copy(sessions = sessions), schema, exportedAt = 50_000_000L)
            val parsed = valid(text).content
            val session = parsed.sessions.single()
            assertEquals(SessionStatus.ABANDONED, session.status)
            assertNull(session.pausedAt)
            // Fin = début de la pause en cours, sinon fin prévue + pauses terminées (jamais l'heure de l'import).
            assertEquals(paused ?: (1_000_000L + 180 * 60_000L + 300_000L), session.endedAt)
            assertEquals(
                listOf(IntakeStatus.TAKEN, IntakeStatus.MISSED, IntakeStatus.MISSED, IntakeStatus.SKIPPED),
                parsed.intakes.map(ScheduledIntakeEntity::status)
            )
        }
    }

    @Test
    fun `an interrupted session never ends after the export (review minor 3)`() {
        val c = content(SessionStatus.RUNNING)
        // Export 10 min après le départ d'une séance de 3 h : fin bornée à l'heure de l'export.
        val text = BackupCodec.encode(profile, c, schema, exportedAt = 1_600_000L)
        assertEquals(1_600_000L, valid(text).content.sessions.single().endedAt)
    }

    @Test
    fun `negative or impossible values are refused (BUG-040)`() {
        val base = content()
        val cases = mapOf(
            "glucides négatifs" to base.copy(products = listOf(gel.copy(carbsG = -1.0))),
            "sodium négatif" to base.copy(products = listOf(gel.copy(sodiumMg = -1.0))),
            "générique sans clé" to base.copy(products = listOf(gel.copy(isBuiltIn = true, builtInKey = null))),
            "durée nulle" to base.copy(sessions = base.sessions.map { it.copy(durationMin = 0) }),
            "durée de modèle négative" to base.copy(templates = base.templates.map { it.copy(durationMin = -5) }),
            "quantité de modèle négative" to
                base.copy(templateItems = base.templateItems.map { it.copy(quantity = -1.0) }),
            "quantité emportée négative" to base.copy(
                sessionItems = base.sessionItems.map {
                    it.copy(quantity = -2.0)
                }
            ),
            "décalage négatif" to base.copy(intakes = base.intakes.map { it.copy(plannedOffsetSec = -60) }),
            "eau négative" to base.copy(intakes = base.intakes.map { it.copy(waterMl = -100.0) })
        )
        cases.forEach { (label, c) -> assertEquals(label, BackupError.INVALID, error(encode(c))) }
        val profiles = listOf(profile.copy(ftpW = 20), profile.copy(ftpW = 5000), profile.copy(weightKg = -70.0))
        profiles.forEach { p ->
            assertEquals(p.toString(), BackupError.INVALID, error(BackupCodec.encode(p, base, schema, 1L)))
        }
        // Zéros légitimes : produit sans glucides (pastille de sel), prise d'eau seule.
        valid(encode(base.copy(products = listOf(gel.copy(carbsG = 0.0)))))
    }

    @Test
    fun `json columns are embedded then rewritten byte for byte`() {
        val columns = listOf(
            """{"a":1,"b":[1.5,2.0E-4,"x\"y"],"c":{"d":null,"é":"àç"}}""",
            "[]",
            "{}",
            "pas du json",
            "\"chaîne\""
        )
        for (column in columns) {
            with(BackupCodec) { assertEquals(column, embed(column).toColumn()) }
        }
    }

    /** Ticket 034 : le ressenti du fichier porte les 3 nouvelles échelles et l'ancienne digestion. */
    @Test
    fun `feedback is exported with effort, form, digestion and the legacy comfort`() {
        val legacy = FeedbackEntity(3, effort = null, form = 3, digestiveComfortLegacy = 4, createdAt = 5L)
        val text = encode(content().copy(feedbacks = listOf(legacy)))
        val feedback = Json.parseToJsonElement(text).jsonObject["sessions"]!!.jsonArray[0].jsonObject["feedback"]!!
            .jsonObject
        assertEquals(JsonPrimitive(3), feedback["form"])
        assertEquals(JsonPrimitive(4), feedback["digestiveComfortLegacy"])
        assertEquals(JsonNull, feedback["effort"])
        assertEquals(JsonNull, feedback["digestion"])
        assertFalse("aucun ancien nom", "energy" in feedback || "digestiveComfort" in feedback)
        assertEquals(listOf(legacy), valid(text).content.feedbacks)
    }

    /** Ticket 034 (CA6, CA7) : un export au format 1 reste importable, avec la même correspondance que la base. */
    @Test
    fun `a format 1 file is imported with energy as form and the comfort kept as legacy`() {
        val current = Json.parseToJsonElement(encode()).jsonObject
        val session = current["sessions"]!!.jsonArray[0].jsonObject
        val oldFeedback = JsonObject(
            mapOf(
                "energy" to JsonPrimitive(2),
                "digestiveComfort" to JsonPrimitive(5),
                "symptoms" to Json.parseToJsonElement("""["CRAMPS"]"""),
                "comment" to JsonPrimitive("Ancien"),
                "createdAt" to JsonPrimitive(77)
            )
        )
        val v1 = JsonObject(
            current + mapOf(
                "formatVersion" to JsonPrimitive(1),
                "schemaVersion" to JsonPrimitive(6),
                "sessions" to JsonArray(listOf(JsonObject(session + ("feedback" to oldFeedback))))
            )
        ).toString()
        assertEquals(
            listOf(
                FeedbackEntity(
                    sessionId = 3,
                    effort = null,
                    form = 2,
                    digestion = null,
                    digestiveComfortLegacy = 5,
                    symptoms = setOf(Symptom.CRAMPS),
                    comment = "Ancien",
                    createdAt = 77
                )
            ),
            valid(v1).content.feedbacks
        )
        // Format 1 abîmé : énergie hors 1–5, toujours refusée après conversion.
        val bad = v1.replace("\"energy\":2", "\"energy\":6")
        assertEquals(BackupError.INVALID, error(bad))
    }

    @Test
    fun `every feedback scale is bounded at import`() {
        val base = content()
        fun with(change: (FeedbackEntity) -> FeedbackEntity) = base.copy(feedbacks = base.feedbacks.map(change))
        listOf<(FeedbackEntity) -> FeedbackEntity>(
            { it.copy(effort = 0) },
            { it.copy(effort = 6) },
            { it.copy(form = 0) },
            { it.copy(form = 6) },
            { it.copy(digestion = 0) },
            { it.copy(digestion = 5) },
            { it.copy(digestiveComfortLegacy = 6) }
        ).forEachIndexed { i, change -> assertEquals("cas $i", BackupError.INVALID, error(encode(with(change)))) }
        // Bornes incluses, notes absentes acceptées.
        valid(encode(with { it.copy(effort = 5, form = 1, digestion = 4, digestiveComfortLegacy = 1) }))
        valid(encode(with { it.copy(effort = null, form = 2, digestion = null) }))
    }

    /**
     * Ticket 034 (revue) : au format 2, un ressenti entièrement vide est incohérent et refusé. Ticket 099 (BUG-174) :
     * « vide » = ni note, ni symptôme, ni note libre ; un ressenti partiel fait de symptômes ou d'une note est valide.
     */
    @Test
    fun `a format 2 feedback without any information is refused`() {
        val base = content()
        val noRating = base.copy(
            feedbacks = base.feedbacks.map {
                it.copy(effort = null, form = null, digestion = null, digestiveComfortLegacy = null)
            }
        )
        val empty = noRating.copy(feedbacks = noRating.feedbacks.map { it.copy(symptoms = emptySet(), comment = null) })
        assertEquals(BackupError.INVALID, error(encode(empty)))
        // Même refus pour un fichier écrit à la main, sans aucune clé de note, sans symptôme ni note libre.
        val text = encode(base.copy(feedbacks = base.feedbacks.map { it.copy(symptoms = emptySet(), comment = null) }))
            .replace(Regex("\"(effort|form|digestion|digestiveComfortLegacy)\": [0-9]+"), "\"$1\": null")
        assertEquals(BackupError.INVALID, error(text))
        // Une note libre faite d'espaces n'est pas une information.
        assertEquals(
            BackupError.INVALID,
            error(encode(empty.copy(feedbacks = empty.feedbacks.map { it.copy(comment = "   ") })))
        )
        // Ticket 099 : symptômes seuls, ou note libre seule, sont valides.
        valid(encode(noRating.copy(feedbacks = noRating.feedbacks.map { it.copy(comment = null) })))
        valid(encode(noRating.copy(feedbacks = noRating.feedbacks.map { it.copy(symptoms = emptySet()) })))
        // Une seule note suffit (ancien ressenti importé : forme et ancienne digestion seulement).
        valid(encode(base.copy(feedbacks = base.feedbacks.map { it.copy(effort = null, digestion = null) })))
    }
}

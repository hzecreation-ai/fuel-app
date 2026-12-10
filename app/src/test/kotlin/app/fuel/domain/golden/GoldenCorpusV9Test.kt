package app.fuel.domain.golden

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.Sport
import app.fuel.engine.WaterVenue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Non-régression du calcul de séance, corpus figé du moteur v9 (ticket 119) : les cas du corpus v8 recalculés en v9,
 * puis la famille `swim-intake-cap` (plafond par prise de la natation, intervalles imposés).
 *
 * Depuis le moteur v10 (ticket 085-c, même méthode que le corpus v8 au ticket 119) : les cas `DEFAULT` sont rejoués
 * avec les paramètres du moteur v9 (`parameters-v9.json`, [defaultParameters]), comme une séance enregistrée en v9 ; une
 * seule exception, celle déjà admise aux corpus v7 et v8 ([comparedExpected]).
 */
class GoldenCorpusV9Test : GoldenCorpusChecks() {
    override val dir = GoldenResources.DIR_V9
    override val caseCount = CASE_COUNT
    override val sha256 = SHA256
    override val families = GoldenFamilies.ALL_V9
    override val sports = Sport.entries
    override val unreachableErrors = UNREACHABLE_ERRORS
    override val unreachableWarnings = UNREACHABLE_WARNINGS
    override val unreachableAssumptions = UNREACHABLE_ASSUMPTIONS
    override val unreachableSteps = UNREACHABLE_STEPS
    override val defaultParameters = GoldenParameters.V9

    /**
     * **Seule exception** du corpus v9 (ticket 085-c ; même règle que les corpus v7 et v8) : les clés `engineVersion` du
     * résultat et de l'eau / sodium, figées à 9, sont comparées à [ENGINE_VERSION]. Tout le reste du fichier est comparé
     * tel quel. Étendre cette exception à une autre clé est refusé en revue.
     */
    override fun comparedExpected(expected: JsonObject): JsonObject {
        if (expected["engineVersion"] == null) return expected
        val hydration = expected.getValue("hydration").jsonObject
        return JsonObject(
            expected + mapOf(
                "engineVersion" to currentVersion(expected),
                "hydration" to JsonObject(hydration + ("engineVersion" to currentVersion(hydration)))
            )
        )
    }

    private fun currentVersion(o: JsonObject): JsonPrimitive {
        assertEquals(
            "engineVersion figée du corpus v9",
            FROZEN_ENGINE_VERSION,
            o.getValue("engineVersion").jsonPrimitive.int
        )
        return JsonPrimitive(ENGINE_VERSION)
    }

    /** Ticket 085-c : `parameters-v9.json` est le fichier produit sur la base du ticket, jamais modifié. */
    @Test
    fun `the v9 parameters file is the frozen one`() {
        val raw = GoldenParameters.rawJson(GoldenParameters.V9)!!
        assertEquals("empreinte SHA-256 de parameters-v9.json", PARAMETERS_SHA256, GoldenResources.sha256(raw))
        // Natation v9 : plafond par prise présent ; aucun bloc multisport (moteur v10).
        assertTrue("\"maxCarbsPerIntakeGrams\":60.0" in raw)
        assertTrue("multisport" !in raw)
    }

    private val v8 by lazy {
        GoldenResources.lines(GoldenResources.text(GoldenResources.CASES, GoldenResources.DIR_V8))
            .map { GoldenResources.decode(it) }
    }

    /** Les cas v8 du corpus v9 sont ceux du corpus v8 (mêmes identifiants, entrées, paramètres, ordre). */
    @Test
    fun `the v9 corpus starts with the v8 cases, unchanged`() {
        assertEquals(v8.map { it.case }, lines.take(v8.size).map { it.case })
        assertTrue(
            "cas v9 après les cas v8",
            lines.drop(v8.size).all { it.case.family == GoldenFamilies.SWIM_INTAKE_CAP }
        )
    }

    @Test
    fun `every success of the v9 corpus carries engine version 9`() {
        val versions = lines.filter { it.outcome == SUCCESS }.flatMap { line ->
            listOf(line.expected, line.expected.getValue("hydration").jsonObject)
                .map { it.getValue("engineVersion").jsonPrimitive.int }
        }.toSet()
        assertEquals(setOf(FROZEN_ENGINE_VERSION), versions)
        assertTrue("moteur v9 ou suivant", ENGINE_VERSION >= FROZEN_ENGINE_VERSION)
    }

    /**
     * CA8 du 119 : entre le v8 et le v9, seuls changent les résultats de la natation en eau libre avec ravitaillement
     * et prises permises. Le bloc `schedule` (réglages effectifs de l'échéancier) gagne les seuils d'alerte en natation
     * (66 g / 330 mL) : c'est la seule autre différence admise, et seulement en natation.
     */
    @Test
    fun `only swimming with feed support and intakes changes between v8 and v9`() {
        val changed = v8.zip(lines).filter { (before, after) ->
            withV9Version(before.expected) != after.expected
        }
        val outsideSchedule = changed.filter { (before, after) ->
            withV9Version(before.expected) - "schedule" != after.expected - "schedule"
        }
        val unexpected = outsideSchedule.filter { (before, _) ->
            val r = before.case.request
            val withIntakes = before.expected["intakesDuring"] == null
            !(r.sport == Sport.SWIMMING && r.waterVenue == WaterVenue.OPEN_WATER && r.feedSupport && withIntakes)
        }
        assertEquals(
            "résultats changés hors natation avec prises",
            emptyList<String>(),
            unexpected.map {
                it.first.case.id
            }
        )
        val scheduleOnly = changed.filter { it.first.case.request.sport != Sport.SWIMMING }
        assertEquals(
            "réglages de l'échéancier changés à terre",
            emptyList<String>(),
            scheduleOnly.map {
                it.first.case.id
            }
        )
        assertEquals("cas de natation avec prises changés", CHANGED_RESULTS, outsideSchedule.size)
    }

    /** CA5 et CA7 du 119 : les intervalles imposés sont figés, avec l'alerte « grosse prise » et le cas sans arrêt. */
    @Test
    fun `chosen intervals are frozen for the intake cap family`() {
        val chosen = lines.filter { it.case.scheduleIntervalMinutes != null }
        assertTrue(chosen.all { it.case.family == GoldenFamilies.SWIM_INTAKE_CAP })
        assertEquals(7, chosen.size)
        val schedules = chosen.map { it.plan().getValue("chosenInterval").jsonObject }
        assertTrue("LARGE_INTAKE atteint", schedules.any { "LARGE_INTAKE" in it.codes("warnings") })
        assertTrue(
            "aucun arrêt à 40 min (1 h 31, 1 h 34)",
            schedules.any {
                it.getValue("intakes").jsonArray.isEmpty() && "ITEMS_NOT_SCHEDULED" in it.codes("warnings")
            }
        )
        assertTrue(
            "clé absente hors de la famille",
            lines.filter { it.case.family != GoldenFamilies.SWIM_INTAKE_CAP }.none {
                "chosenInterval" in
                    it.planOrEmpty()
            }
        )
    }

    /**
     * CA10 du 119 (BUG-209) : à l'intervalle du sport (cas sans `scheduleIntervalMinutes`), aucun échéancier attendu n'a
     * `LARGE_INTAKE` : le plan proposé reste sous le plafond par arrêt. Les intervalles imposés le gardent (D1.2).
     */
    @Test
    fun `no large intake at the sport interval`() {
        val large = lines.filter { it.case.scheduleIntervalMinutes == null }.filter { line ->
            val schedules = (line.planOrEmpty()["intakes"] as? JsonArray).orEmpty().map { it.jsonObject }
            schedules.any { "LARGE_INTAKE" in it.codes("warnings") }
        }
        assertEquals("LARGE_INTAKE à l'intervalle du sport", emptyList<String>(), large.map { it.case.id })
    }

    private fun GoldenLine.planOrEmpty(): JsonObject = expected["plan"] as? JsonObject ?: JsonObject(emptyMap())

    /** Partie `expected` d'un cas v8 avec `engineVersion` à 9 (seule différence attendue partout). */
    private fun withV9Version(expected: JsonObject): JsonObject {
        if (expected["engineVersion"] == null) return expected
        val hydration = expected.getValue("hydration").jsonObject
        val version = JsonPrimitive(FROZEN_ENGINE_VERSION)
        return JsonObject(
            expected + mapOf(
                "engineVersion" to version,
                "hydration" to JsonObject(hydration + ("engineVersion" to version))
            )
        )
    }

    private companion object {
        /** Nombre de lignes de `cases.jsonl` (à changer avec l'empreinte, sur décision écrite seulement). */
        const val CASE_COUNT = 3_224

        /** Empreinte SHA-256 de `cases.jsonl` (fins de ligne `\n`). */
        const val SHA256 = "5a586c9d9d1815cd0ad54c088f6a51c0a5cfb5ce7bc0d03b418a638a586736b0"

        /** Version du moteur au moment du gel du corpus (ticket 119). */
        const val FROZEN_ENGINE_VERSION = 9

        /** Cas du v8 dont le résultat change en v9 (hors bloc `schedule`), mesurés au ticket 119. */
        const val CHANGED_RESULTS = 186

        /** Empreinte SHA-256 de `parameters-v9.json` (ticket 085-c, produit sur `21db251`, `ENGINE_VERSION = 9`). */
        const val PARAMETERS_SHA256 = "7f382c7efa0c0193851ed2a877c6d5d4594a8c9ed556198cda8594a2b1f56fc5"
    }
}

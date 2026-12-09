package app.fuel.domain.golden

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.Sport
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Non-régression du calcul de séance, corpus figé du moteur v8 (ticket 084-c) : les cas du corpus v7 recalculés en
 * v8 (vélo, course, trail inchangés), puis la natation (familles `swim-*`). Le fichier est comparé tel quel, et les
 * codes de l'eau doivent y être atteints.
 *
 * Depuis le moteur v9 (ticket 119, décision D3 de la fiche) : les cas `DEFAULT` sont rejoués avec les paramètres du
 * moteur v8 (`parameters-v8.json`, [defaultParameters]), comme une séance enregistrée en v8 ; une seule exception,
 * celle déjà admise au corpus v7 ([comparedExpected]).
 */
class GoldenCorpusV8Test : GoldenCorpusChecks() {
    override val dir = GoldenResources.DIR_V8
    override val caseCount = CASE_COUNT
    override val sha256 = SHA256
    override val families = GoldenFamilies.ALL_V8
    override val sports = Sport.entries
    override val unreachableErrors = UNREACHABLE_ERRORS
    override val unreachableWarnings = UNREACHABLE_WARNINGS + V9_ONLY_WARNINGS
    override val unreachableAssumptions = UNREACHABLE_ASSUMPTIONS
    override val unreachableSteps = UNREACHABLE_STEPS + V9_ONLY_STEPS
    override val defaultParameters = GoldenParameters.V8

    /**
     * **Seule exception** du corpus v8 (ticket 119, D3 ; même règle que le corpus v7) : les clés `engineVersion` du
     * résultat et de l'eau / sodium, figées à 8, sont comparées à [ENGINE_VERSION]. Tout le reste du fichier est comparé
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
            "engineVersion figée du corpus v8",
            FROZEN_ENGINE_VERSION,
            o.getValue("engineVersion").jsonPrimitive.int
        )
        return JsonPrimitive(ENGINE_VERSION)
    }

    /** Les cas v7 du corpus v8 sont ceux du corpus v7 (mêmes identifiants, entrées, paramètres, ordre). */
    @Test
    fun `the v8 corpus starts with the v7 cases, unchanged`() {
        val v7 = GoldenResources.lines(GoldenResources.text(GoldenResources.CASES, GoldenResources.DIR))
            .map { GoldenResources.decode(it).case }
        assertEquals(v7, lines.take(v7.size).map { it.case })
        assertTrue("cas v8 après les cas v7", lines.drop(v7.size).all { it.case.family.startsWith("swim-") })
    }

    @Test
    fun `every success of the v8 corpus carries engine version 8`() {
        val versions = lines.filter { it.outcome == SUCCESS }.flatMap { line ->
            listOf(line.expected, line.expected.getValue("hydration").jsonObject)
                .map { it.getValue("engineVersion").jsonPrimitive.int }
        }.toSet()
        assertEquals(setOf(FROZEN_ENGINE_VERSION), versions)
        assertTrue("moteur v8 ou suivant", ENGINE_VERSION >= FROZEN_ENGINE_VERSION)
    }

    /** Ticket 119 (CA10) : `parameters-v8.json` est le fichier produit sur la base du ticket, jamais modifié. */
    @Test
    fun `the v8 parameters file is the frozen one`() {
        val raw = GoldenParameters.rawJson(GoldenParameters.V8)!!
        assertEquals("empreinte SHA-256 de parameters-v8.json", PARAMETERS_SHA256, GoldenResources.sha256(raw))
        // Natation v8 : ses règles, sans plafond par prise (champs du moteur v9 absents du fichier).
        assertTrue("\"SWIMMING\":{" in raw)
        assertTrue("PerIntake" !in raw && "largeIntake" !in raw)
    }

    private companion object {
        /** Nombre de lignes de `cases.jsonl` (à changer avec l'empreinte, sur décision écrite seulement). */
        const val CASE_COUNT = 3_073

        /** Empreinte SHA-256 de `cases.jsonl` (fins de ligne `\n`). */
        const val SHA256 = "c51f9d366f36fba8b004011aa3d6508a99420fd393c658914730df43842ad6aa"

        /** Version du moteur au moment du gel du corpus (ticket 084-c). */
        const val FROZEN_ENGINE_VERSION = 8

        /** Empreinte SHA-256 de `parameters-v8.json` (ticket 119, produit sur `93f9664`). */
        const val PARAMETERS_SHA256 = "4e92827c738465e4b1e18cfbb1b18cf93c8a661b8bb4895ea0b732f7ace7cdd6"
    }
}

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
 * Non-régression des séances simples, corpus figé du moteur v11 (ticket 123) : les cas du corpus v10 recalculés en v11.
 * Le fichier est comparé tel quel, sans exception ; il ne diffère du v10 que par `engineVersion` (le ticket 123 ne
 * change que le triathlon). Le triathlon : `GoldenMultisportCorpusV11Test`.
 *
 * Depuis le moteur v12 (ticket 124, même règle que les corpus v7 à v10) : **seule exception**, les clés `engineVersion`
 * figées à 11 comparées à [ENGINE_VERSION] ([comparedExpected]). Les cas `DEFAULT` sont rejoués avec les paramètres du
 * moteur v11 (`parameters-v11.json`, [defaultParameters]), figés avant le paramètre `multisport.runMaxWaterMlPerHour`
 * (recette PO du ticket 124), comme une séance enregistrée en v11.
 */
class GoldenCorpusV11Test : GoldenCorpusChecks() {
    override val dir = GoldenResources.DIR_V11
    override val caseCount = CASE_COUNT
    override val sha256 = SHA256
    override val families = GoldenFamilies.ALL_V11
    override val sports = Sport.entries
    override val unreachableErrors = UNREACHABLE_ERRORS
    override val unreachableWarnings = UNREACHABLE_WARNINGS
    override val unreachableAssumptions = UNREACHABLE_ASSUMPTIONS
    override val unreachableSteps = UNREACHABLE_STEPS
    override val defaultParameters = GoldenParameters.V11

    /** Seule exception (ticket 124) : `engineVersion` du résultat et de l'eau / sodium, figée à 11. */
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
            "engineVersion figée du corpus v11",
            FROZEN_ENGINE_VERSION,
            o.getValue("engineVersion").jsonPrimitive.int
        )
        return JsonPrimitive(ENGINE_VERSION)
    }

    /** Ticket 124 : `parameters-v11.json` est le fichier produit avant le plafond d'eau de la course, jamais modifié. */
    @Test
    fun `the v11 parameters file is the frozen one`() {
        val raw = GoldenParameters.rawJson(GoldenParameters.V11)!!
        assertEquals("empreinte SHA-256 de parameters-v11.json", PARAMETERS_SHA256, GoldenResources.sha256(raw))
        assertTrue("\"runCarbCapGramsPerHour\":60.0" in raw)
        assertTrue("runMaxWaterMlPerHour" !in raw)
    }

    private val v10 by lazy {
        GoldenResources.lines(GoldenResources.text(GoldenResources.CASES, GoldenResources.DIR_V10))
            .map { GoldenResources.decode(it) }
    }

    /** Les cas du corpus v11 sont ceux du corpus v10 (mêmes identifiants, entrées, paramètres, ordre), sans ajout. */
    @Test
    fun `the v11 corpus is the v10 cases, unchanged`() {
        assertEquals(v10.map { it.case }, lines.map { it.case })
    }

    @Test
    fun `every success of the v11 corpus carries engine version 11`() {
        val versions = lines.filter { it.outcome == SUCCESS }.flatMap { line ->
            listOf(line.expected, line.expected.getValue("hydration").jsonObject)
                .map { it.getValue("engineVersion").jsonPrimitive.int }
        }.toSet()
        assertEquals(setOf(FROZEN_ENGINE_VERSION), versions)
        assertTrue("moteur v11 ou suivant", ENGINE_VERSION >= FROZEN_ENGINE_VERSION)
    }

    /** CA « séances simples inchangées » du 123 : aucune sortie ne change entre v10 et v11, hors `engineVersion`. */
    @Test
    fun `no simple session output changes between v10 and v11`() {
        val changed = v10.zip(lines).filter { (before, after) -> withV11Version(before.expected) != after.expected }
        assertEquals("résultats changés entre v10 et v11", emptyList<String>(), changed.map { it.first.case.id })
    }

    private fun withV11Version(expected: JsonObject): JsonObject {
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
        const val SHA256 = "50b19c60f0bde96149a94a6a296ffc5117a51322053aa1d2c01a3bd0bb823acf"

        /** Version du moteur au moment du gel du corpus (ticket 123). */
        const val FROZEN_ENGINE_VERSION = 11

        /** Empreinte SHA-256 de `parameters-v11.json` (ticket 124, produit sur `c808c99`, commit `cafb4b0`). */
        const val PARAMETERS_SHA256 = "542df026e44400fb014cb4fd640073a5c3f65f74be86f7e18b5e01ae84c9e075"
    }
}

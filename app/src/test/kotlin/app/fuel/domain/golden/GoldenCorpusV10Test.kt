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
 * Non-régression des séances simples, corpus figé du moteur v10 (ticket 085-c) : les cas du corpus v9 recalculés en v10.
 * Le fichier est comparé tel quel, sans exception ; il ne diffère du v9 que par `engineVersion` (séances simples
 * identiques à la v9, ADR 014 § 2). Le triathlon : `GoldenMultisportCorpusV10Test`.
 *
 * Depuis le moteur v11 (ticket 123, même règle que les corpus v7 à v9) : **seule exception**, les clés `engineVersion`
 * figées à 10 comparées à [ENGINE_VERSION] ([comparedExpected]). Aucun paramètre ne change en v11 : les cas `DEFAULT`
 * sont rejoués avec les paramètres actuels, identiques à ceux du v10.
 */
class GoldenCorpusV10Test : GoldenCorpusChecks() {
    override val dir = GoldenResources.DIR_V10
    override val caseCount = CASE_COUNT
    override val sha256 = SHA256
    override val families = GoldenFamilies.ALL_V10
    override val sports = Sport.entries
    override val unreachableErrors = UNREACHABLE_ERRORS
    override val unreachableWarnings = UNREACHABLE_WARNINGS
    override val unreachableAssumptions = UNREACHABLE_ASSUMPTIONS
    override val unreachableSteps = UNREACHABLE_STEPS

    /** Seule exception (ticket 123) : `engineVersion` du résultat et de l'eau / sodium, figée à 10. */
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
            "engineVersion figée du corpus v10",
            FROZEN_ENGINE_VERSION,
            o.getValue("engineVersion").jsonPrimitive.int
        )
        return JsonPrimitive(ENGINE_VERSION)
    }

    private val v9 by lazy {
        GoldenResources.lines(GoldenResources.text(GoldenResources.CASES, GoldenResources.DIR_V9))
            .map { GoldenResources.decode(it) }
    }

    /** Les cas du corpus v10 sont ceux du corpus v9 (mêmes identifiants, entrées, paramètres, ordre), sans ajout. */
    @Test
    fun `the v10 corpus is the v9 cases, unchanged`() {
        assertEquals(v9.map { it.case }, lines.map { it.case })
    }

    @Test
    fun `every success of the v10 corpus carries engine version 10`() {
        val versions = lines.filter { it.outcome == SUCCESS }.flatMap { line ->
            listOf(line.expected, line.expected.getValue("hydration").jsonObject)
                .map { it.getValue("engineVersion").jsonPrimitive.int }
        }.toSet()
        assertEquals(setOf(FROZEN_ENGINE_VERSION), versions)
        assertTrue("moteur v10 ou suivant", ENGINE_VERSION >= FROZEN_ENGINE_VERSION)
    }

    /** CA4 et CA14 du 085-c : aucune sortie des séances simples ne change entre v9 et v10, hors `engineVersion`. */
    @Test
    fun `no simple session output changes between v9 and v10`() {
        val changed = v9.zip(lines).filter { (before, after) -> withV10Version(before.expected) != after.expected }
        assertEquals("résultats changés entre v9 et v10", emptyList<String>(), changed.map { it.first.case.id })
    }

    private fun withV10Version(expected: JsonObject): JsonObject {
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
        const val SHA256 = "ef0fceb9419b9c521c63721a7bd93dd1d4e2da4b3f00b9608c369d407584a63a"

        /** Version du moteur au moment du gel du corpus (ticket 085-c). */
        const val FROZEN_ENGINE_VERSION = 10
    }
}

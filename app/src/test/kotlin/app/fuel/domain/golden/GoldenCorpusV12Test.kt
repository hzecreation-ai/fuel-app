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
 * Non-régression des séances simples, corpus figé du moteur v12 (ticket 124) : les cas du corpus v11 recalculés en v12.
 * Le fichier est comparé tel quel, sans exception ; il ne diffère du v11 que par `engineVersion` (le ticket 124 ne
 * change que le triathlon : marge d'eau partagée). Le triathlon : `GoldenMultisportCorpusV12Test`.
 */
class GoldenCorpusV12Test : GoldenCorpusChecks() {
    override val dir = GoldenResources.DIR_V12
    override val caseCount = CASE_COUNT
    override val sha256 = SHA256
    override val families = GoldenFamilies.ALL_V12
    override val sports = Sport.entries
    override val unreachableErrors = UNREACHABLE_ERRORS
    override val unreachableWarnings = UNREACHABLE_WARNINGS
    override val unreachableAssumptions = UNREACHABLE_ASSUMPTIONS
    override val unreachableSteps = UNREACHABLE_STEPS

    private val v11 by lazy {
        GoldenResources.lines(GoldenResources.text(GoldenResources.CASES, GoldenResources.DIR_V11))
            .map { GoldenResources.decode(it) }
    }

    /** Les cas du corpus v12 sont ceux du corpus v11 (mêmes identifiants, entrées, paramètres, ordre), sans ajout. */
    @Test
    fun `the v12 corpus is the v11 cases, unchanged`() {
        assertEquals(v11.map { it.case }, lines.map { it.case })
    }

    @Test
    fun `every success of the v12 corpus carries engine version 12`() {
        val versions = lines.filter { it.outcome == SUCCESS }.flatMap { line ->
            listOf(line.expected, line.expected.getValue("hydration").jsonObject)
                .map { it.getValue("engineVersion").jsonPrimitive.int }
        }.toSet()
        assertEquals(setOf(FROZEN_ENGINE_VERSION), versions)
        assertTrue("moteur v12 ou suivant", ENGINE_VERSION >= FROZEN_ENGINE_VERSION)
    }

    /** CA « séances simples inchangées » du 124 : aucune sortie ne change entre v11 et v12, hors `engineVersion`. */
    @Test
    fun `no simple session output changes between v11 and v12`() {
        val changed = v11.zip(lines).filter { (before, after) -> withV12Version(before.expected) != after.expected }
        assertEquals("résultats changés entre v11 et v12", emptyList<String>(), changed.map { it.first.case.id })
    }

    private fun withV12Version(expected: JsonObject): JsonObject {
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
        const val SHA256 = "78f70dbaf399be38a5be60ae4dd26b11860a842d7b2e15415d24e133c7dfce87"

        /** Version du moteur au moment du gel du corpus (ticket 124). */
        const val FROZEN_ENGINE_VERSION = 12
    }
}

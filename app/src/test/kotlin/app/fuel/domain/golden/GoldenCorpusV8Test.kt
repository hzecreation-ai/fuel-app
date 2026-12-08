package app.fuel.domain.golden

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.Sport
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Non-régression du calcul de séance, corpus figé du moteur v8 (ticket 084-c) : les cas du corpus v7 recalculés en
 * v8 (vélo, course, trail inchangés), puis la natation (familles `swim-*`). Aucune exception : le fichier est comparé
 * tel quel, et les codes de l'eau doivent y être atteints.
 */
class GoldenCorpusV8Test : GoldenCorpusChecks() {
    override val dir = GoldenResources.DIR_V8
    override val caseCount = CASE_COUNT
    override val sha256 = SHA256
    override val families = GoldenFamilies.ALL_V8
    override val sports = Sport.entries
    override val unreachableErrors = UNREACHABLE_ERRORS
    override val unreachableWarnings = UNREACHABLE_WARNINGS
    override val unreachableAssumptions = UNREACHABLE_ASSUMPTIONS
    override val unreachableSteps = UNREACHABLE_STEPS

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
        assertEquals(setOf(8), versions)
        assertEquals(8, ENGINE_VERSION)
    }

    private companion object {
        /** Nombre de lignes de `cases.jsonl` (à changer avec l'empreinte, sur décision écrite seulement). */
        const val CASE_COUNT = 3_073

        /** Empreinte SHA-256 de `cases.jsonl` (fins de ligne `\n`). */
        const val SHA256 = "c51f9d366f36fba8b004011aa3d6508a99420fd393c658914730df43842ad6aa"
    }
}

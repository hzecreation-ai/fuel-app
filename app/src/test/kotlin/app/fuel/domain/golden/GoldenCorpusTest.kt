package app.fuel.domain.golden

import app.fuel.engine.AssumptionCode
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.InputError
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Non-régression du calcul de séance, corpus figé du moteur v7 (ticket 109, ADR 013 § 3) : vélo, course et trail.
 * Le fichier `golden/engine-v7/cases.jsonl` n'est **jamais** modifié ni régénéré ; depuis le moteur v8 (natation,
 * ticket 084-c), il reste vert avec **une seule** exception nommée, [comparedExpected].
 */
class GoldenCorpusTest : GoldenCorpusChecks() {
    override val dir = GoldenResources.DIR
    override val caseCount = CASE_COUNT
    override val sha256 = SHA256
    override val families = GoldenFamilies.ALL
    override val sports = GoldenCaseFactory.V7_SPORTS
    override val unreachableErrors = UNREACHABLE_ERRORS + V8_ONLY_ERRORS
    override val unreachableWarnings = UNREACHABLE_WARNINGS + V8_ONLY_WARNINGS + V9_ONLY_WARNINGS
    override val unreachableAssumptions = UNREACHABLE_ASSUMPTIONS + V8_ONLY_ASSUMPTIONS
    override val unreachableSteps = UNREACHABLE_STEPS + V8_ONLY_STEPS + V9_ONLY_STEPS

    /**
     * **Seule exception** du corpus v7 (ticket 084-c, CA7, décision D9) : les clés `engineVersion` du résultat et de
     * l'eau / sodium, figées à 7, sont comparées à [ENGINE_VERSION]. Le passage à la version 8 ajoute la natation
     * sans changer aucun chiffre du vélo, de la course et du trail, ce que prouve tout le reste du fichier, comparé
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
            "engineVersion figée du corpus v7",
            FROZEN_ENGINE_VERSION,
            o.getValue("engineVersion").jsonPrimitive.int
        )
        return JsonPrimitive(ENGINE_VERSION)
    }

    /** CA8 du 084-c : la liste des cas v7 de la fabrique est celle du fichier (base du corpus v8). */
    @Test
    fun `the factory still lists the frozen v7 cases`() {
        val factory = GoldenCaseFactory.all()
        assertEquals("nombre de cas v7 de la fabrique", lines.size, factory.size)
        val differences = lines.zip(factory).filter { (line, case) -> line.case != case }.map { (line, case) ->
            "${line.case.id} : fichier ${line.case}, fabrique $case"
        }
        assertTrue(GoldenDiff.message("Cas v7 changés dans GoldenCaseFactory", differences), differences.isEmpty())
    }

    private companion object {
        /** Nombre de lignes de `cases.jsonl` (à changer avec l'empreinte, sur décision écrite seulement). */
        const val CASE_COUNT = 2_553

        /** Empreinte SHA-256 de `cases.jsonl` (fins de ligne `\n`). */
        const val SHA256 = "4417008fb9e595e15866b744bcb4a9f924486a31ca33592c09849e175c2a14e6"

        /** Version du moteur au moment du gel du corpus (ticket 109). */
        const val FROZEN_ENGINE_VERSION = 7

        /** Natation (ticket 084-c) : absente du corpus v7, couverte par le corpus v8 (`GoldenCorpusV8Test`). */
        private const val V8 = "natation, absente du corpus v7 (vélo, course, trail) : couverte par le corpus v8"

        val V8_ONLY_ERRORS: Map<InputError, String> = mapOf(
            InputError.WATER_TEMPERATURE_OUT_OF_RANGE to V8,
            InputError.WATER_CONDITIONS_NOT_ALLOWED to V8,
            InputError.WATER_VENUE_INVALID to V8,
            InputError.FEED_SUPPORT_NOT_ALLOWED to V8
        )

        val V8_ONLY_WARNINGS: Map<WarningCode, String> = mapOf(WarningCode.WARM_WATER to V8)

        val V8_ONLY_ASSUMPTIONS: Map<AssumptionCode, String> = mapOf(
            AssumptionCode.DEFAULT_WATER_TEMPERATURE to V8,
            AssumptionCode.BODY_MASS_USED_IN_WATER to V8
        )

        val V8_ONLY_STEPS: Map<StepId, String> = mapOf(
            StepId.WATER_TEMPERATURE to V8,
            StepId.WATER_SWEAT_RATE to V8,
            StepId.WETSUIT_SWEAT_FLOOR to V8
        )
    }
}

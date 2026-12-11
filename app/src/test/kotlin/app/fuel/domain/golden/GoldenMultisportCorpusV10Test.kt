package app.fuel.domain.golden

import app.fuel.domain.TriathlonPreset
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.multisport.CarbAdjustment
import app.fuel.engine.multisport.MultisportWarning
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Non-régression du triathlon, corpus figé du moteur v10 (ticket 085-c) : `golden/engine-v10/multisport.jsonl`. Chaque
 * cas est recalculé par l'appli (`MultisportRequest.toInput`, `MultisportEngine`, puis composition et échéancier par
 * segment pour le sous-ensemble) et comparé à son résultat figé ; codes égaux dans l'ordre, nombres à 1e-9 près en
 * relatif. Un écart veut dire que le calcul a changé : corriger le code, jamais le fichier.
 *
 * Depuis le moteur v11 (ticket 123), **seules exceptions**, nommées dans [comparedFrozen] et [comparedActual] : la clé
 * `engineVersion` (figée à 10) comparée à [ENGINE_VERSION], comme aux corpus v7 à v10 ; la perte de poids attendue
 * jugée sur le triathlon entier (formule, aucun paramètre ne change, d'où pas de `parameters-v10.json`) :
 * `EXPECTED_LOSS_ABOVE_TARGET` retiré des avertissements d'eau des segments figés, clés `expectedBodyMassLoss` et
 * `hydrationWarnings` du v11 retirées du résultat recalculé. Tout le reste (cibles, eau, sodium, étapes, plans) est
 * comparé tel quel ; le triathlon du v11 est figé dans `golden/engine-v11/multisport.jsonl`.
 *
 * Depuis le moteur v12 (ticket 124, marge d'eau partagée), en plus : l'exception nommée [GoldenSharedWater] (eau et
 * sodium du vélo et de la course, perte cumulée, clés du v12), des deux côtés.
 */
class GoldenMultisportCorpusV10Test {
    private val text: String by lazy { GoldenResources.text(GoldenResources.MULTISPORT_CASES, GoldenResources.DIR_V10) }
    private val rawLines: List<String> by lazy { GoldenResources.lines(text) }
    private val lines: List<GoldenMultisportLine> by lazy { rawLines.map { GoldenMultisportResources.decode(it) } }
    private val successes: List<GoldenMultisportLine> by lazy { lines.filter { it.outcome == "SUCCESS" } }

    @Test
    fun `the triathlon corpus file is the frozen one`() {
        assertEquals("empreinte SHA-256 de multisport.jsonl", SHA256, GoldenResources.sha256(text))
        assertEquals("nombre de cas", CASE_COUNT, rawLines.size)
        assertEquals("identifiants en double", rawLines.size, lines.map { it.case.id }.toSet().size)
    }

    @Test
    fun `every triathlon case gives its frozen result`() {
        val differences = rawLines.zip(lines).flatMap { (raw, line) ->
            val frozenRequest = GoldenResources.json.parseToJsonElement(raw).jsonObject.getValue("request")
            val request = GoldenDiff.diff(
                line.case.id,
                frozenRequest,
                GoldenMultisportResources.requestJson(line.case.request)
            ).map { it.replaceFirst(" : expected", " : request") }
            request +
                GoldenDiff.diff(
                    line.case.id,
                    GoldenSharedWater.withoutSharedWater(comparedFrozen(line.expected)),
                    GoldenSharedWater.withoutSharedWater(comparedActual(GoldenMultisportSnapshot.of(line.case)))
                )
        }
        if (differences.isNotEmpty()) {
            fail(GoldenDiff.message("Corpus figé du triathlon : le calcul a changé", differences))
        }
    }

    @Test
    fun `the corpus covers every family, preset, rule and warning`() {
        assertEquals(GoldenFamilies.MULTISPORT, lines.map { it.case.family }.distinct())
        assertEquals(
            TriathlonPreset.entries.toSet(),
            lines.mapNotNull { it.case.request.preset }.toSet()
        )
        val adjustments = successes.flatMap { line -> line.segments().flatMap { it.codes("adjustments") } }.toSet()
        // Plafond total : inatteignable avec les paramètres livrés (natation à 0 g, rattrapage sous le plafond du vélo,
        // table non décroissante) ; couvert par `MultisportTotalCapTest` avec un plafond abaissé.
        val unreachable = setOf(CarbAdjustment.TOTAL_CAP.name)
        assertEquals(CarbAdjustment.entries.map { it.name }.toSet() - unreachable, adjustments)
        val warnings = successes.flatMap { it.expected.codes("warnings") }.toSet()
        assertEquals(MultisportWarning.entries.map { it.name }.toSet(), warnings)
        assertEquals(
            setOf(true, false),
            successes.map { it.expected.getValue("shortFormat").jsonPrimitive.boolean }.toSet()
        )
        assertTrue("saisies refusées", lines.count { it.outcome == "INVALID" } >= 10)
        val withPlan = successes.filter { it.case.composition }.flatMap { it.segments() }.count { "plan" in it }
        assertTrue("au moins 200 plans de segment ($withPlan)", withPlan >= 200)
    }

    /** Règles du 085-c vérifiées sur chaque succès du fichier (indépendamment du code de production). */
    @Test
    fun `the frozen results respect the triathlon rules`() {
        val violations = successes.flatMap { line ->
            val id = line.case.id
            val (swim, bike, run) = line.segments()
            val short = line.expected.getValue("shortFormat").jsonPrimitive.boolean
            val (deficit, added, dropped) = line.expected.numbers("catchUp")
            val capGrams = line.expected.numbers("totalCarbsCap")[1]
            val totals = line.expected.getValue("totals").jsonObject
            listOfNotNull(
                "$id : natation avec glucides".takeIf { swim.carbs("targetGramsPerHour") != 0.0 },
                "$id : natation avec eau".takeIf { swim.water("waterMlPerHour") != 0.0 },
                "$id : vélo au-dessus de son plafond".takeIf {
                    bike.carbs("targetGramsPerHour") > bike.softCap() + EPS
                },
                "$id : rattrapage > déficit".takeIf { added > deficit + EPS },
                "$id : surplus faux".takeIf { kotlin.math.abs(deficit - added - dropped) > EPS },
                "$id : total > plafond".takeIf { totals.getValue("carbsGrams").jsonPrimitive.double > capGrams + EPS },
                "$id : fenêtres du vélo".takeIf {
                    val schedule = bike.getValue("schedule").jsonObject
                    schedule.getValue("noCarbFirstMinutes").jsonPrimitive.double != 15.0 ||
                        schedule.getValue("noCarbLastMinutes").jsonPrimitive.double != 0.0
                },
                "$id : course au-dessus de son plafond du triathlon".takeIf {
                    val runCap = if (line.case.request.conditions.trainedGut) 90.0 else 60.0
                    run.carbs("targetGramsPerHour") > runCap + EPS
                },
                // BUG-211 : « plafonné » et son avertissement suivent la cible finale du segment.
                "$id : capped incohérent".takeIf {
                    listOf(bike, run).any { s ->
                        val values = s.getValue("carbs").jsonObject
                        val target = values.getValue("targetGramsPerHour").jsonPrimitive.double
                        val raw = values.getValue("rawTargetGramsPerHour").jsonPrimitive.double
                        val capped = values.getValue("capped").jsonPrimitive.boolean
                        val expected = target > 0.0 && target < raw - EPS
                        capped != expected || ("CAPPED_AT_SOFT_CAP" in values.codes("warnings")) != capped
                    }
                },
                "$id : format court hors 30–60".takeIf {
                    short && listOf(bike, run).any { s ->
                        val t = s.carbs("targetGramsPerHour")
                        t != 0.0 && (t < 30.0 - EPS || t > 60.0 + EPS)
                    }
                },
                "$id : avertissement surplus".takeIf {
                    (MultisportWarning.CATCH_UP_SURPLUS_DROPPED.name in line.expected.codes("warnings")) !=
                        (dropped > 10.0)
                }
            )
        }
        assertEquals(emptyList<String>(), violations)
    }

    /**
     * Ticket 123 : la règle retirée des segments était « avertissement du segment ⇔ perte du segment > 2 % » ; vérifiée
     * sur le fichier figé, elle borne l'exception de [comparedFrozen] à ce seul code.
     */
    @Test
    fun `the frozen segment loss warnings are exactly the per-segment rule removed by v11`() {
        val violations = successes.flatMap { line ->
            line.segments().filter { segment ->
                val hydration = segment.getValue("hydration").jsonObject
                val percent = hydration.getValue("expectedBodyMassLossPercent").jsonPrimitive.double
                val warned = "EXPECTED_LOSS_ABOVE_TARGET" in hydration.codes("warnings")
                segment.getValue("leg").jsonPrimitive.content != "SWIM" && warned != (percent > 2.0 + EPS)
            }.map { line.case.id }
        }
        assertEquals(emptyList<String>(), violations)
        assertTrue(
            "le fichier figé contient des avertissements de segment",
            successes.any { line -> line.segments().any { "EXPECTED_LOSS_ABOVE_TARGET" in it.hydrationCodes() } }
        )
    }

    /** Exceptions du moteur v11 sur le résultat figé : `engineVersion` (10) et perte attendue des segments. */
    private fun comparedFrozen(expected: JsonObject): JsonObject {
        if (expected["engineVersion"] == null) return expected
        assertEquals(
            "engineVersion figée du corpus v10",
            FROZEN_ENGINE_VERSION,
            expected.getValue("engineVersion").jsonPrimitive.int
        )
        val segments = expected.getValue("segments").jsonArray.map { element ->
            val segment = element.jsonObject
            val hydration = segment.getValue("hydration").jsonObject
            val warnings =
                JsonArray(hydration.getValue("warnings").jsonArray.filter { it.jsonPrimitive.content != LOSS })
            JsonObject(segment + ("hydration" to JsonObject(hydration + ("warnings" to warnings))))
        }
        return JsonObject(
            expected + mapOf("engineVersion" to JsonPrimitive(ENGINE_VERSION), "segments" to JsonArray(segments))
        )
    }

    /** Résultat recalculé en v11 sans ses clés propres (perte cumulée du ticket 123). */
    private fun comparedActual(actual: JsonObject): JsonObject =
        JsonObject(actual - "expectedBodyMassLoss" - "hydrationWarnings")

    private fun JsonObject.hydrationCodes(): List<String> = getValue("hydration").jsonObject.codes("warnings")

    private val GoldenMultisportLine.outcome: String get() = expected.getValue("outcome").jsonPrimitive.content

    private fun GoldenMultisportLine.segments(): List<JsonObject> =
        expected.getValue("segments").jsonArray.map { it.jsonObject }

    private fun JsonObject.codes(key: String): List<String> =
        (get(key) as? JsonArray).orEmpty().map { it.jsonPrimitive.content }

    private fun JsonObject.numbers(key: String): List<Double> = getValue(key).jsonArray.map { it.jsonPrimitive.double }

    private fun JsonObject.carbs(key: String) = getValue("carbs").jsonObject.getValue(key).jsonPrimitive.double

    private fun JsonObject.water(key: String) = getValue("hydration").jsonObject.getValue(key).jsonPrimitive.double

    private fun JsonObject.softCap(): Double = getValue("carbs").jsonObject.getValue("steps").jsonArray
        .first { it.jsonArray[0].jsonPrimitive.content == "SOFT_CAP" }.jsonArray[1].jsonPrimitive.double

    private companion object {
        /** Nombre de lignes de `multisport.jsonl` (à changer avec l'empreinte, sur décision écrite seulement). */
        const val CASE_COUNT = 250

        /** Empreinte SHA-256 de `multisport.jsonl` (fins de ligne `\n`). */
        const val SHA256 = "65aed977dc479f893625b58274c3d15c8405d1909fabdcbb0311c4a78838165c"

        const val EPS = 1e-9

        /** Version du moteur au moment du gel du corpus (ticket 085-c). */
        const val FROZEN_ENGINE_VERSION = 10

        const val LOSS = "EXPECTED_LOSS_ABOVE_TARGET"
    }
}

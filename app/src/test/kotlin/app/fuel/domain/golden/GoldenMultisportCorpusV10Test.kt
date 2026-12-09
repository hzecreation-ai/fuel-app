package app.fuel.domain.golden

import app.fuel.domain.TriathlonPreset
import app.fuel.engine.multisport.CarbAdjustment
import app.fuel.engine.multisport.MultisportWarning
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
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
 * segment pour le sous-ensemble) et comparé à son résultat figé, **sans exception** ; codes égaux dans l'ordre, nombres à
 * 1e-9 près en relatif. Un écart veut dire que le calcul a changé : corriger le code, jamais le fichier.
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
            request + GoldenDiff.diff(line.case.id, line.expected, GoldenMultisportSnapshot.of(line.case))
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
        const val SHA256 = "8ce164c962e4a492a9e98b03719d9d8d665de7adea23995c67a93ce1bd73a5dc"

        const val EPS = 1e-9
    }
}

package app.fuel.domain.golden

import app.fuel.domain.TriathlonPreset
import app.fuel.engine.multisport.CarbAdjustment
import app.fuel.engine.multisport.MultisportWarning
import kotlin.math.abs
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
 * Non-régression du triathlon, corpus figé du moteur v12 (ticket 124, marge d'eau de 2 % partagée sur tout le
 * triathlon) : `golden/engine-v12/multisport.jsonl`, les cas du v11 dans le même ordre. Chaque cas est recalculé par
 * l'appli (`MultisportRequest.toInput`, `MultisportEngine`, puis composition et échéancier par segment pour le
 * sous-ensemble) et comparé à son résultat figé, **sans exception** ; codes égaux dans l'ordre, nombres à 1e-9 près en
 * relatif. Un écart veut dire que le calcul a changé : corriger le code, jamais le fichier.
 *
 * Chaque ligne porte `waterBeforeSharingMlPerHour` (eau du vélo et de la course calculés seuls, celle du v11) à côté
 * de l'eau des segments (après le partage) : l'effet du ticket se lit cas par cas.
 */
class GoldenMultisportCorpusV12Test {
    private val text: String by lazy { GoldenResources.text(GoldenResources.MULTISPORT_CASES, GoldenResources.DIR_V12) }
    private val rawLines: List<String> by lazy { GoldenResources.lines(text) }
    private val lines: List<GoldenMultisportLine> by lazy { rawLines.map { GoldenMultisportResources.decode(it) } }
    private val successes: List<GoldenMultisportLine> by lazy { lines.filter { it.outcome == "SUCCESS" } }
    private val v11: List<GoldenMultisportLine> by lazy {
        GoldenResources.lines(GoldenResources.text(GoldenResources.MULTISPORT_CASES, GoldenResources.DIR_V11))
            .map { GoldenMultisportResources.decode(it) }
    }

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
        assertEquals(GoldenFamilies.MULTISPORT_V12, lines.map { it.case.family }.distinct())
        assertEquals(TriathlonPreset.entries.toSet(), lines.mapNotNull { it.case.request.preset }.toSet())
        val adjustments = successes.flatMap { line -> line.segments().flatMap { it.codes("adjustments") } }.toSet()
        // Plafond total : inatteignable avec les paramètres livrés ; couvert par `MultisportTotalCapTest`.
        val unreachable = setOf(CarbAdjustment.TOTAL_CAP.name)
        assertEquals(CarbAdjustment.entries.map { it.name }.toSet() - unreachable, adjustments)
        val warnings = successes.flatMap { it.expected.codes("warnings") }.toSet()
        assertEquals(MultisportWarning.entries.map { it.name }.toSet(), warnings)
        assertEquals(
            setOf(listOf(LOSS), emptyList()),
            successes.map { it.expected.codes("hydrationWarnings") }.toSet()
        )
        // Ticket 124 : reste partagé positif et nul (natation + transitions au-delà de 2 %), eau au plafond lié à la
        // sueur après le partage, et cas à 2 % pile sans avertissement.
        assertTrue("reste > 0", successes.any { margin(it, "remainingMl") > 0.0 })
        assertTrue("reste ≤ 0", successes.any { margin(it, "remainingMl") <= 0.0 })
        // Recette PO : eau de la course reportée sur le vélo, en partie et au-delà de la part du vélo (part à 0).
        assertTrue("report vers le vélo", successes.any { margin(it, "movedToBikeMl") > 0.0 })
        assertTrue(
            "report plus grand que la part du vélo",
            successes.any { margin(it, "movedToBikeMl") > margin(it, "bikeShareMl") && margin(it, "bikeMl") == 0.0 }
        )
        assertTrue("course sous le plafond, rien reporté", successes.any { margin(it, "movedToBikeMl") == 0.0 })
        assertTrue(
            "eau limitée par la sueur après le partage",
            successes.any { line -> line.legs().any { "WATER_LIMITED_BY_SWEAT_LOSS" in it.hydrationCodes() } }
        )
        assertTrue(
            "cumul à 2 % pile, sans avertissement",
            successes.count {
                abs(loss(it, "percent") - TARGET) < 1e-9 &&
                    it.expected.codes("hydrationWarnings").isEmpty()
            } >=
                10
        )
        assertTrue("saisies refusées", lines.count { it.outcome == "INVALID" } >= 10)
        val withPlan = successes.filter { it.case.composition }.flatMap { it.segments() }.count { "plan" in it }
        assertTrue("au moins 200 plans de segment ($withPlan)", withPlan >= 200)
    }

    /** Règles du 085-c, du 123 et du 124 vérifiées sur chaque succès du fichier (indépendamment du code de production). */
    @Test
    fun `the frozen results respect the triathlon rules`() {
        val violations = successes.flatMap { line ->
            val id = line.case.id
            val (swim, bike, run) = line.segments()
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
                "$id : surplus faux".takeIf { abs(deficit - added - dropped) > EPS },
                "$id : total > plafond".takeIf { totals.getValue("carbsGrams").jsonPrimitive.double > capGrams + EPS },
                // Ticket 124 : le plafond de la course du triathlon reste appliqué après le partage.
                "$id : course au-dessus de son plafond du triathlon".takeIf {
                    val runCap = if (line.case.request.conditions.trainedGut) 90.0 else 60.0
                    run.carbs("targetGramsPerHour") > runCap + EPS
                },
                "$id : perte cumulée".takeIf { abs(cumulativePercent(line) - loss(line, "percent")) > 1e-9 },
                "$id : avertissement de perte".takeIf {
                    val above = cumulativePercent(line) > TARGET + EPS
                    line.expected.codes("hydrationWarnings") != listOfNotNull(LOSS.takeIf { above })
                },
                "$id : avertissement de perte sur un segment".takeIf {
                    listOf(swim, bike, run).any { LOSS in it.hydrationCodes() }
                },
                "$id : marge du triathlon".takeIf { marginViolations(line).isNotEmpty() },
                "$id : garde-fous de l'eau".takeIf {
                    listOf(bike, run).any { s ->
                        s.water("waterMlPerHour") > 0.8 * s.water("sweatRateMlPerHour") + EPS ||
                            s.water("waterMlPerHour") > 1_200.0 + EPS
                    } || totals.getValue("waterMl").jsonPrimitive.double >=
                        listOf(bike, run).sumOf { it.water("sweatRateMlPerHour") * it.hours() }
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
     * Ticket 124 : les cas du v11 sont repris tels quels (mêmes identifiants, entrées, ordre) ; hors `engineVersion`,
     * leurs résultats ne changent que par l'eau et le sodium du vélo et de la course, la perte cumulée et les clés du
     * v12 (exception nommée [GoldenSharedWater], la même que pour le rejeu des corpus v10 et v11).
     */
    @Test
    fun `the v11 triathlon cases are kept and only the water of bike and run moves`() {
        assertEquals(v11.map { it.case }, lines.map { it.case })
        val differences = v11.zip(lines).flatMap { (before, after) ->
            GoldenDiff.diff(
                before.case.id,
                GoldenSharedWater.withoutSharedWater(GoldenSharedWater.withCurrentVersion(before.expected, 11)),
                GoldenSharedWater.withoutSharedWater(after.expected)
            )
        }
        assertEquals(emptyList<String>(), differences)
    }

    /** L'eau « avant le partage » de chaque ligne est exactement celle du vélo et de la course du corpus v11. */
    @Test
    fun `the water before sharing is the v11 water of bike and run`() {
        val violations = v11.zip(lines).filter { (_, after) -> after.outcome == "SUCCESS" }.flatMap { (before, after) ->
            val frozen = before.segments().drop(1).map { it.water("waterMlPerHour") }
            val read = after.expected.numbers("waterBeforeSharingMlPerHour")
            frozen.zip(read).filter { (a, b) -> abs(a - b) > 1e-9 * maxOf(1.0, abs(a)) }.map { after.case.id }
        }
        assertEquals(emptyList<String>(), violations)
    }

    /**
     * Marge recalculée ici depuis le fichier : 2 % du poids − natation − transitions (au débit du segment suivant) ;
     * reste partagé au prorata de la sueur du vélo et de la course, 0 s'il est ≤ 0 ; part = étape
     * `ALLOWED_FLUID_DEFICIT` du segment.
     */
    private fun marginViolations(line: GoldenMultisportLine): List<String> {
        val (swim, bike, run) = line.segments()
        val m = line.expected.getValue("sharedFluidDeficit").jsonObject
        fun v(key: String) = m.getValue(key).jsonPrimitive.double
        val t1 = line.expected.getValue("t1Minutes").jsonPrimitive.double
        val t2 = line.expected.getValue("t2Minutes").jsonPrimitive.double
        val allowed = TARGET / 100.0 * loss(line, "bodyMassKg") * 1_000.0
        val swimMl = swim.water("sweatRateMlPerHour") * swim.hours()
        val transitions = bike.water("sweatRateMlPerHour") * t1 / 60.0 + run.water("sweatRateMlPerHour") * t2 / 60.0
        val remaining = allowed - swimMl - transitions
        val bikeSweat = bike.water("sweatRateMlPerHour") * bike.hours()
        val runSweat = run.water("sweatRateMlPerHour") * run.hours()
        val shared = maxOf(0.0, remaining)
        val bikeShare = shared * bikeSweat / (bikeSweat + runSweat)
        val runShare = shared * runSweat / (bikeSweat + runSweat)
        // Recette PO du ticket 124 : eau de la course ≤ 800 mL/h ; l'eau retirée (movedToBikeMl) baisse la part du vélo.
        val cap = v("runWaterCapMlPerHour")
        val moved = v("movedToBikeMl")
        val expected = mapOf(
            "allowedMl" to allowed,
            "swimMl" to swimMl,
            "transitionsMl" to transitions,
            "remainingMl" to remaining,
            "bikeShareMl" to bikeShare,
            "runShareMl" to runShare,
            "runWaterCapMlPerHour" to RUN_WATER_CAP,
            "bikeMl" to maxOf(0.0, bikeShare - moved),
            "runMl" to if (moved > 0.0) (run.water("sweatRateMlPerHour") - cap) * run.hours() else runShare
        )
        val steps = mapOf(
            "bikeMl" to bike.hydrationStep("ALLOWED_FLUID_DEFICIT"),
            "runMl" to run.hydrationStep("ALLOWED_FLUID_DEFICIT")
        )
        return expected.filter { (k, x) -> abs(v(k) - x) > 1e-6 }.keys.toList() +
            steps.filter { (k, x) -> abs(v(k) - x) > 1e-6 }.keys.map { "étape $it" } +
            listOfNotNull(
                "eau de la course > plafond".takeIf { run.water("waterMlPerHour") > cap + 1e-6 },
                "report négatif".takeIf { moved < 0.0 }
            )
    }

    private fun cumulativePercent(line: GoldenMultisportLine): Double {
        val (swim, bike, run) = line.segments()
        fun segmentMl(s: JsonObject) = (s.water("sweatRateMlPerHour") - s.water("waterMlPerHour")) * s.hours()
        val t1 = line.expected.getValue("t1Minutes").jsonPrimitive.double
        val t2 = line.expected.getValue("t2Minutes").jsonPrimitive.double
        val total = segmentMl(swim) + bike.water("sweatRateMlPerHour") * t1 / 60.0 + segmentMl(bike) +
            run.water("sweatRateMlPerHour") * t2 / 60.0 + segmentMl(run)
        return total / (loss(line, "bodyMassKg") * 1_000.0) * 100.0
    }

    private fun loss(line: GoldenMultisportLine, key: String): Double =
        line.expected.getValue("expectedBodyMassLoss").jsonObject.getValue(key).jsonPrimitive.double

    private fun margin(line: GoldenMultisportLine, key: String): Double =
        line.expected.getValue("sharedFluidDeficit").jsonObject.getValue(key).jsonPrimitive.double

    private val GoldenMultisportLine.outcome: String get() = expected.getValue("outcome").jsonPrimitive.content

    private fun GoldenMultisportLine.segments(): List<JsonObject> =
        expected.getValue("segments").jsonArray.map { it.jsonObject }

    private fun GoldenMultisportLine.legs(): List<JsonObject> = segments().drop(1)

    private fun JsonObject.codes(key: String): List<String> =
        (get(key) as? JsonArray).orEmpty().map { it.jsonPrimitive.content }

    private fun JsonObject.hydrationCodes(): List<String> = getValue("hydration").jsonObject.codes("warnings")

    private fun JsonObject.hours(): Double = getValue("durationMinutes").jsonPrimitive.double / 60.0

    private fun JsonObject.numbers(key: String): List<Double> = getValue(key).jsonArray.map { it.jsonPrimitive.double }

    private fun JsonObject.carbs(key: String) = getValue("carbs").jsonObject.getValue(key).jsonPrimitive.double

    private fun JsonObject.water(key: String) = getValue("hydration").jsonObject.getValue(key).jsonPrimitive.double

    private fun JsonObject.hydrationStep(id: String): Double = getValue("hydration").jsonObject.getValue("steps")
        .jsonArray.first { it.jsonArray[0].jsonPrimitive.content == id }.jsonArray[1].jsonPrimitive.double

    private fun JsonObject.softCap(): Double = getValue("carbs").jsonObject.getValue("steps").jsonArray
        .first { it.jsonArray[0].jsonPrimitive.content == "SOFT_CAP" }.jsonArray[1].jsonPrimitive.double

    private companion object {
        /** Nombre de lignes de `multisport.jsonl` (à changer avec l'empreinte, sur décision écrite seulement). */
        const val CASE_COUNT = 285

        /** Empreinte SHA-256 de `multisport.jsonl` (fins de ligne `\n`). */
        const val SHA256 = "42ccda0c973c851d8dbfe0aaab6fbb9a1192f3838af771b95ed8f81ac38a902b"

        const val EPS = 1e-9

        /** Seuil de perte (2 %, `hydration.allowedBodyMassLossFraction` des paramètres livrés). */
        const val TARGET = 2.0

        /** Plafond d'eau de la course du triathlon (`multisport.runMaxWaterMlPerHour`, recette PO du ticket 124). */
        const val RUN_WATER_CAP = 800.0

        const val LOSS = "EXPECTED_LOSS_ABOVE_TARGET"
    }
}

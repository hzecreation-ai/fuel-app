package app.fuel.domain.golden

import app.fuel.data.model.IntensityMode
import app.fuel.engine.AssumptionCode
import app.fuel.engine.InputError
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.feature.fueling.TargetsSource
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Vérifications communes aux corpus figés (ticket 109, étendues au ticket 084-c) : chaque cas de `cases.jsonl` est
 * recalculé par l'appli (`SessionCalculator`, `SessionTargets`, composition et échéancier pour le sous-ensemble) et
 * comparé à son résultat figé — codes égaux dans l'ordre, nombres à 1e-9 près en relatif. JUnit pur.
 *
 * Lire un échec : chaque ligne donne `id du cas : chemin du champ : attendu …, obtenu …` (tous les écarts, 50 lignes
 * au plus, avec le total). Un écart veut dire que le calcul a changé : corriger le code, **jamais** le fichier. Une
 * régénération exige une décision écrite (fiche de ticket, ADR si le calcul change volontairement) ; voir
 * [GoldenCorpusGenerator] et le README de chaque dossier `golden/engine-vN`.
 */
abstract class GoldenCorpusChecks {
    /** Dossier du corpus (`golden/engine-vN`). */
    protected abstract val dir: String

    /** Nombre de lignes de `cases.jsonl` (à changer avec l'empreinte, sur décision écrite seulement). */
    protected abstract val caseCount: Int

    /** Empreinte SHA-256 de `cases.jsonl` (fins de ligne `\n`). */
    protected abstract val sha256: String

    /** Familles attendues, dans l'ordre du fichier. */
    protected abstract val families: List<String>

    /** Sports dont chaque mode de saisie doit avoir au moins un succès. */
    protected abstract val sports: List<Sport>

    protected abstract val unreachableErrors: Map<InputError, String>
    protected abstract val unreachableWarnings: Map<WarningCode, String>
    protected abstract val unreachableAssumptions: Map<AssumptionCode, String>
    protected abstract val unreachableSteps: Map<StepId, String>

    /**
     * Jeu de paramètres des cas `DEFAULT` : le moteur actuel, sauf pour un corpus rejoué avec les paramètres de sa
     * version (corpus v8 : `parameters-v8.json`, ticket 119).
     */
    protected open val defaultParameters: String = GoldenParameters.DEFAULT

    /**
     * Partie `expected` telle que comparée : le fichier lui-même, sauf exception **nommée** d'un corpus (voir le
     * corpus v7). Par défaut, aucune.
     */
    protected open fun comparedExpected(expected: JsonObject): JsonObject = expected

    private val text by lazy { GoldenResources.text(GoldenResources.CASES, dir) }
    private val rawLines by lazy { GoldenResources.lines(text) }
    protected val lines: List<GoldenLine> by lazy { rawLines.map { GoldenResources.decode(it) } }

    @Test
    fun `the corpus file is the frozen one`() {
        assertEquals("empreinte SHA-256 de $dir/${GoldenResources.CASES}", sha256, GoldenResources.sha256(text))
        assertEquals("nombre de cas de $dir/${GoldenResources.CASES}", caseCount, rawLines.size)
        assertEquals("identifiants en double", rawLines.size, lines.map { it.case.id }.toSet().size)
    }

    @Test
    fun `every case gives its frozen result`() {
        assertEquals("nombre de cas lus", caseCount, lines.size)
        val byCase = rawLines.zip(lines).map { (raw, line) ->
            val case = line.case
            // Le format d'enregistrement de l'entrée ne change pas (inputsJson, formatVersion 1).
            val frozenRequest = GoldenResources.rawRequest(raw)
            val request = GoldenDiff.diff(case.id, frozenRequest, GoldenResources.requestJson(case.request))
                .map { it.replaceFirst(" : expected", " : request") }
            val snapshot = GoldenSnapshot.of(case, defaultParameters)
            case to request + GoldenDiff.diff(case.id, comparedExpected(line.expected), snapshot)
        }.filter { (_, differences) -> differences.isNotEmpty() }
        if (byCase.isNotEmpty()) {
            val families = byCase.groupingBy { (case, _) -> case.family }.eachCount()
            fail(
                GoldenDiff.message(
                    "Corpus figé $dir : le calcul a changé ; cas en écart par famille $families",
                    byCase.flatMap { it.second }
                )
            )
        }
    }

    /**
     * Revue + QA du 109 : le corpus n'a aucun parcours hors du trail. Or `SessionCalculator` ne transmet un parcours
     * au moteur que si le sport l'accepte (`supportsCourseEstimate`), filtre que le ticket 110 déplace. Chaque cas
     * d'un autre sport, rejoué avec un parcours (12 km, 800 m D+), doit donner son résultat figé à l'identique.
     */
    @Test
    fun `a course is ignored outside the sports that estimate a duration from it`() {
        val replayed = lines.filter { line ->
            val request = line.case.request
            !request.sport.supportsCourseEstimate && request.distanceKm == null && request.elevationGainM == null
        }
        assertTrue("cas rejoués avec un parcours (${replayed.size})", replayed.size >= 1_000)
        val differences = replayed.flatMap { line ->
            val withCourse = line.case.request.copy(distanceKm = 12.0, elevationGainM = 800.0)
            GoldenDiff.diff(
                line.case.id,
                comparedExpected(line.expected),
                GoldenSnapshot.of(line.case.copy(request = withCourse), defaultParameters)
            )
        }
        if (differences.isNotEmpty()) {
            fail(GoldenDiff.message("Parcours pris en compte hors du trail", differences))
        }
    }

    @Test
    fun `the corpus covers every family, sport, mode and code`() {
        val missing = mutableListOf<String>()
        val byFamily = lines.groupBy { it.case.family }
        families.filter { it !in byFamily }.forEach { missing += "famille $it" }
        (byFamily.keys - families.toSet()).forEach { missing += "famille inconnue $it" }

        val successes = lines.filter { it.outcome == SUCCESS }
        for (sport in sports) {
            val modes =
                if (sport.supportsPower) IntensityMode.entries else listOf(IntensityMode.RPE, IntensityMode.LEVEL)
            modes.filter { mode ->
                successes.none { it.case.request.sport == sport && it.case.request.intensityMode == mode }
            }
                .forEach { missing += "sport $sport × mode $it (aucun succès)" }
        }

        val errors = lines.filter { it.outcome == INVALID }.flatMap { it.expected.codes("errors") }.toSet()
        val warnings = successes.flatMap { it.expected.codes("warnings") }.toSet()
        val assumptions = successes.flatMap { it.expected.codes("assumptions") }.toSet()
        val steps = successes.flatMap { line ->
            listOf("carbs", "hydration").flatMap { part ->
                val partSteps = line.expected.getValue(part).jsonObject.getValue("steps").jsonArray
                partSteps.map { it.jsonArray[0].jsonPrimitive.content }
            }
        }.toSet()
        missing += uncovered("InputError", InputError.entries, errors, unreachableErrors)
        missing += uncovered("WarningCode", WarningCode.entries, warnings, unreachableWarnings)
        missing += uncovered("AssumptionCode", AssumptionCode.entries, assumptions, unreachableAssumptions)
        missing += uncovered("StepId", StepId.entries, steps, unreachableSteps)

        val sources = successes.map { it.expected.getValue("targets").jsonObject.text("source") }.toSet()
        TargetsSource.entries.filter { it.name !in sources }.forEach { missing += "TargetsSource ${it.name}" }

        assertEquals("couverture du corpus", emptyList<String>(), missing)
        assertTrue("total ${lines.size} hors de 2 000 à 5 000", lines.size in 2_000..5_000)
    }

    @Test
    fun `invalid inputs are a whole family, with cumulated errors`() {
        val invalid = lines.filter { it.case.family == GoldenFamilies.INVALID }
        assertTrue("au moins 40 cas invalid (${invalid.size})", invalid.size >= 40)
        val cumulated = invalid.filter { line ->
            val codes = if (line.outcome == INVALID) line.expected.codes("errors") else emptyList()
            codes.any { it in HYDRATION_ONLY_ERRORS } && codes.any { it !in HYDRATION_ONLY_ERRORS }
        }
        assertTrue("au moins 5 cas glucides + eau/sodium cumulés (${cumulated.size})", cumulated.size >= 5)
    }

    @Test
    fun `composition and schedule are frozen on a large subset`() {
        val subset = lines.filter { it.case.composition }
        // `plan` : objet, ou `null` pour une séance sans prise pendant (natation, ticket 084-c).
        assertEquals(
            "cas composition sans plan figé",
            subset.filter { it.outcome == SUCCESS }.map { it.case.id },
            subset.filter { it.expected["plan"] != null }.map { it.case.id }
        )
        val withPlan = subset.filter { it.expected["plan"] is JsonObject }
        assertTrue("au moins 300 cas avec composition (${withPlan.size})", withPlan.size >= 300)
        val notSelected = lines.filter { line ->
            line.outcome == SUCCESS && !line.case.composition &&
                (line.case.family == GoldenFamilies.REFERENCE || line.case.family == GoldenFamilies.DURATIONS)
        }
        assertEquals(
            "reference et durations valides hors du sous-ensemble",
            emptyList<String>(),
            notSelected.map { it.case.id }
        )
        assertTrue("au moins 50 cas random", withPlan.count { it.case.family == GoldenFamilies.RANDOM } >= 50)
        val intervals = withPlan.flatMap { line ->
            line.plan().getValue("intakes").jsonArray.map { it.jsonObject.getValue("preference").toString() }
        }.toSet()
        assertEquals("intervalles rejoués", setOf("null", "15.0", "30.0"), intervals)
        val noImposedDrink = withPlan.filter { line ->
            val hydration = line.plan()["hydration"] as? JsonObject
            hydration?.get("shortSession")?.jsonPrimitive?.boolean == true &&
                hydration["planned"]?.jsonPrimitive?.boolean == false
        }
        assertTrue("au moins un cas < 60 min sans plan de boisson imposé", noImposedDrink.isNotEmpty())
        val withSips = withPlan.count { line ->
            line.plan().getValue("intakes").jsonArray.any { interval ->
                val i = interval.jsonObject
                i["remindersWithSips"] != null && i["remindersWithSips"] != i["reminders"]
            }
        }
        assertTrue("rappels « gorgées » qui changent quelque chose", withSips > 0)
    }

    private fun uncovered(name: String, all: List<Enum<*>>, seen: Set<String>, unreachable: Map<out Enum<*>, String>) =
        all.filter { it.name !in seen && it !in unreachable }.map { "$name.${it.name}" } +
            unreachable.keys.filter { it.name in seen }.map { "$name.${it.name} déclaré impossible mais présent" }

    protected val GoldenLine.outcome: String get() = expected.text("outcome")

    protected fun GoldenLine.plan(): JsonObject = expected.getValue("plan").jsonObject

    protected fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    protected fun JsonObject.codes(key: String): List<String> =
        (get(key) as? JsonArray).orEmpty().map { it.jsonPrimitive.content }

    companion object {
        const val SUCCESS = "SUCCESS"
        const val INVALID = "INVALID"

        /** Erreurs propres au calcul eau/sodium : avec une erreur glucides, elles prouvent le cumul de BUG-013. */
        val HYDRATION_ONLY_ERRORS = setOf("TEMPERATURE_OUT_OF_RANGE", "HUMIDITY_OUT_OF_RANGE", "BODY_MASS_OUT_OF_RANGE")

        private const val COMPOSITION = "composition (PlanComposer), autre surface que le calcul de séance"
        private const val SCHEDULE =
            "échéancier (IntakeScheduler, HydrationRhythm), autre surface que le calcul de séance"
        private const val PLAN_CHECK = "contrôle d'un plan de boisson (HydrationPlanChecker), appelé par la composition"

        /** Codes que `SessionCalculator.calculate` ne peut produire dans aucun corpus, avec la raison. */
        val UNREACHABLE_ERRORS: Map<InputError, String> = mapOf(
            InputError.COURSE_ESTIMATE_TRAIL_ONLY to
                "SessionCalculator ne transmet un parcours que si le sport l'accepte (supportsCourseEstimate)",
            InputError.EFFORT_SPEED_OUT_OF_RANGE to
                "SessionRequest n'a pas de vitesse en km-effort/h (défaut moteur)",
            InputError.PLANNED_WATER_INVALID to PLAN_CHECK,
            InputError.PLANNED_SODIUM_INVALID to PLAN_CHECK,
            InputError.ITEM_ID_BLANK to COMPOSITION,
            InputError.ITEM_ID_DUPLICATE to COMPOSITION,
            InputError.ITEM_CARBS_OUT_OF_RANGE to COMPOSITION,
            InputError.ITEM_SODIUM_OUT_OF_RANGE to COMPOSITION,
            InputError.ITEM_WATER_OUT_OF_RANGE to COMPOSITION,
            InputError.FRUCTOSE_RATIO_OUT_OF_RANGE to COMPOSITION,
            InputError.QUANTITY_OUT_OF_RANGE to COMPOSITION,
            InputError.TARGET_CARBS_OUT_OF_RANGE to COMPOSITION,
            InputError.TARGET_DURATION_MISMATCH to COMPOSITION,
            InputError.INTERVAL_OUT_OF_RANGE to SCHEDULE,
            InputError.INTAKE_INDEX_OUT_OF_RANGE to SCHEDULE,
            InputError.INTAKE_TIME_OUT_OF_RANGE to SCHEDULE,
            InputError.TOO_MANY_INTAKES to SCHEDULE,
            InputError.ITEM_ID_CONFLICT to SCHEDULE,
            InputError.HYDRATION_RHYTHM_OUT_OF_RANGE to SCHEDULE,
            InputError.MULTISPORT_INCONSISTENT to
                "triathlon (MultisportEngine), autre surface que la séance simple ; jamais produit par l'adaptateur de l'appli"
        )

        val UNREACHABLE_WARNINGS: Map<WarningCode, String> = mapOf(
            WarningCode.SODIUM_CAPPED_AT_MAX to
                "salinité jamais fournie par l'appli (moyenne, 850 mg/L) : 1 200 mL/h × 850 = 1 020 < 1 500 mg/h",
            WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING to PLAN_CHECK,
            WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS to PLAN_CHECK,
            WarningCode.PLANNED_WATER_ABOVE_MAX to PLAN_CHECK,
            WarningCode.HIGH_WATER_LOW_SODIUM to PLAN_CHECK,
            WarningCode.PLANNED_SODIUM_ABOVE_MAX to PLAN_CHECK,
            WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT to COMPOSITION,
            WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP to COMPOSITION,
            WarningCode.PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE to COMPOSITION,
            WarningCode.DRINK_CARB_CONCENTRATION_HIGH to COMPOSITION,
            WarningCode.DRINK_SODIUM_CONCENTRATION_HIGH to COMPOSITION,
            WarningCode.ITEMS_NOT_SCHEDULED to SCHEDULE,
            WarningCode.INTAKE_IN_NO_CARB_WINDOW to SCHEDULE,
            WarningCode.LARGE_INTAKE to SCHEDULE
        )

        val UNREACHABLE_ASSUMPTIONS: Map<AssumptionCode, String> = mapOf(
            AssumptionCode.CARB_TYPE_UNKNOWN to COMPOSITION
        )

        val UNREACHABLE_STEPS: Map<StepId, String> = emptyMap()

        /** Plafond par prise de la natation (ticket 119) : absent des corpus v7 et v8, couvert par le corpus v9. */
        private const val V9 = "plafond par prise (moteur v9, ticket 119) : couvert par le corpus v9"

        val V9_ONLY_WARNINGS: Map<WarningCode, String> = mapOf(
            WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE to V9,
            WarningCode.WATER_LIMITED_BY_INTAKE_SIZE to V9
        )

        val V9_ONLY_STEPS: Map<StepId, String> = mapOf(
            StepId.INTAKE_STOPS to V9,
            StepId.MAX_CARBS_PER_INTAKE to V9,
            StepId.CARBS_INTAKE_CAP_PER_HOUR to V9,
            StepId.MAX_WATER_PER_INTAKE to V9,
            StepId.WATER_INTAKE_CAP_PER_HOUR to V9
        )
    }
}

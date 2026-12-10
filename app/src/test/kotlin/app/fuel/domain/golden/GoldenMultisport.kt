package app.fuel.domain.golden

import app.fuel.data.model.IntensityMode
import app.fuel.data.model.PersistenceJson
import app.fuel.domain.MultisportConditions
import app.fuel.domain.MultisportRequest
import app.fuel.domain.SessionRequest
import app.fuel.domain.TriathlonPreset
import app.fuel.domain.golden.GoldenSnapshot.putCodes
import app.fuel.domain.golden.GoldenSnapshot.putHydrationValues
import app.fuel.domain.golden.GoldenSnapshot.putSteps
import app.fuel.domain.golden.GoldenSnapshot.targets
import app.fuel.domain.toInput
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.IntensityLevel
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.SweatProfile
import app.fuel.engine.multisport.MultisportEngine
import app.fuel.engine.multisport.MultisportInput
import app.fuel.engine.multisport.MultisportResult
import app.fuel.engine.multisport.MultisportSegmentResult
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.SessionAdvice
import app.fuel.engine.session.SessionEngine
import kotlin.math.roundToLong
import kotlin.random.Random
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/*
 * Corpus figé du triathlon (ticket 085-c, moteur v10) : fichier `golden/engine-v10/multisport.jsonl`, une ligne JSON
 * par cas, à côté des séances simples (`cases.jsonl`). Format : voir `golden/engine-v10/README.md`. Comme les autres
 * corpus, le fichier est la référence et n'est jamais régénéré sans décision écrite.
 */

/** Un cas du triathlon : entrée enregistrée (`MultisportRequest`), paramètres, sous-ensemble composition. */
data class GoldenMultisportCase(
    val id: String,
    val family: String,
    val note: String,
    /** `DEFAULT` seulement (moteur actuel). */
    val parameters: String,
    val request: MultisportRequest,
    /** Vrai : composition et échéancier figés pour le vélo et la course. */
    val composition: Boolean = false
)

/** Une ligne lue : le cas et la partie `expected` telle qu'écrite. */
data class GoldenMultisportLine(val case: GoldenMultisportCase, val expected: JsonObject)

/** (Dé)codage des lignes de `multisport.jsonl`. */
object GoldenMultisportResources {
    fun encode(case: GoldenMultisportCase, expected: JsonObject): String = buildJsonObject {
        put("id", case.id)
        put("family", case.family)
        put("note", case.note)
        put("parameters", case.parameters)
        if (case.composition) put("composition", true)
        put("request", requestJson(case.request))
        put("expected", expected)
    }.toString()

    fun decode(line: String): GoldenMultisportLine {
        val o = GoldenResources.json.parseToJsonElement(line).jsonObject
        fun text(key: String) = o.getValue(key).jsonPrimitive.content
        val case = GoldenMultisportCase(
            id = text("id"),
            family = text("family"),
            note = text("note"),
            parameters = text("parameters"),
            request = PersistenceJson.decodeFromString(
                MultisportRequest.serializer(),
                o.getValue("request").toString()
            ),
            composition = o["composition"]?.jsonPrimitive?.boolean ?: false
        )
        return GoldenMultisportLine(case, o.getValue("expected").jsonObject)
    }

    fun requestJson(request: MultisportRequest) =
        GoldenResources.json.parseToJsonElement(PersistenceJson.encodeToString(MultisportRequest.serializer(), request))
}

/**
 * Instantané d'un triathlon, propre au test (même principe que [GoldenSnapshot]) : `MultisportEngine` appelé par
 * l'adaptateur de l'appli (`MultisportRequest.toInput`), puis, pour le sous-ensemble `composition`, `PlanComposer` et
 * l'échéancier **par segment** (vélo, course), avec les réglages d'échéancier du segment rendus par le moteur.
 */
object GoldenMultisportSnapshot {
    fun of(case: GoldenMultisportCase): JsonObject {
        val parameters = GoldenParameters.of(case.parameters)
        val input = case.request.toInput()
        return buildJsonObject {
            when (val outcome = MultisportEngine(parameters).calculate(input)) {
                is EngineResult.Invalid -> {
                    put("outcome", "INVALID")
                    putCodes("errors", outcome.errors)
                }

                is EngineResult.Success -> {
                    put("outcome", "SUCCESS")
                    result(outcome.value, case.composition)
                    waterBeforeSharing(input, parameters)
                }
            }
        }
    }

    private fun JsonObjectBuilder.result(r: MultisportResult, composition: Boolean) {
        put("engineVersion", r.engineVersion)
        put("totalDurationMinutes", r.totalDurationMinutes)
        put("t1Minutes", r.t1Minutes)
        put("t2Minutes", r.t2Minutes)
        put("shortFormat", r.shortFormat)
        putJsonArray("catchUp") {
            add(r.catchUp.deficitGrams)
            add(r.catchUp.addedGrams)
            add(r.catchUp.droppedGrams)
        }
        putJsonArray("totalCarbsCap") {
            add(r.totalCarbsCap.gramsPerHour)
            add(r.totalCarbsCap.grams)
            add(r.totalCarbsCap.reducedGrams)
        }
        putJsonObject("totals") {
            put("durationMinutes", r.totals.durationMinutes)
            put("carbsGrams", r.totals.carbsGrams)
            put("waterMl", r.totals.waterMl)
            put("sodiumMg", r.totals.sodiumMg)
        }
        putCodes("warnings", r.warnings)
        // Ticket 123 (moteur v11) : perte de poids attendue cumulée et avertissements du triathlon entier.
        putJsonObject("expectedBodyMassLoss") {
            val l = r.expectedBodyMassLoss
            putJsonArray("segmentsMl") {
                add(l.swimMl)
                add(l.t1Ml)
                add(l.bikeMl)
                add(l.t2Ml)
                add(l.runMl)
            }
            put("totalMl", l.totalMl)
            put("bodyMassKg", l.bodyMassKg)
            put("percent", l.percent)
            put("targetPercent", l.targetPercent)
            put("aboveTarget", l.aboveTarget)
            putSteps(l.steps)
        }
        putCodes("hydrationWarnings", r.hydrationWarnings)
        // Ticket 124 (moteur v12) : marge d'eau de 2 % partagée sur tout le triathlon.
        putJsonObject("sharedFluidDeficit") {
            val m = r.sharedFluidDeficit
            put("allowedMl", m.allowedMl)
            put("swimMl", m.swimMl)
            put("transitionsMl", m.transitionsMl)
            put("remainingMl", m.remainingMl)
            put("bikeShareMl", m.bikeShareMl)
            put("runShareMl", m.runShareMl)
            put("runWaterCapMlPerHour", m.runWaterCapMlPerHour)
            put("movedToBikeMl", m.movedToBikeMl)
            put("bikeMl", m.bikeMl)
            put("runMl", m.runMl)
            putSteps(m.steps)
        }
        put("advice", advice(r.advice))
        putJsonArray("recovery") {
            add(r.recovery.minCarbGrams)
            add(r.recovery.maxCarbGrams)
            add(r.recovery.withinMinutes)
        }
        putJsonArray("segments") {
            r.segments.forEach { segment -> addJsonObject { segment(segment, r, composition) } }
        }
    }

    private fun JsonObjectBuilder.segment(s: MultisportSegmentResult, r: MultisportResult, composition: Boolean) {
        val result = s.result
        put("leg", s.leg.name)
        put("durationMinutes", result.durationMinutes)
        put("baseCarbsGramsPerHour", s.baseCarbsGramsPerHour)
        putCodes("adjustments", s.adjustments)
        (result.intakesDuring as? IntakesDuringEffort.None)?.let { put("intakesDuring", it.reason.name) }
        result.theoreticalCarbs?.let { t ->
            putJsonArray("theoreticalCarbs") {
                add(t.targetGramsPerHour)
                add(t.totalGrams)
            }
        }
        putJsonObject("carbs") {
            put("targetGramsPerHour", result.carbs.values.targetGramsPerHour)
            put("totalGrams", result.carbs.values.totalGrams)
            put("rawTargetGramsPerHour", result.carbs.values.rawTargetGramsPerHour)
            put("capped", result.carbs.values.capped)
            putSteps(result.carbs.steps)
            putCodes("warnings", result.carbs.warnings)
            putCodes("assumptions", result.carbs.assumptions)
        }
        putJsonObject("hydration") {
            putHydrationValues(result.hydration.values)
            putSteps(result.hydration.steps)
            putCodes("warnings", result.hydration.warnings)
            putCodes("assumptions", result.hydration.assumptions)
        }
        if (result.advice != SessionAdvice.NONE) put("advice", advice(result.advice))
        put("schedule", PersistenceJson.encodeToJsonElement(ScheduleParameters.serializer(), s.schedule))
        val targets = s.compositionTargets()
        putJsonObject("targets") { targets(targets) }
        if (composition && s.leg.sport != Sport.SWIMMING) {
            put(
                "plan",
                GoldenSnapshot.plan(
                    s.leg.sport!!,
                    null,
                    r.parameters,
                    s.schedule,
                    targets,
                    result.durationMinutes
                )
            )
        }
    }

    /**
     * Ticket 124 : eau (mL/h) du vélo et de la course calculés **seuls** par `SessionEngine` (marge de 2 % par segment,
     * l'eau du moteur v11), à comparer à celle du triathlon (après le partage) ; `[vélo, course]`. Valeur de lecture du
     * fichier, calculée par le test (le moteur ne la rend pas).
     */
    private fun JsonObjectBuilder.waterBeforeSharing(input: MultisportInput, parameters: EngineParameters) {
        val session = SessionEngine(parameters)
        putJsonArray("waterBeforeSharingMlPerHour") {
            for (segment in listOf(input.bike, input.run)) {
                val alone = session.calculate(segment) as EngineResult.Success
                add(alone.value.hydration.values.waterMlPerHour)
            }
        }
    }

    /** Conseils : codes, collation `[min g, max g, fenêtre min, au plus tard min]`, avertissements. */
    private fun advice(a: SessionAdvice): JsonObject = buildJsonObject {
        putCodes("before", a.before)
        a.snack?.let { s ->
            putJsonArray("snack") {
                add(s.minCarbGrams)
                add(s.maxCarbGrams)
                add(s.withinMinutesBefore)
                add(s.latestMinutesBefore)
            }
        }
        putCodes("after", a.after)
        putCodes("warnings", a.warnings)
    }
}

/**
 * Cas du triathlon du corpus v10 (ticket 085-c). Ne sert qu'au générateur : le test relit le fichier, jamais cette
 * liste.
 */
object GoldenMultisportFactory {
    /** Graine du tirage de la famille `tri-free`. */
    const val SEED: Long = 20_261_209L

    /** Nombre de cas tirés au sort, dont les [FREE_COMPOSITION] premiers avec composition. */
    const val FREE_COUNT = 60
    const val FREE_COMPOSITION = 15

    private const val FTP = 230.0
    private const val BODY_MASS = 70.0

    /** Formats préremplis : durées types du PO (fiche 085-a) et IF du vélo d'un amateur de milieu de classement. */
    private data class Preset(
        val preset: TriathlonPreset,
        val swim: Double,
        val t1: Double,
        val bike: Double,
        val t2: Double,
        val run: Double,
        val bikeIf: Double
    )

    private val PRESETS = listOf(
        Preset(TriathlonPreset.SPRINT, 18.0, 3.0, 40.0, 2.0, 27.0, 0.90),
        Preset(TriathlonPreset.STANDARD, 32.0, 4.0, 75.0, 2.0, 52.0, 0.85),
        Preset(TriathlonPreset.HALF, 40.0, 5.0, 175.0, 3.0, 125.0, 0.78),
        Preset(TriathlonPreset.FULL, 80.0, 8.0, 375.0, 5.0, 285.0, 0.70)
    )

    private val HOT =
        MultisportConditions(temperatureCelsius = 30.0, relativeHumidityPercent = 60.0, bodyMassKg = BODY_MASS)
    private val MILD = MultisportConditions(bodyMassKg = BODY_MASS)

    fun all(): List<GoldenMultisportCase> {
        val cases = mutableListOf<GoldenMultisportCase>()
        val counters = mutableMapOf<String, Int>()
        fun add(family: String, request: MultisportRequest, note: String, composition: Boolean = false) {
            val n = (counters[family] ?: 0) + 1
            counters[family] = n
            cases += GoldenMultisportCase(
                "$family-${n.toString().padStart(4, '0')}",
                family,
                note,
                GoldenParameters.DEFAULT,
                request,
                composition
            )
        }
        presets().forEach { (request, note, composition) ->
            add(GoldenFamilies.TRI_PRESETS, request, note, composition)
        }
        free().forEachIndexed { i, request ->
            add(GoldenFamilies.TRI_FREE, request, "saisie libre tirée au sort", i < FREE_COMPOSITION)
        }
        catchUp().forEach { (request, note) -> add(GoldenFamilies.TRI_CATCH_UP, request, note, composition = true) }
        surplus().forEach { (request, note) -> add(GoldenFamilies.TRI_SURPLUS, request, note) }
        short().forEach { (request, note) -> add(GoldenFamilies.TRI_SHORT, request, note, composition = true) }
        shortSegments().forEach { (request, note) ->
            add(GoldenFamilies.TRI_SHORT_SEGMENTS, request, note, composition = true)
        }
        runCap().forEach { (request, note, composition) -> add(GoldenFamilies.TRI_RUN_CAP, request, note, composition) }
        invalid().forEach { (request, note) -> add(GoldenFamilies.TRI_INVALID, request, note) }
        return cases
    }

    /**
     * Cas du triathlon du corpus v11 (ticket 123) : ceux du v10 ([all], mêmes identifiants et même ordre), puis la
     * famille `tri-cumulative-loss` (perte de poids attendue cumulée).
     */
    fun v11(): List<GoldenMultisportCase> = all() + cumulativeLoss().mapIndexed { i, (request, note) ->
        val family = GoldenFamilies.TRI_CUMULATIVE_LOSS
        GoldenMultisportCase(
            "$family-${(i + 1).toString().padStart(4, '0')}",
            family,
            note,
            GoldenParameters.DEFAULT,
            request
        )
    }

    /**
     * Cas du triathlon du corpus v12 (ticket 124, marge d'eau partagée) : ceux du v11 ([v11]), à l'identique (mêmes
     * identifiants, entrées, ordre) ; seul le résultat change.
     */
    fun v12(): List<GoldenMultisportCase> = v11()

    /**
     * Perte cumulée (ticket 123) : L et XXL à la chaleur (30 °C 60 %, 35 °C 40 %, 27 °C 75 %) × sudation par défaut /
     * forte × 60 / 85 kg ; M de 10 à 25 °C ; S à 30 °C de part et d'autre du seuil par la durée de T2 ; natation seule
     * au-dessus du seuil ; XXL à 30 °C sans transition et avec des transitions de 10 min.
     */
    private fun cumulativeLoss(): List<Pair<MultisportRequest, String>> {
        val long = PRESETS.filter { it.preset == TriathlonPreset.HALF || it.preset == TriathlonPreset.FULL }
        val airs = listOf(30.0 to 60.0, 35.0 to 40.0, 27.0 to 75.0)
        val heat = long.flatMap { p ->
            airs.flatMap { (t, h) ->
                listOf(null, SweatProfile.HEAVY).flatMap { profile ->
                    listOf(60.0, 85.0).map { mass ->
                        val conditions = MultisportConditions(t, h, sweatProfile = profile, bodyMassKg = mass)
                        presetRequest(p, conditions) to
                            "${p.preset} $t °C $h %, sudation ${profile ?: "défaut"}, $mass kg"
                    }
                }
            }
        }
        val standard = PRESETS.first { it.preset == TriathlonPreset.STANDARD }
        val mild = listOf(10.0, 15.0, 20.0, 25.0).map { t ->
            presetRequest(standard, MultisportConditions(t, 60.0, bodyMassKg = BODY_MASS)) to "M $t °C 60 %, 70 kg"
        }
        val sprint = PRESETS.first { it.preset == TriathlonPreset.SPRINT }
        val bounds = listOf(2.0, 4.0, 4.5, 6.0).map { t2 ->
            presetRequest(sprint.copy(t2 = t2), HOT) to "S 30 °C 60 %, T2 $t2 min : cumul autour de 2 %"
        }
        val full = PRESETS.first { it.preset == TriathlonPreset.FULL }
        val transitions = listOf(0.0, 10.0).map { minutes ->
            presetRequest(full.copy(t1 = minutes, t2 = minutes), HOT) to "XXL 30 °C 60 %, T1 et T2 de $minutes min"
        }
        val swim = tri(
            240.0,
            0.0,
            31.0,
            0.0,
            31.0,
            conditions = MultisportConditions(10.0, 60.0, bodyMassKg = 50.0)
        ) to "natation de 4 h sans boisson, 50 kg : natation seule au-dessus de 2 %"
        return heat + mild + bounds + transitions + swim
    }

    private fun presetRequest(p: Preset, conditions: MultisportConditions) = tri(
        p.swim,
        p.t1,
        p.bike,
        p.t2,
        p.run,
        bikeRequest = bikePower(p.bike, p.bikeIf),
        conditions = conditions,
        preset = p.preset
    )

    /** 4 formats × natation Tempo / Course × vélo puissance / ressenti × intestin entraîné × air doux / chaud. */
    private fun presets(): List<Triple<MultisportRequest, String, Boolean>> = PRESETS.flatMap { p ->
        listOf(IntensityLevel.TEMPO, IntensityLevel.RACE).flatMap { swimLevel ->
            listOf(true, false).flatMap { power ->
                listOf(false, true).flatMap { gut ->
                    listOf(MILD, HOT).map { air ->
                        val request = tri(
                            p.swim, p.t1, p.bike, p.t2, p.run,
                            swimLevel = swimLevel,
                            bikeRequest = if (power) {
                                bikePower(
                                    p.bike,
                                    p.bikeIf
                                )
                            } else {
                                bikeLevel(p.bike, IntensityLevel.RACE)
                            },
                            conditions = air.copy(trainedGut = gut),
                            preset = p.preset
                        )
                        val note =
                            "${p.preset} natation $swimLevel, vélo ${if (power) "IF ${p.bikeIf}" else "Course"}" +
                                ", intestin entraîné $gut, ${if (air == HOT) "30 °C" else "air par défaut"}"
                        Triple(request, note, air == MILD)
                    }
                }
            }
        }
    }

    /** Saisie libre : durées, intensités, transitions et conditions tirées au sort (graine [SEED]). */
    private fun free(): List<MultisportRequest> {
        val random = Random(SEED)
        fun between(from: Double, to: Double) = (from + random.nextDouble() * (to - from)).roundToLong().toDouble()
        fun <T> pick(values: List<T>): T = values[random.nextInt(values.size)]
        return List(FREE_COUNT) {
            val bikeMinutes = between(20.0, 420.0)
            val bike = if (random.nextBoolean()) {
                bikePower(bikeMinutes, (between(55.0, 100.0)) / 100.0)
            } else {
                bikeLevel(bikeMinutes, pick(IntensityLevel.entries))
            }
            val runMinutes = between(15.0, 300.0)
            val run = if (random.nextBoolean()) {
                runLevel(runMinutes, pick(IntensityLevel.entries))
            } else {
                SessionRequest(
                    Sport.RUNNING,
                    IntensityMode.RPE,
                    durationMinutes = runMinutes,
                    rpe = random.nextInt(3, 10)
                )
            }
            val conditions = MultisportConditions(
                temperatureCelsius = if (random.nextBoolean()) between(5.0, 35.0) else null,
                relativeHumidityPercent = if (random.nextBoolean()) between(20.0, 90.0) else null,
                sweatProfile = pick(listOf(null) + SweatProfile.entries),
                bodyMassKg = if (random.nextBoolean()) between(50.0, 95.0) else null,
                trainedGut = random.nextBoolean()
            )
            MultisportRequest(
                swim = swimLevel(between(5.0, 120.0), pick(IntensityLevel.entries)),
                t1Minutes = between(0.0, 10.0),
                bike = bike,
                t2Minutes = between(0.0, 8.0),
                run = run,
                conditions = conditions
            )
        }
    }

    /** Rattrapage : natation de 20 à 100 min × vélo de 5 h à IF 0,60 / 0,75 / 0,85 × intestin entraîné. */
    private fun catchUp(): List<Pair<MultisportRequest, String>> =
        listOf(20.0, 40.0, 60.0, 80.0, 100.0).flatMap { swim ->
            listOf(0.60, 0.75, 0.85).flatMap { bikeIf ->
                listOf(false, true).map { gut ->
                    tri(
                        swim,
                        5.0,
                        300.0,
                        3.0,
                        240.0,
                        bikeRequest = bikePower(300.0, bikeIf),
                        conditions = MILD.copy(trainedGut = gut)
                    ) to "natation Course $swim min, vélo 5 h IF $bikeIf, intestin entraîné $gut"
                }
            }
        }

    /** Surplus abandonné autour de 10 g : vélo au plafond (IF 1,0, 5 h), natation Course de 15 à 90 min ; Ironman. */
    private fun surplus(): List<Pair<MultisportRequest, String>> =
        listOf(15.0, 20.0, 25.0, 30.0, 35.0, 40.0, 50.0, 90.0).map { swim ->
            tri(swim, 5.0, 300.0, 3.0, 200.0, bikeRequest = bikePower(300.0, 1.0)) to
                "vélo au plafond, natation Course $swim min : surplus abandonné"
        } + listOf(
            tri(80.0, 8.0, 375.0, 5.0, 285.0, bikeRequest = bikePower(375.0, 0.70)) to
                "Ironman IF 0,70 : surplus ≤ 10 g",
            tri(80.0, 8.0, 375.0, 5.0, 285.0, bikeRequest = bikePower(375.0, 0.80)) to
                "Ironman IF 0,80 : surplus > 10 g"
        )

    /**
     * Format court aux bornes : total 74, 75, 76, 149, 150, 151 min × vélo IF 0,55 / 1,0 × course Facile / Course ; puis
     * vélo ramené à 60 g/h (1 h 40 à IF 1,0), rattrapage au-dessus du plancher, vélo sans glucide avec déficit.
     */
    private fun short(): List<Pair<MultisportRequest, String>> = shortBounds() + listOf(
        tri(15.0, 3.0, 100.0, 2.0, 30.0, bikeRequest = bikePower(100.0, 1.0)) to
            "format court, vélo 1 h 40 IF 1,0 ramené à 60 g/h",
        tri(40.0, 3.0, 60.0, 2.0, 40.0, bikeRequest = bikePower(60.0, 0.55)) to
            "format court, natation Course 40 min : rattrapage au-dessus du plancher",
        tri(40.0, 3.0, 30.0, 2.0, 60.0, bikeRequest = bikePower(30.0, 0.75)) to
            "format court, vélo de 30 min sans glucide : déficit abandonné"
    )

    private fun shortBounds(): List<Pair<MultisportRequest, String>> {
        val durations = listOf(
            listOf(10.0, 2.0, 31.0, 2.0, 29.0),
            listOf(10.0, 2.0, 31.0, 2.0, 30.0),
            listOf(10.0, 2.0, 31.0, 2.0, 31.0),
            listOf(20.0, 3.0, 70.0, 2.0, 54.0),
            listOf(20.0, 3.0, 70.0, 2.0, 55.0),
            listOf(20.0, 3.0, 70.0, 2.0, 56.0)
        )
        return durations.flatMap { (swim, t1, bike, t2, run) ->
            listOf(0.55, 1.0).flatMap { bikeIf ->
                listOf(IntensityLevel.EASY, IntensityLevel.RACE).map { level ->
                    tri(
                        swim,
                        t1,
                        bike,
                        t2,
                        run,
                        bikeRequest = bikePower(bike, bikeIf),
                        runRequest = runLevel(run, level)
                    ) to
                        "total ${swim + t1 + bike + t2 + run} min, vélo IF $bikeIf, course $level"
                }
            }
        }
    }

    /** Segments courts : vélo puis course de 29, 30, 31 min en format court ; course de 30 min hors format court. */
    private fun shortSegments(): List<Pair<MultisportRequest, String>> = listOf(29.0, 30.0, 31.0).map { bike ->
        tri(15.0, 3.0, bike, 2.0, 50.0, bikeRequest = bikePower(bike, 0.75)) to "format court, vélo $bike min"
    } + listOf(29.0, 30.0, 31.0).map { run ->
        tri(15.0, 3.0, 50.0, 2.0, run, bikeRequest = bikePower(50.0, 0.75)) to "format court, course $run min"
    } + listOf(
        tri(60.0, 5.0, 120.0, 3.0, 30.0, bikeRequest = bikePower(120.0, 0.75)) to
            "hors format court, course de 30 min",
        tri(60.0, 5.0, 30.0, 3.0, 120.0, bikeRequest = bikePower(30.0, 0.75)) to "hors format court, vélo de 30 min"
    )

    /**
     * Plafond de la course du triathlon (60 g/h, 90 g/h intestin entraîné ; décision du porteur du 09/12/2026), de part
     * et d'autre : vélo d'un 70.3 (175 min, IF 0,78) et d'un Ironman (375 min, IF 0,70) × course Course de 60 à 300 min
     * (cible de la course seule sous et au-dessus de 60 g/h) × intestin entraîné ; course Tempo de 285 min. Composition
     * pour les durées des formats préremplis (125 et 285 min).
     */
    private fun runCap(): List<Triple<MultisportRequest, String, Boolean>> {
        val bikes =
            listOf(Triple("70.3", 175.0, 0.78) to (40.0 to 5.0), Triple("Ironman", 375.0, 0.70) to (80.0 to 8.0))
        val runs = listOf(60.0, 90.0, 120.0, 125.0, 150.0, 180.0, 240.0, 285.0, 300.0)
        return bikes.flatMap { (bike, swimT1) ->
            val (name, bikeMinutes, bikeIf) = bike
            val (swim, t1) = swimT1
            listOf(false, true).flatMap { gut ->
                runs.map { run ->
                    Triple(
                        tri(
                            swim,
                            t1,
                            bikeMinutes,
                            3.0,
                            run,
                            bikeRequest = bikePower(bikeMinutes, bikeIf),
                            conditions = MILD.copy(trainedGut = gut)
                        ),
                        "vélo $name, course Course $run min, intestin entraîné $gut",
                        run == 125.0 || run == 285.0
                    )
                } + Triple(
                    tri(
                        swim,
                        t1,
                        bikeMinutes,
                        3.0,
                        285.0,
                        bikeRequest = bikePower(bikeMinutes, bikeIf),
                        runRequest = runLevel(285.0, IntensityLevel.TEMPO),
                        conditions = MILD.copy(trainedGut = gut)
                    ),
                    "vélo $name, course Tempo 285 min, intestin entraîné $gut",
                    false
                )
            }
        }
    }

    /** Saisies refusées, segment par segment, et cumuls. */
    private fun invalid(): List<Pair<MultisportRequest, String>> {
        val ok = tri(40.0, 5.0, 175.0, 3.0, 125.0)
        return listOf(
            ok.copy(swim = ok.swim.copy(intensityMode = IntensityMode.RPE, rpe = 0)) to "natation RPE 0",
            ok.copy(bike = ok.bike.copy(intensityFactor = 3.0)) to "vélo IF 3,0",
            ok.copy(bike = ok.bike.copy(ftpWatts = 10.0)) to "vélo FTP hors bornes",
            ok.copy(run = ok.run.copy(intensityMode = IntensityMode.RPE, rpe = 11)) to "course RPE 11",
            ok.copy(run = ok.run.copy(durationMinutes = null)) to "course sans durée",
            ok.copy(bike = ok.bike.copy(durationMinutes = 0.0)) to "vélo de 0 min",
            ok.copy(t1Minutes = -1.0) to "T1 négative",
            ok.copy(t2Minutes = -2.0) to "T2 négative",
            ok.copy(conditions = MILD.copy(bodyMassKg = 500.0)) to "poids hors bornes (tous les segments)",
            ok.copy(conditions = MILD.copy(temperatureCelsius = 80.0)) to "température hors bornes",
            ok.copy(
                swim = ok.swim.copy(intensityMode = IntensityMode.RPE, rpe = 0),
                t1Minutes = -1.0,
                bike = ok.bike.copy(intensityFactor = 3.0),
                run = ok.run.copy(intensityMode = IntensityMode.RPE, rpe = 11)
            ) to "erreurs cumulées sur tous les segments"
        )
    }

    @Suppress("LongParameterList")
    private fun tri(
        swim: Double,
        t1: Double,
        bike: Double,
        t2: Double,
        run: Double,
        swimLevel: IntensityLevel = IntensityLevel.RACE,
        bikeRequest: SessionRequest = bikePower(bike, 0.75),
        runRequest: SessionRequest = runLevel(run, IntensityLevel.RACE),
        conditions: MultisportConditions = MILD,
        preset: TriathlonPreset? = null
    ) = MultisportRequest(swimLevel(swim, swimLevel), t1, bikeRequest, t2, runRequest, preset, conditions)

    private fun swimLevel(minutes: Double, level: IntensityLevel) =
        SessionRequest(Sport.SWIMMING, IntensityMode.LEVEL, durationMinutes = minutes, level = level)

    private fun bikePower(minutes: Double, intensityFactor: Double) = SessionRequest(
        Sport.CYCLING,
        IntensityMode.IF,
        durationMinutes = minutes,
        ftpWatts = FTP,
        intensityFactor = intensityFactor
    )

    private fun bikeLevel(minutes: Double, level: IntensityLevel) =
        SessionRequest(Sport.CYCLING, IntensityMode.LEVEL, durationMinutes = minutes, level = level)

    private fun runLevel(minutes: Double, level: IntensityLevel) =
        SessionRequest(Sport.RUNNING, IntensityMode.LEVEL, durationMinutes = minutes, level = level)
}

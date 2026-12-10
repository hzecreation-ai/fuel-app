package app.fuel.domain.golden

import app.fuel.data.db.entity.SessionEntity
import app.fuel.data.model.PersistenceJson
import app.fuel.data.model.WeatherSource
import app.fuel.domain.SessionCalculation
import app.fuel.domain.SessionCalculator
import app.fuel.domain.SessionOutcome
import app.fuel.domain.toSessionEntity
import app.fuel.engine.CalcStep
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.composition.CompositionTargets
import app.fuel.engine.composition.PlanComposer
import app.fuel.engine.composition.PlanLine
import app.fuel.engine.hydration.HydrationValues
import app.fuel.engine.schedule.HydrationRhythm
import app.fuel.engine.schedule.HydrationTrack
import app.fuel.engine.schedule.IntakeSchedule
import app.fuel.engine.schedule.IntakeScheduler
import app.fuel.engine.schedule.PlannedReminder
import app.fuel.engine.schedule.ReminderPlanner
import app.fuel.engine.session.IntakesDuringEffort
import app.fuel.engine.session.SessionAdvice
import app.fuel.feature.fueling.SessionTargets
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Instantané propre au test (ticket 109) : ce que l'appli calcule pour un cas, écrit dans un format qui ne dépend
 * pas des classes de production (codes par leur nom, étapes `[id, valeur]`, lignes `[produit, quantité]`). Le format
 * du fichier ne bouge donc pas quand le code est réorganisé (tickets 110 à 112).
 *
 * Surface exercée, celle de l'appli (signatures inchangées pendant 110 à 112) :
 * - `SessionCalculator(paramètres).calculate(SessionRequest)` ;
 * - `SessionTargets.of(SessionEntity)`, la séance étant construite comme à l'enregistrement (`toSessionEntity`) ;
 * - pour le sous-ensemble `composition` : `PlanComposer.proposePlan` sur [GoldenProducts], puis `IntakeScheduler`
 *   (solides et pastilles seulement, comme `ScheduleViewModel`), `HydrationRhythm` et `ReminderPlanner` sur la durée
 *   enregistrée (`durationMin`), avec l'intervalle par défaut des paramètres puis 15 et 30 min, gorgées non / oui.
 */
object GoldenSnapshot {
    /** Préférences d'intervalle du profil rejouées (`null` : intervalle par défaut des paramètres). */
    val INTERVALS: List<Double?> = listOf(null, 15.0, 30.0)

    private const val PLANNED_START = 1_765_000_000_000L

    /**
     * Instantané de [case]. [defaultParameters] : jeu de paramètres des cas `DEFAULT` ; `DEFAULT` (moteur actuel) sauf
     * pour le rejeu d'un corpus ancien (corpus v8 rejoué avec `parameters-v8.json` depuis la v9, ticket 119). La séance
     * reste enregistrée comme à l'époque (`toSessionEntity` avec ces paramètres), sans variante de version.
     */
    fun of(case: GoldenCase, defaultParameters: String = GoldenParameters.DEFAULT): JsonObject {
        val key = if (case.parameters == GoldenParameters.DEFAULT) defaultParameters else case.parameters
        val parameters = GoldenParameters.of(key)
        // Ticket 111 (D3, CA10) : échéancier effectif du sport de la séance, comme le liront les appelants (112).
        val schedule = parameters.scheduleFor(case.request.sport)
        val outcome = SessionCalculator(parameters).calculate(case.request)
        return buildJsonObject {
            when (outcome) {
                is SessionOutcome.Invalid -> {
                    put("outcome", "INVALID")
                    putCodes("errors", outcome.errors)
                }

                is SessionOutcome.Success -> {
                    put("outcome", "SUCCESS")
                    calculation(outcome.calculation)
                    val entity = entityOf(case, outcome.calculation)
                    val targets = SessionTargets.of(entity)
                    putJsonObject("targets") {
                        put("source", targets.source.name)
                        targets(targets.targets)
                    }
                    if (case.composition) {
                        // Rien pendant (natation, ticket 084-c) : pas de composition ni d'échéancier à figer
                        // (`PlanComposer` exige l'étape `WATER_CEILING`, retirée sans prise ; écran du 084-g).
                        if (outcome.calculation.intakesDuring is IntakesDuringEffort.None) {
                            put("plan", JsonNull)
                        } else {
                            put(
                                "plan",
                                plan(
                                    case.request.sport,
                                    case.scheduleIntervalMinutes,
                                    parameters,
                                    schedule,
                                    targets.targets,
                                    entity.durationMin.toDouble()
                                )
                            )
                        }
                    }
                }
            }
            put("schedule", PersistenceJson.encodeToJsonElement(ScheduleParameters.serializer(), schedule))
        }
    }

    /** Séance telle qu'enregistrée (instantané complet), puis la variante [GoldenCase.storage]. */
    private fun entityOf(case: GoldenCase, calculation: SessionCalculation): SessionEntity {
        val saved = calculation.toSessionEntity(PLANNED_START, WeatherSource.MANUAL)
        val stored = GoldenParameters.rawJson(case.parameters)?.let { raw ->
            // Séance d'une version antérieure : ses paramètres tels qu'écrits à l'époque et sa version du moteur.
            saved.copy(paramsJson = raw, engineVersion = GoldenParameters.engineVersion(case.parameters)!!)
        } ?: saved
        return when (case.storage) {
            GoldenStorage.AS_SAVED -> stored
            GoldenStorage.PARAMS_UNREADABLE -> stored.copy(paramsJson = "{not json")
            GoldenStorage.INPUT_UNREADABLE -> stored.copy(inputsJson = "{not json")
            GoldenStorage.TARGETS_DIFFER -> stored.copy(targetCarbsGph = stored.targetCarbsGph + 1.0)
            GoldenStorage.ENGINE_VERSION_6 -> stored.copy(engineVersion = 6)
        }
    }

    private fun JsonObjectBuilder.calculation(c: SessionCalculation) {
        put("durationMinutes", c.durationMinutes)
        put("engineVersion", c.engineVersion)
        // Ajouts du corpus v8 (ticket 084-c), écrits seulement hors de leur valeur commune : une séance à terre (vélo,
        // course, trail, prises toujours permises, aucun conseil, sudation dans l'air) garde exactement les clés du v7.
        (c.intakesDuring as? IntakesDuringEffort.None)?.let { put("intakesDuring", it.reason.name) }
        if (c.advice != SessionAdvice.NONE) put("advice", advice(c.advice))
        val carbs = c.carbs
        putJsonObject("carbs") {
            put("targetGramsPerHour", carbs.values.targetGramsPerHour)
            put("totalGrams", carbs.values.totalGrams)
            put("rawTargetGramsPerHour", carbs.values.rawTargetGramsPerHour)
            put("capped", carbs.values.capped)
            putSteps(carbs.steps)
            putCodes("warnings", carbs.warnings)
            putCodes("assumptions", carbs.assumptions)
            putJsonObject("recovery") {
                put("minCarbGrams", carbs.recovery.minCarbGrams)
                put("maxCarbGrams", carbs.recovery.maxCarbGrams)
                put("withinMinutes", carbs.recovery.withinMinutes)
            }
        }
        val hydration = c.hydration
        putJsonObject("hydration") {
            putHydrationValues(hydration.values)
            putJsonObject("conditions") {
                val k = hydration.conditions
                put("temperatureCelsius", k.temperatureCelsius)
                put("relativeHumidityPercent", k.relativeHumidityPercent)
                put("sweatProfile", k.sweatProfile.name)
                put("sweatSaltiness", k.sweatSaltiness.name)
                put("bodyMassKg", k.bodyMassKg)
                put("bodyMassEntered", k.bodyMassEntered)
                put("durationHours", k.durationHours)
                k.water?.let { water ->
                    putJsonObject("water") {
                        put("temperatureCelsius", water.temperatureCelsius)
                        put("wetsuit", water.wetsuit)
                    }
                }
            }
            putSteps(hydration.steps)
            putCodes("warnings", hydration.warnings)
            putCodes("assumptions", hydration.assumptions)
            put("engineVersion", hydration.engineVersion)
        }
        putCodes("warnings", c.warnings)
        putCodes("assumptions", c.assumptions)
    }

    internal fun JsonObjectBuilder.targets(t: CompositionTargets) {
        put("durationHours", t.durationHours)
        put("carbsGramsPerHour", t.carbsGramsPerHour)
        put("sessionCarbsSoftCapGramsPerHour", t.sessionCarbsSoftCapGramsPerHour)
        val hydration = t.hydration
        if (hydration == null) {
            put("hydration", JsonNull)
        } else {
            putJsonObject("hydration") { putHydrationValues(hydration.values) }
        }
    }

    internal fun JsonObjectBuilder.putHydrationValues(v: HydrationValues) {
        put("waterMlPerHour", v.waterMlPerHour)
        put("waterTotalMl", v.waterTotalMl)
        put("sodiumMgPerHour", v.sodiumMgPerHour)
        put("sodiumTotalMg", v.sodiumTotalMg)
        put("sweatRateMlPerHour", v.sweatRateMlPerHour)
        put("expectedBodyMassLossPercent", v.expectedBodyMassLossPercent)
    }

    /**
     * Composition (`FuelingViewModel`) puis échéancier et rappels (`ScheduleViewModel`, `LiveReminders`) d'une séance
     * (ou d'un segment de triathlon, ticket 085-c) de [sport], avec les réglages d'échéancier [schedule] ; [chosenInterval]
     * = intervalle imposé du cas (ticket 119), sinon `null`.
     */
    internal fun plan(
        sport: Sport,
        chosenInterval: Double?,
        parameters: EngineParameters,
        schedule: ScheduleParameters,
        targets: CompositionTargets,
        durationMinutes: Double
    ): JsonObject {
        val proposal = when (
            val result = PlanComposer(parameters.composition).proposePlan(GoldenProducts.FAVORITES, targets)
        ) {
            is EngineResult.Invalid -> return buildJsonObject { putCodes("errors", result.errors) }
            is EngineResult.Success -> result.value
        }
        // Sans boisson en continu (natation, ticket 084-c) : pas de piste de boisson ; boissons et sel sont des prises
        // de l'échéancier, aux créneaux des glucides (`windowsApplyToAllIntakes`). À terre : comme au v7.

        val continuous = parameters.rulesFor(sport).continuousHydration
        val track = if (continuous) HydrationRhythm(schedule).plan(proposal.lines, durationMinutes) else null
        val hydration = (track as? EngineResult.Success)?.value
        return buildJsonObject {
            putLines("lines", proposal.lines)
            putCodes("issues", proposal.issues)
            val e = proposal.evaluation
            putJsonObject("totals") {
                put("carbsGrams", e.totals.carbsGrams)
                put("waterMl", e.totals.waterMl)
                put("sodiumMg", e.totals.sodiumMg)
                put("fructoseGrams", e.totals.fructoseGrams)
                put("glucoseGrams", e.totals.glucoseGrams)
                put("unknownTypeCarbsGrams", e.totals.unknownTypeCarbsGrams)
            }
            putJsonArray("gauges") {
                e.gauges.forEach { g ->
                    addJsonArray {
                        add(g.nutrient.name)
                        add(g.plannedTotal)
                        add(g.targetTotal)
                        add(g.ratio)
                        add(g.status.name)
                    }
                }
            }
            putCodes("warnings", e.warnings)
            putJsonArray("itemWarnings") {
                e.itemWarnings.forEach { w ->
                    addJsonArray {
                        add(w.itemId)
                        add(w.code.name)
                    }
                }
            }
            putCodes("assumptions", e.assumptions)
            put("carbsSoftCapGramsPerHour", e.carbsSoftCapGramsPerHour)
            when (track) {
                null -> put("hydration", JsonNull)
                is EngineResult.Invalid -> putJsonObject("hydration") { putCodes("errors", track.errors) }
                is EngineResult.Success -> put("hydration", hydrationTrack(track.value))
            }
            val solids = if (continuous) proposal.lines.filter { !it.item.isDrink } else proposal.lines
            putJsonArray("intakes") {
                for (interval in INTERVALS) {
                    val result = IntakeScheduler(
                        schedule
                    ).schedule(solids, durationMinutes, GoldenProducts.NAMES, intervalOf(parameters, sport, interval))
                    add(intakes(interval, result, hydration))
                }
            }
            // Ticket 119 : intervalle choisi sur l'écran Horaires (passé tel quel, comme `ScheduleViewModel`).
            chosenInterval?.let { chosen ->
                val result = IntakeScheduler(schedule).schedule(solids, durationMinutes, GoldenProducts.NAMES, chosen)
                put("chosenInterval", intakes(chosen, result, hydration))
            }
        }
    }

    /**
     * Intervalle passé à l'échéancier pour la préférence [preference] du profil (ticket 084-c) : celui du sport s'il en
     * a un (natation, 30 min, prioritaire sur la préférence), sinon la préférence telle quelle (`null` : défaut des
     * paramètres), exactement comme au v7.
     */
    private fun intervalOf(parameters: EngineParameters, sport: Sport, preference: Double?): Double? =
        if (parameters.rulesFor(sport).intakeIntervalMinutes !=
            null
        ) {
            parameters.intervalFor(sport, preference)
        } else {
            preference
        }

    /** Conseils avant / après (ticket 084-c) : codes, collation `[min g, max g, fenêtre min]`, avertissements. */
    private fun advice(a: SessionAdvice): JsonObject = buildJsonObject {
        putCodes("before", a.before)
        a.snack?.let { s ->
            putJsonArray("snack") {
                add(s.minCarbGrams)
                add(s.maxCarbGrams)
                add(s.withinMinutesBefore)
            }
        }
        putCodes("after", a.after)
        putCodes("warnings", a.warnings)
    }

    private fun hydrationTrack(t: HydrationTrack): JsonObject = buildJsonObject {
        put("rhythmMinutes", t.rhythmMinutes)
        put("planned", t.planned)
        put("shortSession", t.shortSession)
        putLines("drinks", t.drinks)
        put("totalMl", t.totalMl)
        put("mlPerHour", t.mlPerHour)
        put("sipMl", t.sipMl)
        put("carbsGrams", t.carbsGrams)
        put("sodiumMg", t.sodiumMg)
        putJsonArray("sipTimes") { t.sipTimes.forEach { add(it) } }
        putJsonArray("containers") {
            t.containers.forEach { c ->
                addJsonArray {
                    add(c.number)
                    add(c.itemId)
                    add(c.volumeMl)
                    add(c.finishAtMinutes)
                }
            }
        }
    }

    /** Échéancier d'un intervalle et ses rappels, gorgées désactivées puis activées. */
    private fun intakes(interval: Double?, result: EngineResult<IntakeSchedule>, hydration: HydrationTrack?) =
        buildJsonObject {
            put("preference", interval)
            when (result) {
                is EngineResult.Invalid -> putCodes("errors", result.errors)

                is EngineResult.Success -> {
                    val s = result.value
                    put("intervalMinutes", s.intervalMinutes)
                    putJsonArray("intakes") {
                        s.intakes.forEach { intake ->
                            addJsonArray {
                                add(intake.atMinutes)
                                add(linesArray(intake.portions))
                            }
                        }
                    }
                    putLines("unplaced", s.unplaced)
                    putCodes("warnings", s.warnings)
                    for (sips in listOf(false, true)) {
                        val reminders = ReminderPlanner(s.parameters).plan(s, hydration, sips)
                        put(if (sips) "remindersWithSips" else "reminders", remindersArray(reminders))
                    }
                }
            }
        }

    /** Rappel = `[minute, n° de prise | null, + boire, n° de contenant | null, gorgée mL | null]`. */
    private fun remindersArray(reminders: List<PlannedReminder>): JsonArray = buildJsonArray {
        reminders.forEach { r ->
            addJsonArray {
                add(r.atMinutes)
                add(r.intake?.index)
                add(r.drink)
                add(r.container?.number)
                add(r.sipMl)
            }
        }
    }

    private fun linesArray(lines: List<PlanLine>): JsonArray = buildJsonArray {
        lines.forEach { line ->
            addJsonArray {
                add(line.item.id)
                add(line.quantity)
            }
        }
    }

    private fun JsonObjectBuilder.putLines(key: String, lines: List<PlanLine>) = put(key, linesArray(lines))

    internal fun JsonObjectBuilder.putCodes(key: String, codes: List<Enum<*>>) =
        putJsonArray(key) { codes.forEach { add(it.name) } }

    internal fun JsonObjectBuilder.putSteps(steps: List<CalcStep>) = putJsonArray("steps") {
        steps.forEach { step ->
            addJsonArray {
                add(step.id.name)
                add(step.value)
            }
        }
    }
}

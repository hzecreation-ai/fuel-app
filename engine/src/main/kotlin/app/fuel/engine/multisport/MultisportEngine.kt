package app.fuel.engine.multisport

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.session.SessionAdvice
import app.fuel.engine.session.SessionEngine
import app.fuel.engine.session.SessionResult

/**
 * Porte d'entrée du triathlon (ADR 014 § 2, ticket 085-c, moteur v10) : fonction pure, sans réseau, disque ni horloge.
 * Appelle [SessionEngine] **une fois par segment sportif** (ADR 013 § 2 : règles de `rulesFor(sport)`, durée du
 * segment, aucun changement de `SessionInput`), puis agrège selon le bloc `EngineParameters.multisport` (valeurs du PO
 * du 09/12/2026, fiche 085-a) :
 * 1. natation : aucune prise ; son déficit = besoin théorique de glucides de la nage (`SessionResult.theoreticalCarbs`) ;
 * 2. format court (durée totale ≤ 150 min, natation et transitions comprises) : vélo et course entre 30 et 60 g/h
 *    (plancher seulement au-delà de 75 min au total) ; ≤ 75 min au total : aucun glucide pendant ; segment vélo ou
 *    course ≤ 30 min : aucun glucide sur ce segment ;
 * 3. rattrapage : le déficit est réparti uniformément sur tout le vélo, glucides seulement, la cible horaire du vélo
 *    restant ≤ son plafond (étape `SOFT_CAP`, ramené à 60 g/h en format court) ; le reste est abandonné, signalé au-delà
 *    de 10 g ; eau et sodium jamais reportés ;
 * 4. course : pas de rattrapage, ses propres plafonds, et au plus 60 g/h (90 g/h si l'intestin est entraîné ;
 *    décision du porteur du 09/12/2026) ; T1 et T2 : aucune prise ;
 * 5. plafond total : glucides totaux ≤ plafond horaire × durée totale ([TotalCarbsCap]) ; s'il lie, le rattrapage est
 *    retiré d'abord, puis vélo et course sont réduits dans la même proportion (ordre d'application [P], fiche 085-c) ;
 *    eau : plafonds de chaque segment seulement ;
 * 6. avant / après une seule fois, ceux de la natation lus sur la durée totale (collation au plus tard 15 min avant le
 *    départ) ; récupération CAL-3 une fois ;
 * 7. réglages d'échéancier par segment : `scheduleFor(sport)`, vélo avec ses fenêtres du triathlon (15 / 0 min).
 *
 * Les tables qui dépendent de la durée sont lues sur la durée du segment (valeur 10 du PO), sauf le seuil du format
 * court et le plafond total (durée totale).
 */
class MultisportEngine(val parameters: EngineParameters = EngineParameters.DEFAULT) {
    private val session = SessionEngine(parameters)
    private val rules = parameters.multisport

    /**
     * Calcul d'un triathlon. Erreurs, sans doublon, dans l'ordre des segments : natation, T1, vélo, T2, course (celles de
     * chaque segment comme pour une séance simple ; transition négative ou non finie : `DURATION_NOT_POSITIVE`).
     */
    fun calculate(input: MultisportInput): EngineResult<MultisportResult> {
        val swim = session.calculate(input.swim)
        val bike = session.calculate(input.bike)
        val run = session.calculate(input.run)
        val errors = errorsOf(swim) + transitionErrors(input.t1Minutes) + errorsOf(bike) +
            transitionErrors(input.t2Minutes) + errorsOf(run)
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors.distinct())
        return EngineResult.Success(aggregate(input, successOf(swim), successOf(bike), successOf(run)))
    }

    private fun aggregate(
        input: MultisportInput,
        swim: SessionResult,
        bike: SessionResult,
        run: SessionResult
    ): MultisportResult {
        val totalMinutes = swim.durationMinutes + input.t1Minutes + bike.durationMinutes + input.t2Minutes +
            run.durationMinutes
        val shortFormat = totalMinutes <= rules.shortFormatMaxTotalMinutes
        val bikePlan = plan(bike, totalMinutes, shortFormat)
        val runCap = if (input.run.athlete.trainedGut) {
            rules.trainedGutRunCarbCapGramsPerHour
        } else {
            rules.runCarbCapGramsPerHour
        }
        val runPlan = plan(run, totalMinutes, shortFormat, legCap = runCap)
        // Natation du triathlon : toujours sans prise (contrat de `MultisportInput`), donc un besoin théorique.
        val deficit = swim.theoreticalCarbs!!.totalGrams
        val split = split(totalMinutes, shortFormat, input.bike.athlete.trainedGut, deficit, bikePlan, runPlan)

        val bikeAdjustments = bikePlan.adjustments + listOfNotNull(
            CarbAdjustment.CATCH_UP.takeIf { split.added > 0.0 },
            CarbAdjustment.TOTAL_CAP.takeIf { split.offered > split.added || split.factor < 1.0 }
        )
        val runAdjustments = runPlan.adjustments + listOfNotNull(CarbAdjustment.TOTAL_CAP.takeIf { split.factor < 1.0 })
        val swimSegment = MultisportSegmentResult(
            MultisportLeg.SWIM,
            withoutSwimDetail(swim),
            parameters.scheduleFor(Sport.SWIMMING),
            swim.carbs.values.targetGramsPerHour,
            emptyList()
        )
        val bikeSegment = MultisportSegmentResult(
            MultisportLeg.BIKE,
            withCarbs(bike, split.bikeRate, bikePlan.softCap),
            bikeSchedule(),
            bike.carbs.values.targetGramsPerHour,
            bikeAdjustments
        )
        val runSegment = MultisportSegmentResult(
            MultisportLeg.RUN,
            withCarbs(run, split.runRate, runPlan.softCap),
            parameters.scheduleFor(Sport.RUNNING),
            run.carbs.values.targetGramsPerHour,
            runAdjustments
        )
        val results = listOf(swimSegment, bikeSegment, runSegment).map { it.result }
        val dropped = deficit - split.added
        return MultisportResult(
            swim = swimSegment,
            t1Minutes = input.t1Minutes,
            bike = bikeSegment,
            t2Minutes = input.t2Minutes,
            run = runSegment,
            totalDurationMinutes = totalMinutes,
            shortFormat = shortFormat,
            catchUp = CatchUp(deficit, split.added, dropped),
            totalCarbsCap = split.cap,
            totals = MultisportTotals(
                durationMinutes = totalMinutes,
                carbsGrams = results.sumOf { it.carbs.values.totalGrams },
                waterMl = results.sumOf { it.hydration.values.waterTotalMl },
                sodiumMg = results.sumOf { it.hydration.values.sodiumTotalMg }
            ),
            advice = advice(input, totalMinutes),
            recovery = bike.carbs.recovery,
            warnings = listOfNotNull(
                MultisportWarning.CATCH_UP_SURPLUS_DROPPED.takeIf { dropped > rules.catchUpSurplusWarningGrams }
            ),
            engineVersion = ENGINE_VERSION,
            parameters = parameters
        )
    }

    /**
     * Cible d'un segment vélo ou course avant rattrapage et plafond total. Hors format court : celle de
     * [SessionEngine] et son plafond, abaissés au plafond propre au segment [legCap] (course : 60 ou 90 g/h). Format
     * court : aucun glucide (total ≤ 75 min, puis segment ≤ 30 min), sinon la cible
     * ramenée entre le plancher et le plafond du format court ; plafond du segment ramené à celui du format court.
     */
    private fun plan(
        result: SessionResult,
        totalMinutes: Double,
        shortFormat: Boolean,
        legCap: Double = Double.POSITIVE_INFINITY
    ): SegmentPlan {
        val base = result.carbs.values.targetGramsPerHour
        // Vélo et course ont toujours leurs prises permises, donc l'étape « Plafond » (plafond retenu du segment).
        val cap = minOf(result.carbs.steps.first { it.id == StepId.SOFT_CAP }.value, legCap)
        val hours = result.durationMinutes / MINUTES_PER_HOUR
        if (!shortFormat) {
            // Cible de `SessionEngine` déjà sous le plafond du sport : seul [legCap] peut lier ici.
            return if (base > cap) {
                SegmentPlan(cap, cap, cap, listOf(CarbAdjustment.RUN_CAP), hours)
            } else {
                SegmentPlan(base, cap, cap, emptyList(), hours)
            }
        }
        val shortCap = minOf(cap, rules.shortFormatMaxCarbsGramsPerHour)
        val min = rules.shortFormatMinCarbsGramsPerHour
        val max = rules.shortFormatMaxCarbsGramsPerHour
        return when {
            totalMinutes <= rules.shortFormatNoCarbsMaxTotalMinutes ->
                SegmentPlan(0.0, 0.0, shortCap, listOf(CarbAdjustment.SHORT_FORMAT_NO_CARBS), hours)

            result.durationMinutes <= rules.shortFormatNoCarbsMaxSegmentMinutes ->
                SegmentPlan(0.0, 0.0, shortCap, listOf(CarbAdjustment.SHORT_SEGMENT_NO_CARBS), hours)

            base < min -> SegmentPlan(min, shortCap, shortCap, listOf(CarbAdjustment.SHORT_FORMAT_FLOOR), hours)

            base > max -> SegmentPlan(max, shortCap, shortCap, listOf(CarbAdjustment.SHORT_FORMAT_CAP), hours)

            else -> SegmentPlan(base, shortCap, shortCap, emptyList(), hours)
        }
    }

    /**
     * Rattrapage puis plafond total. Rattrapage proposé ([Split.offered]) = min(déficit, place sous le plafond horaire
     * du vélo × durée du vélo). Plafond total : s'il est dépassé, le rattrapage est retiré d'abord ; s'il l'est encore,
     * vélo et course sont réduits dans la même proportion ([Split.factor]).
     */
    private fun split(
        totalMinutes: Double,
        shortFormat: Boolean,
        trainedGut: Boolean,
        deficit: Double,
        bike: SegmentPlan,
        run: SegmentPlan
    ): Split {
        val offered = minOf(deficit, maxOf(0.0, bike.catchUpCap - bike.rate) * bike.hours)
        val totalHours = totalMinutes / MINUTES_PER_HOUR
        val capPerHour = if (shortFormat) {
            rules.shortFormatMaxCarbsGramsPerHour
        } else {
            parameters.cycling.softCapAt(totalHours, trainedGut)
        }
        val capGrams = capPerHour * totalHours
        val baseGrams = bike.rate * bike.hours + run.rate * run.hours
        val excess = maxOf(0.0, baseGrams + offered - capGrams)
        val added = offered - minOf(excess, offered)
        val remaining = excess - (offered - added)
        val factor = if (remaining > EPSILON) (baseGrams - remaining) / baseGrams else 1.0
        return Split(
            offered = offered,
            added = added,
            factor = factor,
            bikeRate = bike.rate * factor + added / bike.hours,
            runRate = run.rate * factor,
            cap = TotalCarbsCap(capPerHour, capGrams, (offered - added) + baseGrams * (1.0 - factor))
        )
    }

    /**
     * Résultat d'un segment avec la cible de glucides [rate] retenue par le triathlon et le plafond effectif [softCap] :
     * valeurs et étapes `SOFT_CAP`, `TARGET_PER_HOUR`, `TOTAL` mises à jour (le reste du calcul du segment est gardé).
     * Inchangé si la cible et le plafond ne bougent pas.
     */
    private fun withCarbs(result: SessionResult, rate: Double, softCap: Double): SessionResult {
        val carbs = result.carbs
        val unchanged = rate == carbs.values.targetGramsPerHour &&
            softCap == carbs.steps.first { it.id == StepId.SOFT_CAP }.value
        if (unchanged) return result
        val total = rate * result.durationMinutes / MINUTES_PER_HOUR
        val steps = carbs.steps.map { step ->
            when (step.id) {
                StepId.SOFT_CAP -> step.copy(value = softCap)
                StepId.TARGET_PER_HOUR -> step.copy(value = rate)
                StepId.TOTAL -> step.copy(value = total)
                else -> step
            }
        }
        return result.copy(
            carbs = carbs.copy(values = carbs.values.copy(targetGramsPerHour = rate, totalGrams = total), steps = steps)
        )
    }

    /**
     * Natation du triathlon (ADR 014 § 3) : ni conseil propre (ceux de la séance sont rendus une fois), ni avertissement
     * « accompagnateur », ni détail de la sueur de la nage (étapes, avertissements, hypothèses de l'eau : la température
     * de l'eau n'est pas saisie, l'estimation ne change aucune consigne).
     */
    private fun withoutSwimDetail(swim: SessionResult): SessionResult = swim.copy(
        advice = SessionAdvice.NONE,
        hydration = swim.hydration.copy(steps = emptyList(), warnings = emptyList(), assumptions = emptyList())
    )

    /** Vélo du triathlon : fenêtres sans glucides du bloc `multisport` (15 min au début, rien à la fin). */
    private fun bikeSchedule(): ScheduleParameters = parameters.scheduleFor(Sport.CYCLING).copy(
        noCarbFirstMinutes = rules.bikeNoCarbFirstMinutes,
        noCarbLastMinutes = rules.bikeNoCarbLastMinutes
    )

    /** Conseils de la natation sur la durée totale, sans avertissement, collation au plus tard avant le départ. */
    private fun advice(input: MultisportInput, totalMinutes: Double): SessionAdvice {
        val advice = session.advice(parameters.rulesFor(Sport.SWIMMING), totalMinutes, input.swim)
        return advice.copy(
            snack = advice.snack?.copy(latestMinutesBefore = rules.snackLatestMinutesBefore),
            warnings = emptyList()
        )
    }

    private fun errorsOf(result: EngineResult<SessionResult>): List<InputError> =
        (result as? EngineResult.Invalid)?.errors.orEmpty()

    /** Résultat d'un segment sans erreur (appelé seulement quand [errorsOf] est vide pour les trois). */
    private fun successOf(result: EngineResult<SessionResult>): SessionResult = (result as EngineResult.Success).value

    private fun transitionErrors(minutes: Double): List<InputError> =
        listOfNotNull(InputError.DURATION_NOT_POSITIVE.takeUnless { minutes.isFinite() && minutes >= 0.0 })

    /**
     * Segment vélo ou course avant rattrapage : cible [rate], plafond horaire du rattrapage [catchUpCap] (0 sans glucide),
     * plafond effectif écrit dans l'étape `SOFT_CAP` ([softCap]), règles appliquées, durée [hours].
     */
    private data class SegmentPlan(
        val rate: Double,
        val catchUpCap: Double,
        val softCap: Double,
        val adjustments: List<CarbAdjustment>,
        val hours: Double
    )

    /** Répartition finale : rattrapage proposé / retenu, facteur du plafond total, cibles du vélo et de la course. */
    private data class Split(
        val offered: Double,
        val added: Double,
        val factor: Double,
        val bikeRate: Double,
        val runRate: Double,
        val cap: TotalCarbsCap
    )

    private companion object {
        /** En dessous, un dépassement du plafond total est une erreur d'arrondi. */
        const val EPSILON = 1e-9
    }
}

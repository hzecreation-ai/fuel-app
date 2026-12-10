package app.fuel.engine.multisport

import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.ScheduleParameters
import app.fuel.engine.Sport
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode
import app.fuel.engine.WaterVenue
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
 * 8. perte de poids attendue **cumulée** (ticket 123, moteur v11) : natation, T1, vélo, T2, course ; `EXPECTED_LOSS_ABOVE_TARGET`
 *    émis une fois pour le triathlon (`MultisportResult.hydrationWarnings`), jamais par segment.
 * 9. marge d'eau **partagée** (ticket 124, moteur v12) : 2 % du poids pour tout le triathlon, moins les pertes de la
 *    natation et des transitions ; le reste réparti entre vélo et course au prorata de leur sueur estimée
 *    ([SharedFluidDeficit]). Vélo et course sont donc calculés deux fois par [SessionEngine] : seuls (sueur, pour la
 *    marge), puis avec leur part comme déficit toléré (même `SessionInput`, garde-fous de l'eau inchangés).
 * 10. eau de la course du triathlon au plus `runMaxWaterMlPerHour` (800 mL/h, décision du porteur du 10/12/2026,
 *    recette PO du ticket 124) : l'eau de la course au-delà (mL) est reportée sur le vélo (sa part de la marge baisse
 *    d'autant, jamais sous 0), dans ses garde-fous ; ce que le vélo ne peut pas boire reste en perte.
 *
 * Les tables qui dépendent de la durée sont lues sur la durée du segment (valeur 10 du PO), sauf le seuil du format
 * court et le plafond total (durée totale).
 */
class MultisportEngine(val parameters: EngineParameters = EngineParameters.DEFAULT) {
    private val session = SessionEngine(parameters)
    private val rules = parameters.multisport

    /**
     * Calcul d'un triathlon. Triathlon incohérent (contrat de [MultisportInput] : sports, natation en eau libre sans
     * ravitaillement) : `MULTISPORT_INCONSISTENT` seul. Sinon, erreurs, sans doublon, dans l'ordre des segments :
     * natation, T1, vélo, T2, course (celles de chaque segment comme pour une séance simple ; transition négative ou non
     * finie : `DURATION_NOT_POSITIVE`). Enfin, règles des sports qui ne se prêtent pas au triathlon (natation avec prises
     * pendant, vélo ou course sans prises pendant) : `MULTISPORT_INCONSISTENT`. Jamais d'exception.
     */
    fun calculate(input: MultisportInput): EngineResult<MultisportResult> {
        if (!consistent(input)) return EngineResult.Invalid(listOf(InputError.MULTISPORT_INCONSISTENT))
        val swim = session.calculate(input.swim)
        val bike = session.calculate(input.bike)
        val run = session.calculate(input.run)
        val errors = errorsOf(swim) + transitionErrors(input.t1Minutes) + errorsOf(bike) +
            transitionErrors(input.t2Minutes) + errorsOf(run)
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors.distinct())
        val swimResult = successOf(swim)
        val shares = sharedFluidDeficit(swimResult, input.t1Minutes, successOf(bike), input.t2Minutes, successOf(run))
        // Ticket 124 : vélo et course recalculés avec leur part de la marge (même saisie, donc toujours acceptés) ;
        // l'eau de la course au-delà de son plafond du triathlon est reportée sur le vélo.
        val sharedRun = successOf(session.calculate(input.run, shares.runShareMl))
        val margin = withRunWaterCap(shares, sharedRun)
        val runResult = if (margin.movedToBikeMl > 0.0) {
            successOf(session.calculate(input.run, margin.runMl))
        } else {
            sharedRun
        }
        val bikeResult = successOf(session.calculate(input.bike, margin.bikeMl))
        return aggregate(input, swimResult, bikeResult, runResult, margin)
            ?.let { EngineResult.Success(it) }
            ?: EngineResult.Invalid(listOf(InputError.MULTISPORT_INCONSISTENT))
    }

    /** Sports des segments ([MultisportLeg]) ; natation en eau libre sans ravitaillement (décision du porteur). */
    private fun consistent(input: MultisportInput): Boolean =
        input.swim.sport == MultisportLeg.SWIM.sport && input.bike.sport == MultisportLeg.BIKE.sport &&
            input.run.sport == MultisportLeg.RUN.sport && input.swim.water?.venue == WaterVenue.OPEN_WATER &&
            !input.swim.feedSupport

    /**
     * Agrégation des trois segments ; `null` si les règles des sports ne s'y prêtent pas : natation sans besoin théorique
     * (prises pendant permises), vélo ou course sans étape `SOFT_CAP` (prises pendant refusées).
     */
    private fun aggregate(
        input: MultisportInput,
        swim: SessionResult,
        bike: SessionResult,
        run: SessionResult,
        margin: SharedFluidDeficit
    ): MultisportResult? {
        val totalMinutes = swim.durationMinutes + input.t1Minutes + bike.durationMinutes + input.t2Minutes +
            run.durationMinutes
        val shortFormat = totalMinutes <= rules.shortFormatMaxTotalMinutes
        val runCap = if (input.run.athlete.trainedGut) {
            rules.trainedGutRunCarbCapGramsPerHour
        } else {
            rules.runCarbCapGramsPerHour
        }
        val bikePlan = plan(bike, totalMinutes, shortFormat) ?: return null
        val runPlan = plan(run, totalMinutes, shortFormat, legCap = runCap) ?: return null
        // Natation du triathlon : sans prise avec les règles livrées, donc un besoin théorique.
        val deficit = swim.theoreticalCarbs?.totalGrams ?: return null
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
            // Besoin du vélo avant tout plafond : le sien et tout le déficit de la natation réparti sur le vélo.
            withoutLossWarning(
                withCarbs(
                    bike,
                    split.bikeRate,
                    bikePlan.softCap,
                    bike.carbs.values.rawTargetGramsPerHour + deficit / bikePlan.hours
                )
            ),
            bikeSchedule(),
            bike.carbs.values.targetGramsPerHour,
            bikeAdjustments
        )
        val runSegment = MultisportSegmentResult(
            MultisportLeg.RUN,
            withoutLossWarning(withCarbs(run, split.runRate, runPlan.softCap, run.carbs.values.rawTargetGramsPerHour)),
            parameters.scheduleFor(Sport.RUNNING),
            run.carbs.values.targetGramsPerHour,
            runAdjustments
        )
        val results = listOf(swimSegment, bikeSegment, runSegment).map { it.result }
        val dropped = deficit - split.added
        val loss = expectedLoss(swim, input.t1Minutes, bike, input.t2Minutes, run)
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
            expectedBodyMassLoss = loss,
            hydrationWarnings = listOfNotNull(WarningCode.EXPECTED_LOSS_ABOVE_TARGET.takeIf { loss.aboveTarget }),
            sharedFluidDeficit = margin,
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
    ): SegmentPlan? {
        val base = result.carbs.values.targetGramsPerHour
        // Étape « Plafond » (plafond retenu du segment) : présente si les prises pendant sont permises ; sinon `null`.
        val sportCap = result.carbs.steps.firstOrNull { it.id == StepId.SOFT_CAP }?.value ?: return null
        val cap = minOf(sportCap, legCap)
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
     * Résultat d'un segment avec la cible de glucides [rate] retenue par le triathlon, le plafond effectif [softCap] et
     * le besoin avant tout plafond [rawTarget] (contrat de `MultisportSegmentResult.result`, BUG-211) :
     * - valeurs : cible, total, `rawTargetGramsPerHour` = [rawTarget], `capped` = 0 < [rate] < [rawTarget] (à
     *   [EPSILON] près : un plafond a réduit la cible ; une cible mise à 0 par une règle n'est pas « plafonnée ») ;
     * - étapes `SOFT_CAP`, `TARGET_PER_HOUR`, `TOTAL` mises à jour, les autres gardées ;
     * - avertissements : `CAPPED_AT_SOFT_CAP` si et seulement si `capped` (gardé à sa place, sinon ajouté à la fin) ;
     *   `SHORT_SESSION_NO_INTAKE` retiré si la cible est positive ; les autres gardés.
     * Un segment que le triathlon ne change pas ressort identique à la séance simple.
     */
    private fun withCarbs(result: SessionResult, rate: Double, softCap: Double, rawTarget: Double): SessionResult {
        val carbs = result.carbs
        // Cible inchangée : total du segment seul gardé tel quel (pas d'écart d'arrondi avec la séance simple).
        val total = if (rate == carbs.values.targetGramsPerHour) {
            carbs.values.totalGrams
        } else {
            rate * result.durationMinutes / MINUTES_PER_HOUR
        }
        val capped = rate > 0.0 && rate < rawTarget - EPSILON
        val steps = carbs.steps.map { step ->
            when (step.id) {
                StepId.SOFT_CAP -> step.copy(value = softCap)
                StepId.TARGET_PER_HOUR -> step.copy(value = rate)
                StepId.TOTAL -> step.copy(value = total)
                else -> step
            }
        }
        val kept = carbs.warnings.filter { warning ->
            when (warning) {
                WarningCode.CAPPED_AT_SOFT_CAP -> capped
                WarningCode.SHORT_SESSION_NO_INTAKE -> rate == 0.0
                else -> true
            }
        }
        val warnings = if (capped && WarningCode.CAPPED_AT_SOFT_CAP !in kept) {
            kept + WarningCode.CAPPED_AT_SOFT_CAP
        } else {
            kept
        }
        val values = carbs.values.copy(
            targetGramsPerHour = rate,
            totalGrams = total,
            rawTargetGramsPerHour = rawTarget,
            capped = capped
        )
        return result.copy(carbs = carbs.copy(values = values, steps = steps, warnings = warnings))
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

    /**
     * Vélo ou course du triathlon (ticket 123) : sans `EXPECTED_LOSS_ABOVE_TARGET`, jugé sur le triathlon entier
     * ([expectedLoss]) ; le reste de l'eau et du sodium du segment est inchangé.
     */
    private fun withoutLossWarning(result: SessionResult): SessionResult = result.copy(
        hydration = result.hydration.copy(
            warnings = result.hydration.warnings.filterNot { it == WarningCode.EXPECTED_LOSS_ABOVE_TARGET }
        )
    )

    /**
     * Marge d'eau partagée (ticket 124, moteur v12), lue sur les segments calculés seuls (la sueur ne dépend pas du
     * déficit toléré) : 2 % du poids − perte de la natation − perte de T1 et T2 (comme [expectedLoss]) ; le reste, s'il
     * est positif, réparti entre vélo et course au prorata de leur sueur estimée (débit × durée ; toujours > 0 : facteurs
     * de sudation > 0 vérifiés par `HydrationParameters`). Reste ≤ 0 : 0 mL chacun, l'eau vise le plafond du segment.
     */
    private fun sharedFluidDeficit(
        swim: SessionResult,
        t1Minutes: Double,
        bike: SessionResult,
        t2Minutes: Double,
        run: SessionResult
    ): SharedFluidDeficit {
        val allowed =
            parameters.hydration.allowedBodyMassLossFraction * bike.hydration.conditions.bodyMassKg * ML_PER_KG
        val swimMl = segmentLossMl(swim)
        val transitionsMl = transitionLossMl(bike, t1Minutes) + transitionLossMl(run, t2Minutes)
        val remaining = allowed - swimMl - transitionsMl
        val bikeSweat = sweatMl(bike)
        val runSweat = sweatMl(run)
        val shared = maxOf(0.0, remaining)
        val bikeShare = shared * bikeSweat / (bikeSweat + runSweat)
        val runShare = shared * runSweat / (bikeSweat + runSweat)
        return SharedFluidDeficit(
            allowedMl = allowed,
            swimMl = swimMl,
            transitionsMl = transitionsMl,
            remainingMl = remaining,
            bikeShareMl = bikeShare,
            runShareMl = runShare,
            runWaterCapMlPerHour = rules.runMaxWaterMlPerHour,
            movedToBikeMl = 0.0,
            bikeMl = bikeShare,
            runMl = runShare
        )
    }

    /**
     * Plafond d'eau de la course du triathlon (recette PO du ticket 124) sur la course calculée avec sa part [run] :
     * eau ≤ plafond, rien ne change ; au-delà, la course reçoit le déficit toléré qui ramène son eau au plafond
     * ((sueur − plafond) × durée), et l'eau retirée ((eau − plafond) × durée) est retirée de la part du vélo (au plus
     * jusqu'à 0 : le vélo boit alors à son plafond, ses garde-fous décident).
     */
    private fun withRunWaterCap(shares: SharedFluidDeficit, run: SessionResult): SharedFluidDeficit {
        val cap = shares.runWaterCapMlPerHour
        val water = run.hydration.values.waterMlPerHour
        if (water <= cap) return shares
        val hours = run.hydration.conditions.durationHours
        val moved = (water - cap) * hours
        return shares.copy(
            movedToBikeMl = moved,
            bikeMl = maxOf(0.0, shares.bikeShareMl - moved),
            runMl = (run.hydration.values.sweatRateMlPerHour - cap) * hours
        )
    }

    /** Sueur estimée d'un segment sportif (mL) : débit × durée du calcul d'eau du segment. */
    private fun sweatMl(result: SessionResult): Double =
        result.hydration.values.sweatRateMlPerHour * result.hydration.conditions.durationHours

    /** Perte d'une transition (ticket 123) : aucune boisson, sueur au débit du segment suivant [next]. */
    private fun transitionLossMl(next: SessionResult, minutes: Double): Double =
        next.hydration.values.sweatRateMlPerHour * minutes / MINUTES_PER_HOUR

    /**
     * Perte de poids attendue cumulée (ticket 123) sur les segments rendus (vélo et course avec leur part de la marge,
     * ticket 124 ; les règles des glucides du triathlon ne touchent ni l'eau ni la sueur) : segment sportif = (sueur −
     * eau prévue) × durée du segment (natation : eau à 0) ; transition = sueur du segment suivant × durée de la
     * transition (aucune boisson). Seuil : celui de la séance simple
     * (`hydration.allowedBodyMassLossFraction`), même comparaison stricte à [EPSILON] près.
     */
    private fun expectedLoss(
        swim: SessionResult,
        t1Minutes: Double,
        bike: SessionResult,
        t2Minutes: Double,
        run: SessionResult
    ): ExpectedBodyMassLoss {
        val swimMl = segmentLossMl(swim)
        val t1Ml = transitionLossMl(bike, t1Minutes)
        val bikeMl = segmentLossMl(bike)
        val t2Ml = transitionLossMl(run, t2Minutes)
        val runMl = segmentLossMl(run)
        val totalMl = swimMl + t1Ml + bikeMl + t2Ml + runMl
        val bodyMass = bike.hydration.conditions.bodyMassKg
        val percent = totalMl / (bodyMass * ML_PER_KG) * PERCENT
        val target = parameters.hydration.allowedBodyMassLossFraction * PERCENT
        return ExpectedBodyMassLoss(
            swimMl = swimMl,
            t1Ml = t1Ml,
            bikeMl = bikeMl,
            t2Ml = t2Ml,
            runMl = runMl,
            totalMl = totalMl,
            bodyMassKg = bodyMass,
            percent = percent,
            targetPercent = target,
            aboveTarget = percent > target + EPSILON
        )
    }

    /** Perte attendue d'un segment sportif (mL) : (sueur − eau prévue) × durée du calcul d'eau du segment. */
    private fun segmentLossMl(result: SessionResult): Double {
        val values = result.hydration.values
        return (values.sweatRateMlPerHour - values.waterMlPerHour) * result.hydration.conditions.durationHours
    }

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

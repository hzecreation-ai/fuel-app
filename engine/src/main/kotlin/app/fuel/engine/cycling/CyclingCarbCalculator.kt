package app.fuel.engine.cycling

import app.fuel.engine.AssumptionCode
import app.fuel.engine.CalcStep
import app.fuel.engine.CyclingParameters
import app.fuel.engine.ENGINE_VERSION
import app.fuel.engine.EngineParameters
import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.RecoveryParameters
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.TableRange
import app.fuel.engine.WarningCode
import app.fuel.engine.recovery.RecoveryAdvice
import app.fuel.engine.recovery.RecoveryAdvisor

/** Valeurs finales du calcul glucidique (non arrondies : l'arrondi d'affichage relève de `:app`). */
data class CarbValues(
    /** Cible retenue, en g/h (≤ plafond doux). */
    val targetGramsPerHour: Double,
    /** Total sur la séance, en g. */
    val totalGrams: Double,
    /** Cible avant plafond, en g/h. */
    val rawTargetGramsPerHour: Double,
    /** Vrai si la cible a été plafonnée (CAL-1 CA3). */
    val capped: Boolean
)

/**
 * Résultat du calcul glucidique : valeurs, étapes (« Détail du calcul »), avertissements et hypothèses
 * (ADR 006), avec la version du moteur et les paramètres utilisés (reproductibilité, PRO-3 CA2).
 */
data class CarbResult(
    val values: CarbValues,
    val steps: List<CalcStep>,
    val warnings: List<WarningCode>,
    val assumptions: List<AssumptionCode>,
    val engineVersion: Int,
    val parameters: CyclingParameters,
    /** Conseil de récupération (CAL-3 CA1, ticket 004). */
    val recovery: RecoveryAdvice
) {
    /** Valeur d'une étape, ou `null` si elle n'a pas eu lieu (ex. Pmoy quand le travail prévu est fourni). */
    fun step(id: StepId): Double? = steps.firstOrNull { it.id == id }?.value
}

/**
 * Calcul des glucides d'une sortie vélo avec puissance (CAL-1) — méthode de Pulford « étendue ».
 *
 * Méthode de base : Adam Pulford, entraîneur chez CTS (Carmichael Training Systems), propose de dimensionner
 * l'apport glucidique à partir du travail mesuré par le capteur de puissance (kJ/h ≈ kcal/h), de la part de
 * cette énergie fournie par les glucides selon l'intensité, puis d'une fraction à remplacer selon la durée
 * (articles de trainright.com et podcast « The Time-Crunched Cyclist », ép. 200 « How to Personalize Fueling
 * and Training with Kilojoules »). Réimplémentation originale du principe ; tables et plafond paramétrables
 * ([CyclingParameters], sources dans leur KDoc et dans `engine/SOURCES.md`).
 *
 * Étapes (architecture §6.1) :
 * 1. NP = IF × FTP (ou Pmoy × VI) ; IF = NP / FTP.
 * 2. Pmoy = NP / VI ⇒ kJ/h = Pmoy × 3,6 — ou kJ/h = joules / 1 000 / durée si le travail prévu est fourni.
 * 3. Dépense kcal/h = kJ/h × kcal/kJ (≈ 1).
 * 4. Part glucidique = f(IF). 5. Glucides oxydés g/h = kcal/h × part / 4.
 * 6. Facteur = f(durée). 7. Cible = min(oxydés × facteur, plafond). 8. Total = cible × durée.
 *
 * Plafond (ticket 097) : min(plafond absolu, plafond selon la durée) — 60 g/h jusqu'à 1 h 15, 80 g/h à 2 h, 90 g/h
 * à partir de 2 h 30 ; si l'intestin est entraîné, montée linéaire de 60 g/h à 1 h 15 jusqu'à 120 g/h à 2 h 30
 * ([CyclingParameters.softCapAt]).
 *
 * Fonction pure : aucun accès réseau, disque ni horloge (CAL-1 CA5).
 *
 * `internal` à `:engine` (ticket 111, ADR 013 § 3) : hors du moteur, le calcul d'une séance passe par `SessionEngine`.
 */
internal class CyclingCarbCalculator(
    private val parameters: CyclingParameters = EngineParameters.DEFAULT.cycling,
    recoveryParameters: RecoveryParameters = EngineParameters.DEFAULT.recovery
) {
    private val recoveryAdvisor = RecoveryAdvisor(recoveryParameters)

    fun calculate(input: CyclingInput): EngineResult<CarbResult> {
        val errors = validate(input)
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)

        val steps = mutableListOf<CalcStep>()
        val warnings = mutableListOf<WarningCode>()
        val assumptions = mutableListOf<AssumptionCode>()
        fun step(id: StepId, value: Double, unit: StepUnit) = value.also { steps += CalcStep(id, it, unit) }

        val durationHours = step(StepId.DURATION, input.durationMinutes / MINUTES_PER_HOUR, StepUnit.HOURS)

        val intensity = input.intensity
        val providedVi = when (intensity) {
            is CyclingIntensity.ByIntensityFactor -> intensity.variabilityIndex
            is CyclingIntensity.ByAveragePower -> intensity.variabilityIndex
        }
        val vi = providedVi ?: parameters.defaultVariabilityIndex
        // Le VI n'intervient que pour passer de Pmoy à NP (saisie Pmoy) ou de NP à Pmoy (sans travail prévu).
        val viUsed = intensity is CyclingIntensity.ByAveragePower || input.plannedWorkJoules == null
        if (viUsed && providedVi == null) assumptions += AssumptionCode.DEFAULT_VARIABILITY_INDEX

        val normalizedPower = when (intensity) {
            is CyclingIntensity.ByIntensityFactor -> intensity.intensityFactor * input.ftpWatts
            is CyclingIntensity.ByAveragePower -> intensity.averagePowerWatts * vi
        }
        step(StepId.NORMALIZED_POWER, normalizedPower, StepUnit.WATTS)
        val intensityFactor = step(StepId.INTENSITY_FACTOR, normalizedPower / input.ftpWatts, StepUnit.RATIO)
        if (viUsed) step(StepId.VARIABILITY_INDEX, vi, StepUnit.RATIO)

        val workKjPerHour = if (input.plannedWorkJoules != null) {
            assumptions += AssumptionCode.PLANNED_WORK_USED
            // Cohérence travail prévu / intensité : Pmoy implicite au-dessus de NP (VI implicite < 1) ou
            // en dessous de NP / VI max (VI implicite trop élevé), au-delà de la tolérance.
            val impliedAveragePower = input.plannedWorkJoules / (durationHours * SECONDS_PER_HOUR)
            val tolerance = parameters.plannedWorkTolerance
            val tooHigh = impliedAveragePower > normalizedPower * (1.0 + tolerance)
            val tooLow = impliedAveragePower < normalizedPower / parameters.maxVariabilityIndex * (1.0 - tolerance)
            if (tooHigh || tooLow) warnings += WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY
            step(
                StepId.WORK_PER_HOUR_FROM_PLANNED_WORK,
                input.plannedWorkJoules / JOULES_PER_KILOJOULE / durationHours,
                StepUnit.KILOJOULES_PER_HOUR
            )
        } else {
            val averagePower = step(StepId.AVERAGE_POWER, normalizedPower / vi, StepUnit.WATTS)
            step(
                StepId.WORK_PER_HOUR,
                averagePower * SECONDS_PER_HOUR / JOULES_PER_KILOJOULE,
                StepUnit.KILOJOULES_PER_HOUR
            )
        }

        assumptions += AssumptionCode.MECHANICAL_WORK_AS_KCAL
        val kcalPerHour =
            step(StepId.ENERGY_PER_HOUR, workKjPerHour * parameters.kcalPerMechanicalKj, StepUnit.KCAL_PER_HOUR)

        val shareLookup = parameters.carbShareByIntensityFactor.lookup(intensityFactor)
        when (shareLookup.range) {
            TableRange.BELOW -> warnings += WarningCode.INTENSITY_BELOW_TABLE
            TableRange.ABOVE -> warnings += WarningCode.INTENSITY_ABOVE_TABLE
            TableRange.WITHIN -> Unit
        }
        val carbShare = step(StepId.CARB_SHARE, shareLookup.value, StepUnit.RATIO)
        val oxidized = step(
            StepId.CARBS_OXIDIZED_PER_HOUR,
            kcalPerHour * carbShare / parameters.kcalPerGramCarb,
            StepUnit.GRAMS_PER_HOUR
        )

        val factorLookup = parameters.replacementFactorByDurationHours.lookup(durationHours)
        if (factorLookup.range == TableRange.ABOVE) warnings += WarningCode.DURATION_ABOVE_TABLE
        val factor = step(StepId.REPLACEMENT_FACTOR, factorLookup.value, StepUnit.RATIO)

        val raw = step(StepId.RAW_TARGET_PER_HOUR, oxidized * factor, StepUnit.GRAMS_PER_HOUR)
        // Ticket 097 : plafond selon la durée (et le réglage « intestin entraîné »), borné par le plafond absolu ;
        // ticket 111 : et par le plafond propre au sport, s'il y en a un (étape = plafond retenu).
        val methodCap = parameters.softCapAt(durationHours, input.trainedGut)
        val cap = step(
            StepId.SOFT_CAP,
            input.sportSoftCapGramsPerHour?.let { minOf(methodCap, it) } ?: methodCap,
            StepUnit.GRAMS_PER_HOUR
        )
        val capped = raw > cap
        if (capped) warnings += WarningCode.CAPPED_AT_SOFT_CAP
        val target = step(StepId.TARGET_PER_HOUR, minOf(raw, cap), StepUnit.GRAMS_PER_HOUR)
        val total = step(StepId.TOTAL, target * durationHours, StepUnit.GRAMS)

        return EngineResult.Success(
            CarbResult(
                values = CarbValues(target, total, raw, capped),
                steps = steps.toList(),
                warnings = warnings.toList(),
                assumptions = assumptions.toList(),
                engineVersion = ENGINE_VERSION,
                parameters = parameters,
                recovery = recoveryAdvisor.advise()
            )
        )
    }

    private fun validate(input: CyclingInput): List<InputError> {
        val errors = mutableListOf<InputError>()
        val durationValid = input.durationMinutes > 0.0 && input.durationMinutes <= parameters.maxDurationMinutes
        if (!(input.durationMinutes > 0.0)) {
            errors += InputError.DURATION_NOT_POSITIVE
        } else if (input.durationMinutes > parameters.maxDurationMinutes) {
            errors += InputError.DURATION_TOO_LONG
        }
        val ftpValid = input.ftpWatts in parameters.minFtpWatts..parameters.maxFtpWatts
        if (!ftpValid) errors += InputError.FTP_OUT_OF_RANGE

        val vi = when (val intensity = input.intensity) {
            is CyclingIntensity.ByIntensityFactor -> {
                if (!(intensity.intensityFactor > 0.0 && intensity.intensityFactor <= parameters.maxIntensityFactor)) {
                    errors += InputError.INTENSITY_FACTOR_OUT_OF_RANGE
                }
                intensity.variabilityIndex
            }

            is CyclingIntensity.ByAveragePower -> {
                if (!(intensity.averagePowerWatts > 0.0)) {
                    errors += InputError.AVERAGE_POWER_NOT_POSITIVE
                } else if (ftpValid) {
                    val effectiveVi = intensity.variabilityIndex ?: parameters.defaultVariabilityIndex
                    val derivedIf = intensity.averagePowerWatts * effectiveVi / input.ftpWatts
                    // `!(<=)` rejette aussi un IF dérivé infini ou NaN (Pmoy ou VI non finis).
                    if (!(derivedIf <= parameters.maxIntensityFactor)) {
                        errors += InputError.INTENSITY_FACTOR_OUT_OF_RANGE
                    }
                }
                intensity.variabilityIndex
            }
        }
        if (vi != null) {
            if (vi < 1.0) {
                errors += InputError.VARIABILITY_INDEX_BELOW_ONE
            } else if (!(vi <= parameters.maxVariabilityIndex)) {
                // VI NaN, infini ou au-delà de la borne de plausibilité.
                errors += InputError.VARIABILITY_INDEX_OUT_OF_RANGE
            }
        }
        val work = input.plannedWorkJoules
        if (work != null) {
            if (!(work > 0.0)) {
                errors += InputError.PLANNED_WORK_NOT_POSITIVE
            } else if (!work.isFinite()) {
                errors += InputError.PLANNED_WORK_OUT_OF_RANGE
            } else if (durationValid && ftpValid) {
                // Pmoy implicite au-delà de l'IF maximal plausible : travail prévu incohérent avec la durée.
                val impliedAveragePower = work / (input.durationMinutes * SECONDS_PER_MINUTE)
                if (impliedAveragePower > parameters.maxIntensityFactor * input.ftpWatts) {
                    errors += InputError.PLANNED_WORK_OUT_OF_RANGE
                }
            }
        }
        return errors
    }

    private companion object {
        const val MINUTES_PER_HOUR = 60.0
        const val SECONDS_PER_MINUTE = 60.0
        const val SECONDS_PER_HOUR = 3_600.0
        const val JOULES_PER_KILOJOULE = 1_000.0
    }
}

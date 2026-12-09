package app.fuel.engine.hydration

import app.fuel.engine.EngineResult
import app.fuel.engine.InputError
import app.fuel.engine.WarningCode

/**
 * Contrôle de sécurité d'un plan de boisson composé (ticket 006, RAV-2) par rapport à l'estimation [HydrationResult]
 * (R5). Les seuils viennent des paramètres utilisés pour l'estimation (`target.parameters`).
 *
 * Avertissements possibles (dans cet ordre) :
 * - [WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING] : eau prévue > plafond conseillé (étape `WATER_CEILING`,
 *   min(1 200, 0,8 × perte estimée)) ;
 * - [WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS] (alerte forte) : eau prévue > 100 % de la perte estimée — boire
 *   plus que ce qu'on perd est la cause principale de l'hyponatrémie d'effort ; **ajouter du sodium ne protège
 *   pas d'un excès d'eau** (consensus Hew-Butler et al. 2015 ; Hoffman et al. 2015) ;
 * - [WarningCode.PLANNED_WATER_ABOVE_MAX] : eau prévue > garde-fou haut ;
 * - [WarningCode.HIGH_WATER_LOW_SODIUM] : séance ≥ 2 h, eau ≥ 600 mL/h et sodium < 300 mg par litre d'eau prévu ;
 * - [WarningCode.PLANNED_SODIUM_ABOVE_MAX] : sodium prévu > garde-fou haut.
 */
object HydrationPlanChecker {
    fun check(
        target: HydrationResult,
        plannedWaterMlPerHour: Double,
        plannedSodiumMgPerHour: Double
    ): EngineResult<List<WarningCode>> {
        val errors = mutableListOf<InputError>()
        if (!(plannedWaterMlPerHour >= 0.0 && plannedWaterMlPerHour.isFinite())) {
            errors += InputError.PLANNED_WATER_INVALID
        }
        if (!(plannedSodiumMgPerHour >= 0.0 && plannedSodiumMgPerHour.isFinite())) {
            errors += InputError.PLANNED_SODIUM_INVALID
        }
        if (errors.isNotEmpty()) return EngineResult.Invalid(errors)

        val p = target.parameters
        val warnings = mutableListOf<WarningCode>()
        // BUG-201 (ticket 084-g) : séance sans prise pendant (pas d'étape `WATER_CEILING`) ⇒ plafond 0, sans exception.
        val ceiling = target.waterCeilingMlPerHour()
        if (plannedWaterMlPerHour > ceiling) warnings += WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING
        val sweat = target.values.sweatRateMlPerHour
        if (plannedWaterMlPerHour > sweat) warnings += WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS
        if (plannedWaterMlPerHour > p.maxWaterMlPerHour) warnings += WarningCode.PLANNED_WATER_ABOVE_MAX
        val longSession = target.conditions.durationHours >= p.planLowSodiumMinDurationHours
        if (longSession && plannedWaterMlPerHour >= p.planHighWaterMlPerHour) {
            val sodiumPerLiter = plannedSodiumMgPerHour / plannedWaterMlPerHour * ML_PER_LITER
            if (sodiumPerLiter < p.planLowSodiumMgPerLiter) warnings += WarningCode.HIGH_WATER_LOW_SODIUM
        }
        if (plannedSodiumMgPerHour > p.maxSodiumMgPerHour) warnings += WarningCode.PLANNED_SODIUM_ABOVE_MAX
        return EngineResult.Success(warnings.toList())
    }

    private const val ML_PER_LITER = 1_000.0
}

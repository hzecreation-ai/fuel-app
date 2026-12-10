package app.fuel.engine.session

import app.fuel.engine.AssumptionCode
import app.fuel.engine.StepId
import app.fuel.engine.WarningCode

/**
 * Classement des étapes, des avertissements et des hypothèses d'une séance **sans prise pendant l'effort** (note
 * technique (b) de la fiche 084, décision de l'architecte du 08/12/2026, réalisée au 084-b ; hypothèses : BUG-205).
 * Les trois `when` ci-dessous sont exhaustifs, sans `else` : un code ajouté au moteur ne compile pas tant qu'il n'est
 * pas classé.
 */
internal enum class NoIntakeScope {
    /** Durée retenue, saisie ou estimée d'un parcours : gardée (glucides et eau). */
    DURATION,

    /** Estimation de la perte sudorale (conditions, facteurs, plafond de plausibilité) : gardée (eau seulement). */
    SWEAT_LOSS,

    /** Perte de poids attendue : gardée, **recalculée** sans eau bue (étape et avertissement). */
    EXPECTED_LOSS,

    /** Calcul d'une cible pendant l'effort (glucides, eau, sodium ; plafonds, planchers) : retiré. */
    DURING_TARGET
}

/**
 * Classement d'une étape. Les étapes des glucides ne sont gardées que si elles valent [NoIntakeScope.DURATION] : tout le
 * reste du calcul des glucides décrit la cible (puissance, dépense, matrice, plafond). `INTENSITY_INDEX` est classé
 * avec la perte sudorale : dans le calcul de l'eau à terre, il donne le facteur d'intensité de la transpiration.
 */
internal fun noIntakeScope(id: StepId): NoIntakeScope = when (id) {
    StepId.DURATION,
    StepId.COURSE_DISTANCE,
    StepId.COURSE_ELEVATION_GAIN,
    StepId.EFFORT_DISTANCE,
    StepId.EFFORT_SPEED,
    StepId.ESTIMATED_DURATION -> NoIntakeScope.DURATION

    StepId.INTENSITY_INDEX,
    StepId.TEMPERATURE,
    StepId.RELATIVE_HUMIDITY,
    StepId.BASE_SWEAT_RATE,
    StepId.TEMPERATURE_SWEAT_FACTOR,
    StepId.HUMIDITY_SWEAT_FACTOR,
    StepId.INTENSITY_SWEAT_FACTOR,
    StepId.BODY_MASS,
    StepId.BODY_MASS_SWEAT_FACTOR,
    StepId.WATER_TEMPERATURE,
    StepId.WATER_SWEAT_RATE,
    StepId.WETSUIT_SWEAT_FLOOR,
    StepId.SWEAT_RATE -> NoIntakeScope.SWEAT_LOSS

    StepId.EXPECTED_BODY_MASS_LOSS -> NoIntakeScope.EXPECTED_LOSS

    StepId.NORMALIZED_POWER,
    StepId.INTENSITY_FACTOR,
    StepId.VARIABILITY_INDEX,
    StepId.AVERAGE_POWER,
    StepId.WORK_PER_HOUR,
    StepId.WORK_PER_HOUR_FROM_PLANNED_WORK,
    StepId.ENERGY_PER_HOUR,
    StepId.CARB_SHARE,
    StepId.CARBS_OXIDIZED_PER_HOUR,
    StepId.REPLACEMENT_FACTOR,
    StepId.RAW_TARGET_PER_HOUR,
    StepId.SOFT_CAP,
    StepId.INTAKE_STOPS,
    StepId.MAX_CARBS_PER_INTAKE,
    StepId.CARBS_INTAKE_CAP_PER_HOUR,
    StepId.TARGET_PER_HOUR,
    StepId.TOTAL,
    StepId.MATRIX_TARGET_PER_HOUR,
    StepId.ALLOWED_FLUID_DEFICIT,
    StepId.WATER_NEEDED_PER_HOUR,
    StepId.WATER_FLOOR,
    StepId.WATER_CEILING,
    StepId.MAX_WATER_PER_INTAKE,
    StepId.WATER_INTAKE_CAP_PER_HOUR,
    StepId.WATER_TARGET_PER_HOUR,
    StepId.WATER_TOTAL,
    StepId.SWEAT_SODIUM_CONCENTRATION,
    StepId.SODIUM_NEEDED_PER_HOUR,
    StepId.SODIUM_FLOOR,
    StepId.SODIUM_TARGET_PER_HOUR,
    StepId.SODIUM_TOTAL -> NoIntakeScope.DURING_TARGET
}

/**
 * Classement d'un avertissement de l'eau et du sodium (ceux des glucides sont tous retirés). `INTENSITY_BELOW_TABLE` et
 * `INTENSITY_ABOVE_TABLE` viennent, dans le calcul de l'eau, de la conversion IF → indice de la transpiration : ils
 * décrivent la perte. Les codes du contrôle de plan, de la composition et de l'échéancier ne sont jamais produits par
 * le calcul d'une séance ; ils décrivent des prises : retirés.
 */
internal fun noIntakeScope(code: WarningCode): NoIntakeScope = when (code) {
    WarningCode.INTENSITY_BELOW_TABLE,
    WarningCode.INTENSITY_ABOVE_TABLE,
    WarningCode.HEAT_STRESS,
    WarningCode.WARM_WATER,
    WarningCode.TEMPERATURE_OUTSIDE_TABLE,
    WarningCode.BODY_MASS_FACTOR_BOUNDED,
    WarningCode.SWEAT_LOSS_CAPPED -> NoIntakeScope.SWEAT_LOSS

    WarningCode.EXPECTED_LOSS_ABOVE_TARGET -> NoIntakeScope.EXPECTED_LOSS

    WarningCode.CAPPED_AT_SOFT_CAP,
    WarningCode.DURATION_ABOVE_TABLE,
    WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY,
    WarningCode.SHORT_SESSION_NO_INTAKE,
    WarningCode.WATER_CAPPED_AT_MAX,
    WarningCode.WATER_LIMITED_BY_SWEAT_LOSS,
    WarningCode.SODIUM_CAPPED_AT_MAX,
    WarningCode.SODIUM_RAISED_TO_MIN,
    WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE,
    WarningCode.WATER_LIMITED_BY_INTAKE_SIZE,
    WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING,
    WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS,
    WarningCode.PLANNED_WATER_ABOVE_MAX,
    WarningCode.HIGH_WATER_LOW_SODIUM,
    WarningCode.PLANNED_SODIUM_ABOVE_MAX,
    WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT,
    WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP,
    WarningCode.PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE,
    WarningCode.DRINK_CARB_CONCENTRATION_HIGH,
    WarningCode.DRINK_SODIUM_CONCENTRATION_HIGH,
    WarningCode.ITEMS_NOT_SCHEDULED,
    WarningCode.INTAKE_IN_NO_CARB_WINDOW,
    WarningCode.LARGE_INTAKE -> NoIntakeScope.DURING_TARGET
}

/**
 * Classement d'une hypothèse (BUG-205). Celles qui décrivent la cible pendant l'effort (méthode des glucides, dépense,
 * travail prévu, salinité de la sueur — elle ne sert qu'au sodium —, composition) sont [NoIntakeScope.DURING_TARGET] ;
 * celles de la durée, de l'estimation de la perte et du poids (perte sudorale à terre, perte de poids attendue) sont
 * gardées. Le texte du poids dans l'eau a une variante « sans prise », choisie par l'appli d'après la décision « prises
 * pendant » (même code).
 */
internal fun noIntakeScope(code: AssumptionCode): NoIntakeScope = when (code) {
    AssumptionCode.DURATION_ESTIMATED_FROM_COURSE,
    AssumptionCode.DEFAULT_EFFORT_SPEED,
    AssumptionCode.ENTERED_DURATION_TAKES_PRECEDENCE -> NoIntakeScope.DURATION

    AssumptionCode.HYDRATION_ESTIMATE,
    AssumptionCode.DEFAULT_TEMPERATURE,
    AssumptionCode.DEFAULT_HUMIDITY,
    AssumptionCode.DEFAULT_SWEAT_PROFILE,
    AssumptionCode.DEFAULT_WATER_TEMPERATURE,
    AssumptionCode.REFERENCE_BODY_MASS,
    AssumptionCode.BODY_MASS_USED -> NoIntakeScope.SWEAT_LOSS

    AssumptionCode.BODY_MASS_USED_IN_WATER -> NoIntakeScope.EXPECTED_LOSS

    AssumptionCode.DEFAULT_VARIABILITY_INDEX,
    AssumptionCode.MECHANICAL_WORK_AS_KCAL,
    AssumptionCode.PLANNED_WORK_USED,
    AssumptionCode.PERCEIVED_EFFORT_ESTIMATE,
    AssumptionCode.DEFAULT_SWEAT_SALTINESS,
    AssumptionCode.CARB_TYPE_UNKNOWN -> NoIntakeScope.DURING_TARGET
}

/**
 * Hypothèses à présenter pour cette décision « prises pendant » (BUG-205) : toutes si les prises sont permises ; sans
 * prise, celles qui décrivent une cible pendant l'effort ([noIntakeScope]) sont retirées. Ordre gardé, sans doublon.
 *
 * Le résultat du calcul ([SessionCarbs.assumptions], `HydrationResult.assumptions`) garde la liste complète, figée par
 * le corpus `golden/engine-v8` : ce tri ne change aucune sortie du moteur, donc ni `ENGINE_VERSION` ni corpus. L'appli
 * lit les hypothèses à montrer par cette fonction, jamais par une règle à elle.
 */
fun IntakesDuringEffort.shownAssumptions(assumptions: List<AssumptionCode>): List<AssumptionCode> = when (this) {
    IntakesDuringEffort.Allowed -> assumptions.distinct()
    is IntakesDuringEffort.None -> assumptions.filter { noIntakeScope(it) != NoIntakeScope.DURING_TARGET }.distinct()
}

/** Hypothèses de la séance à présenter : glucides puis eau et sodium, triées par [IntakesDuringEffort.shownAssumptions]. */
val SessionResult.shownAssumptions: List<AssumptionCode>
    get() = intakesDuring.shownAssumptions(carbs.assumptions + hydration.assumptions)

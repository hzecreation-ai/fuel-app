package app.fuel.feature.session

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.engine.AssumptionCode
import app.fuel.engine.InputError
import app.fuel.engine.StepId
import app.fuel.engine.StepUnit
import app.fuel.engine.WarningCode
import app.fuel.engine.session.AdviceWarning
import app.fuel.engine.session.AfterAdvice
import app.fuel.engine.session.BeforeAdvice

// Textes français des codes du moteur (ENF-6). `when` exhaustif : un code ajouté au moteur sans texte ne
// compile pas. Textes dans res/values/strings_engine.xml, arguments chiffrés dans EngineTexts.kt.

@StringRes
fun StepId.labelRes(): Int = when (this) {
    StepId.DURATION -> R.string.engine_step_duration
    StepId.NORMALIZED_POWER -> R.string.engine_step_normalized_power
    StepId.INTENSITY_FACTOR -> R.string.engine_step_intensity_factor
    StepId.VARIABILITY_INDEX -> R.string.engine_step_variability_index
    StepId.AVERAGE_POWER -> R.string.engine_step_average_power
    StepId.WORK_PER_HOUR -> R.string.engine_step_work_per_hour
    StepId.WORK_PER_HOUR_FROM_PLANNED_WORK -> R.string.engine_step_work_per_hour_from_planned_work
    StepId.ENERGY_PER_HOUR -> R.string.engine_step_energy_per_hour
    StepId.CARB_SHARE -> R.string.engine_step_carb_share
    StepId.CARBS_OXIDIZED_PER_HOUR -> R.string.engine_step_carbs_oxidized_per_hour
    StepId.REPLACEMENT_FACTOR -> R.string.engine_step_replacement_factor
    StepId.RAW_TARGET_PER_HOUR -> R.string.engine_step_raw_target_per_hour
    StepId.SOFT_CAP -> R.string.engine_step_soft_cap
    StepId.INTAKE_STOPS -> R.string.engine_step_intake_stops
    StepId.MAX_CARBS_PER_INTAKE -> R.string.engine_step_max_carbs_per_intake
    StepId.CARBS_INTAKE_CAP_PER_HOUR -> R.string.engine_step_carbs_intake_cap_per_hour
    StepId.TARGET_PER_HOUR -> R.string.engine_step_target_per_hour
    StepId.TOTAL -> R.string.engine_step_total
    StepId.COURSE_DISTANCE -> R.string.engine_step_course_distance
    StepId.COURSE_ELEVATION_GAIN -> R.string.engine_step_course_elevation_gain
    StepId.EFFORT_DISTANCE -> R.string.engine_step_effort_distance
    StepId.EFFORT_SPEED -> R.string.engine_step_effort_speed
    StepId.ESTIMATED_DURATION -> R.string.engine_step_estimated_duration
    StepId.INTENSITY_INDEX -> R.string.engine_step_intensity_index
    StepId.MATRIX_TARGET_PER_HOUR -> R.string.engine_step_matrix_target_per_hour
    StepId.TEMPERATURE -> R.string.engine_step_temperature
    StepId.RELATIVE_HUMIDITY -> R.string.engine_step_relative_humidity
    StepId.BASE_SWEAT_RATE -> R.string.engine_step_base_sweat_rate
    StepId.TEMPERATURE_SWEAT_FACTOR -> R.string.engine_step_temperature_sweat_factor
    StepId.HUMIDITY_SWEAT_FACTOR -> R.string.engine_step_humidity_sweat_factor
    StepId.INTENSITY_SWEAT_FACTOR -> R.string.engine_step_intensity_sweat_factor
    StepId.BODY_MASS -> R.string.engine_step_body_mass
    StepId.BODY_MASS_SWEAT_FACTOR -> R.string.engine_step_body_mass_sweat_factor
    StepId.WATER_TEMPERATURE -> R.string.engine_step_water_temperature
    StepId.WATER_SWEAT_RATE -> R.string.engine_step_water_sweat_rate
    StepId.WETSUIT_SWEAT_FLOOR -> R.string.engine_step_wetsuit_sweat_floor
    StepId.SWEAT_RATE -> R.string.engine_step_sweat_rate
    StepId.ALLOWED_FLUID_DEFICIT -> R.string.engine_step_allowed_fluid_deficit
    StepId.WATER_NEEDED_PER_HOUR -> R.string.engine_step_water_needed_per_hour
    StepId.WATER_FLOOR -> R.string.engine_step_water_floor
    StepId.WATER_CEILING -> R.string.engine_step_water_ceiling
    StepId.MAX_WATER_PER_INTAKE -> R.string.engine_step_max_water_per_intake
    StepId.WATER_INTAKE_CAP_PER_HOUR -> R.string.engine_step_water_intake_cap_per_hour
    StepId.WATER_TARGET_PER_HOUR -> R.string.engine_step_water_target_per_hour
    StepId.WATER_TOTAL -> R.string.engine_step_water_total
    StepId.EXPECTED_BODY_MASS_LOSS -> R.string.engine_step_expected_body_mass_loss
    StepId.SWEAT_SODIUM_CONCENTRATION -> R.string.engine_step_sweat_sodium_concentration
    StepId.SODIUM_NEEDED_PER_HOUR -> R.string.engine_step_sodium_needed_per_hour
    StepId.SODIUM_FLOOR -> R.string.engine_step_sodium_floor
    StepId.SODIUM_TARGET_PER_HOUR -> R.string.engine_step_sodium_target_per_hour
    StepId.SODIUM_TOTAL -> R.string.engine_step_sodium_total
}

@StringRes
fun StepUnit.formatRes(): Int = when (this) {
    StepUnit.WATTS -> R.string.engine_unit_watts
    StepUnit.RATIO -> R.string.engine_unit_ratio
    StepUnit.KILOJOULES_PER_HOUR -> R.string.engine_unit_kilojoules_per_hour
    StepUnit.KCAL_PER_HOUR -> R.string.engine_unit_kcal_per_hour
    StepUnit.GRAMS_PER_HOUR -> R.string.engine_unit_grams_per_hour
    StepUnit.GRAMS -> R.string.engine_unit_grams
    StepUnit.HOURS -> R.string.engine_unit_hours
    StepUnit.KILOMETERS -> R.string.engine_unit_kilometers
    StepUnit.METERS -> R.string.engine_unit_meters
    StepUnit.KILOMETERS_PER_HOUR -> R.string.engine_unit_kilometers_per_hour
    StepUnit.RPE -> R.string.engine_unit_rpe
    StepUnit.CELSIUS -> R.string.engine_unit_celsius
    StepUnit.PERCENT -> R.string.engine_unit_percent
    StepUnit.KILOGRAMS -> R.string.engine_unit_kilograms
    StepUnit.MILLILITERS_PER_HOUR -> R.string.engine_unit_milliliters_per_hour
    StepUnit.MILLILITERS -> R.string.engine_unit_milliliters
    StepUnit.MILLIGRAMS_PER_LITER -> R.string.engine_unit_milligrams_per_liter
    StepUnit.MILLIGRAMS_PER_HOUR -> R.string.engine_unit_milligrams_per_hour
    StepUnit.MILLIGRAMS -> R.string.engine_unit_milligrams
    StepUnit.COUNT -> R.string.engine_unit_count
}

/**
 * Chaîne simple d'un avertissement. Exception : les codes au pluriel ([pluralsRes], ticket 119) n'en ont pas ; les lire
 * par `WarningCode.text`, qui choisit.
 */
@StringRes
fun WarningCode.textRes(): Int = when (this) {
    WarningCode.CAPPED_AT_SOFT_CAP -> R.string.engine_warning_capped_at_soft_cap

    WarningCode.INTENSITY_BELOW_TABLE -> R.string.engine_warning_intensity_below_table

    WarningCode.INTENSITY_ABOVE_TABLE -> R.string.engine_warning_intensity_above_table

    WarningCode.DURATION_ABOVE_TABLE -> R.string.engine_warning_duration_above_table

    WarningCode.PLANNED_WORK_INCONSISTENT_WITH_INTENSITY ->
        R.string.engine_warning_planned_work_inconsistent_with_intensity

    WarningCode.SHORT_SESSION_NO_INTAKE -> R.string.engine_warning_short_session_no_intake

    WarningCode.WATER_CAPPED_AT_MAX -> R.string.engine_warning_water_capped_at_max

    WarningCode.WATER_LIMITED_BY_SWEAT_LOSS -> R.string.engine_warning_water_limited_by_sweat_loss

    WarningCode.EXPECTED_LOSS_ABOVE_TARGET -> R.string.engine_warning_expected_loss_above_target

    WarningCode.SODIUM_CAPPED_AT_MAX -> R.string.engine_warning_sodium_capped_at_max

    WarningCode.HEAT_STRESS -> R.string.engine_warning_heat_stress

    WarningCode.TEMPERATURE_OUTSIDE_TABLE -> R.string.engine_warning_temperature_outside_table

    WarningCode.BODY_MASS_FACTOR_BOUNDED -> R.string.engine_warning_body_mass_factor_bounded

    WarningCode.SWEAT_LOSS_CAPPED -> R.string.engine_warning_sweat_loss_capped

    WarningCode.SODIUM_RAISED_TO_MIN -> R.string.engine_warning_sodium_raised_to_min

    WarningCode.WARM_WATER -> R.string.engine_warning_warm_water

    // Ticket 119 : textes au pluriel (nombre d'arrêts), voir [pluralsRes] ; jamais lus par cette fonction.
    WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE, WarningCode.WATER_LIMITED_BY_INTAKE_SIZE ->
        error("$this : texte au pluriel, voir WarningCode.pluralsRes()")

    WarningCode.PLANNED_WATER_ABOVE_RECOMMENDED_CEILING ->
        R.string.engine_warning_planned_water_above_recommended_ceiling

    WarningCode.PLANNED_WATER_ABOVE_SWEAT_LOSS -> R.string.engine_warning_planned_water_above_sweat_loss

    WarningCode.PLANNED_WATER_ABOVE_MAX -> R.string.engine_warning_planned_water_above_max

    WarningCode.HIGH_WATER_LOW_SODIUM -> R.string.engine_warning_high_water_low_sodium

    WarningCode.PLANNED_SODIUM_ABOVE_MAX -> R.string.engine_warning_planned_sodium_above_max

    WarningCode.GLUCOSE_ABOVE_SINGLE_TRANSPORTER_LIMIT -> R.string.engine_warning_glucose_above_single_transporter_limit

    WarningCode.PLANNED_CARBS_ABOVE_SOFT_CAP -> R.string.engine_warning_planned_carbs_above_soft_cap

    WarningCode.PLANNED_WATER_ABOVE_MAX_WITHOUT_ESTIMATE ->
        R.string.engine_warning_planned_water_above_max_without_estimate

    WarningCode.DRINK_CARB_CONCENTRATION_HIGH -> R.string.engine_warning_drink_carb_concentration_high

    WarningCode.DRINK_SODIUM_CONCENTRATION_HIGH -> R.string.engine_warning_drink_sodium_concentration_high

    WarningCode.ITEMS_NOT_SCHEDULED -> R.string.engine_warning_items_not_scheduled

    WarningCode.INTAKE_IN_NO_CARB_WINDOW -> R.string.engine_warning_intake_in_no_carb_window

    // Ticket 119 : variante « glucides, intervalle » ; les autres sont choisies par l'écran Horaires (ScheduleTexts).
    WarningCode.LARGE_INTAKE -> R.string.engine_warning_large_intake_carbs
}

/**
 * Texte au pluriel d'un avertissement qui cite un nombre d'arrêts (ticket 119, relecture PO : pluriels Android, pas de
 * « (s) ») ; `null` pour les autres codes, qui ont une chaîne simple ([textRes]). Lu par `WarningCode.text`.
 */
@PluralsRes
fun WarningCode.pluralsRes(): Int? = when (this) {
    WarningCode.CARBS_LIMITED_BY_INTAKE_SIZE -> R.plurals.engine_warning_carbs_limited_by_intake_size
    WarningCode.WATER_LIMITED_BY_INTAKE_SIZE -> R.plurals.engine_warning_water_limited_by_intake_size
    else -> null
}

@StringRes
fun AssumptionCode.textRes(): Int = when (this) {
    AssumptionCode.DEFAULT_VARIABILITY_INDEX -> R.string.engine_assumption_default_variability_index
    AssumptionCode.MECHANICAL_WORK_AS_KCAL -> R.string.engine_assumption_mechanical_work_as_kcal
    AssumptionCode.PLANNED_WORK_USED -> R.string.engine_assumption_planned_work_used
    AssumptionCode.PERCEIVED_EFFORT_ESTIMATE -> R.string.engine_assumption_perceived_effort_estimate
    AssumptionCode.DURATION_ESTIMATED_FROM_COURSE -> R.string.engine_assumption_duration_estimated_from_course
    AssumptionCode.DEFAULT_EFFORT_SPEED -> R.string.engine_assumption_default_effort_speed
    AssumptionCode.ENTERED_DURATION_TAKES_PRECEDENCE -> R.string.engine_assumption_entered_duration_takes_precedence
    AssumptionCode.HYDRATION_ESTIMATE -> R.string.engine_assumption_hydration_estimate
    AssumptionCode.DEFAULT_TEMPERATURE -> R.string.engine_assumption_default_temperature
    AssumptionCode.DEFAULT_HUMIDITY -> R.string.engine_assumption_default_humidity
    AssumptionCode.DEFAULT_SWEAT_PROFILE -> R.string.engine_assumption_default_sweat_profile
    AssumptionCode.DEFAULT_SWEAT_SALTINESS -> R.string.engine_assumption_default_sweat_saltiness
    AssumptionCode.REFERENCE_BODY_MASS -> R.string.engine_assumption_reference_body_mass
    AssumptionCode.BODY_MASS_USED -> R.string.engine_assumption_body_mass_used
    AssumptionCode.BODY_MASS_USED_IN_WATER -> R.string.engine_assumption_body_mass_used_in_water
    AssumptionCode.DEFAULT_WATER_TEMPERATURE -> R.string.engine_assumption_default_water_temperature
    AssumptionCode.CARB_TYPE_UNKNOWN -> R.string.engine_assumption_carb_type_unknown
}

@StringRes
fun InputError.textRes(): Int = when (this) {
    InputError.DURATION_NOT_POSITIVE -> R.string.engine_error_duration_not_positive
    InputError.DURATION_TOO_LONG -> R.string.engine_error_duration_too_long
    InputError.FTP_OUT_OF_RANGE -> R.string.engine_error_ftp_out_of_range
    InputError.INTENSITY_FACTOR_OUT_OF_RANGE -> R.string.engine_error_intensity_factor_out_of_range
    InputError.AVERAGE_POWER_NOT_POSITIVE -> R.string.engine_error_average_power_not_positive
    InputError.VARIABILITY_INDEX_BELOW_ONE -> R.string.engine_error_variability_index_below_one
    InputError.VARIABILITY_INDEX_OUT_OF_RANGE -> R.string.engine_error_variability_index_out_of_range
    InputError.PLANNED_WORK_NOT_POSITIVE -> R.string.engine_error_planned_work_not_positive
    InputError.PLANNED_WORK_OUT_OF_RANGE -> R.string.engine_error_planned_work_out_of_range
    InputError.RPE_OUT_OF_RANGE -> R.string.engine_error_rpe_out_of_range
    InputError.DURATION_MISSING -> R.string.engine_error_duration_missing
    InputError.COURSE_ESTIMATE_TRAIL_ONLY -> R.string.engine_error_course_estimate_trail_only
    InputError.DISTANCE_OUT_OF_RANGE -> R.string.engine_error_distance_out_of_range
    InputError.ELEVATION_GAIN_OUT_OF_RANGE -> R.string.engine_error_elevation_gain_out_of_range
    InputError.EFFORT_SPEED_OUT_OF_RANGE -> R.string.engine_error_effort_speed_out_of_range
    InputError.DURATION_TOO_SHORT -> R.string.engine_error_duration_too_short
    InputError.TEMPERATURE_OUT_OF_RANGE -> R.string.engine_error_temperature_out_of_range
    InputError.HUMIDITY_OUT_OF_RANGE -> R.string.engine_error_humidity_out_of_range
    InputError.BODY_MASS_OUT_OF_RANGE -> R.string.engine_error_body_mass_out_of_range
    InputError.WATER_TEMPERATURE_OUT_OF_RANGE -> R.string.engine_error_water_temperature_out_of_range
    InputError.WATER_CONDITIONS_NOT_ALLOWED -> R.string.engine_error_water_conditions_not_allowed
    InputError.WATER_VENUE_INVALID -> R.string.engine_error_water_venue_invalid
    InputError.FEED_SUPPORT_NOT_ALLOWED -> R.string.engine_error_feed_support_not_allowed
    InputError.PLANNED_WATER_INVALID -> R.string.engine_error_planned_water_invalid
    InputError.PLANNED_SODIUM_INVALID -> R.string.engine_error_planned_sodium_invalid
    InputError.ITEM_ID_BLANK -> R.string.engine_error_item_id_blank
    InputError.ITEM_ID_DUPLICATE -> R.string.engine_error_item_id_duplicate
    InputError.ITEM_CARBS_OUT_OF_RANGE -> R.string.engine_error_item_carbs_out_of_range
    InputError.ITEM_SODIUM_OUT_OF_RANGE -> R.string.engine_error_item_sodium_out_of_range
    InputError.ITEM_WATER_OUT_OF_RANGE -> R.string.engine_error_item_water_out_of_range
    InputError.FRUCTOSE_RATIO_OUT_OF_RANGE -> R.string.engine_error_fructose_ratio_out_of_range
    InputError.QUANTITY_OUT_OF_RANGE -> R.string.engine_error_quantity_out_of_range
    InputError.TARGET_CARBS_OUT_OF_RANGE -> R.string.engine_error_target_carbs_out_of_range
    InputError.TARGET_DURATION_MISMATCH -> R.string.engine_error_target_duration_mismatch
    InputError.INTERVAL_OUT_OF_RANGE -> R.string.engine_error_interval_out_of_range
    InputError.INTAKE_INDEX_OUT_OF_RANGE -> R.string.engine_error_intake_index_out_of_range
    InputError.INTAKE_TIME_OUT_OF_RANGE -> R.string.engine_error_intake_time_out_of_range
    InputError.TOO_MANY_INTAKES -> R.string.engine_error_too_many_intakes
    InputError.ITEM_ID_CONFLICT -> R.string.engine_error_item_id_conflict
    InputError.HYDRATION_RHYTHM_OUT_OF_RANGE -> R.string.engine_error_hydration_rhythm_out_of_range
    InputError.MULTISPORT_INCONSISTENT -> R.string.engine_error_multisport_inconsistent
}

// Conseils avant / après et avertissements de la séance (natation, ticket 084-c), affichés au résultat (084-f).

@StringRes
fun BeforeAdvice.textRes(): Int = when (this) {
    BeforeAdvice.CARB_MEAL -> R.string.engine_advice_before_carb_meal
    BeforeAdvice.WATER_GLASS -> R.string.engine_advice_before_water_glass
    BeforeAdvice.CARB_SNACK -> R.string.engine_advice_before_carb_snack
}

@StringRes
fun AfterAdvice.textRes(): Int = when (this) {
    AfterAdvice.DRINK_TO_THIRST -> R.string.engine_advice_after_drink_to_thirst
    AfterAdvice.USUAL_MEAL -> R.string.engine_advice_after_usual_meal
}

@StringRes
fun AdviceWarning.textRes(): Int = when (this) {
    AdviceWarning.ESCORT_WITHOUT_FEED_SUPPORT -> R.string.engine_advice_escort_without_feed_support
}

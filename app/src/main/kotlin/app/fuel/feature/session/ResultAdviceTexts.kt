package app.fuel.feature.session

import android.content.res.Resources
import androidx.annotation.DrawableRes
import app.fuel.R
import app.fuel.domain.SessionCalculation
import app.fuel.engine.hydration.WaterSweatConditions
import app.fuel.engine.session.AfterAdvice
import app.fuel.engine.session.BeforeAdvice
import app.fuel.engine.session.CarbSnackAdvice
import app.fuel.ui.labelRes

// Textes du résultat d'une séance sans prise, des listes « Avant » / « Après » et du détail d'une sudation dans l'eau
// (ticket 084-f). Chaque chiffre est lu dans le résultat du moteur (conseils, récupération, règles appliquées) ; les
// textes sont dans res/values/strings_result_swimming.xml. Test : SwimmingResultTextsTest.

private fun n(value: Double, decimals: Int = 0): String = SessionFormat.number(value, decimals)

/**
 * Quantités de la collation « avant » : le moteur les fournit toujours avec [BeforeAdvice.CARB_SNACK] (invariant de
 * `SessionAdvice`) ; [ResultScreenModel.beforeRows] n'affiche pas la ligne sans elles.
 */
private fun SessionCalculation.snackAdvice(): CarbSnackAdvice =
    requireNotNull(advice.snack) { "CARB_SNACK sans quantités de collation" }

/** Raison de « Rien à prendre » (maquette 084-a § 2) ; la durée minimale est lue dans les règles appliquées. */
fun NothingDuringReason.text(resources: Resources, calculation: SessionCalculation): String = when (this) {
    NothingDuringReason.NO_FEED_POSSIBLE -> resources.getString(R.string.result_nothing_during_no_feed_possible)

    NothingDuringReason.NO_FEED_SUPPORT -> resources.getString(R.string.result_nothing_during_no_feed_support)

    NothingDuringReason.SHORT_SESSION -> resources.getString(
        R.string.result_nothing_during_short_session,
        SessionFormat.duration(resources, calculation.rules.minDurationForIntakesMinutes)
    )

    NothingDuringReason.SPORT -> resources.getString(R.string.result_nothing_during_sport)
}

/** « 0 g glucides · 0 mL eau · 0 mg sodium » : valeurs du résultat (toutes nulles pour une séance sans prise). */
fun zeroTargetsText(resources: Resources, calculation: SessionCalculation): String = resources.getString(
    R.string.result_zero_targets,
    n(calculation.carbs.values.targetGramsPerHour),
    n(calculation.hydration.values.waterMlPerHour),
    n(calculation.hydration.values.sodiumMgPerHour)
)

/** Moment d'une ligne « Avant » / « Après » (« 2 à 3 h avant », « Dès la fin »…), toujours affiché avant l'action. */
fun AdviceRow.moment(resources: Resources, calculation: SessionCalculation): String = when (this) {
    is AdviceRow.Before -> when (advice) {
        BeforeAdvice.CARB_MEAL -> resources.getString(R.string.result_advice_carb_meal_moment)

        BeforeAdvice.WATER_GLASS -> resources.getString(R.string.result_advice_water_glass_moment)

        // Ticket 085-d1 : triathlon, collation au plus tard N min avant le départ (« Entre 1 h et 15 min avant… »).
        BeforeAdvice.CARB_SNACK -> calculation.snackAdvice().latestMinutesBefore?.let { latest ->
            resources.getString(R.string.result_advice_carb_snack_before_start, n(latest))
        } ?: resources.getString(
            R.string.result_advice_carb_snack_moment,
            n(calculation.snackAdvice().withinMinutesBefore)
        )
    }

    is AdviceRow.After -> when (advice) {
        AfterAdvice.DRINK_TO_THIRST -> resources.getString(R.string.result_advice_drink_to_thirst_moment)
        AfterAdvice.USUAL_MEAL -> resources.getString(R.string.result_advice_usual_meal_moment)
    }

    AdviceRow.Recovery ->
        resources.getString(R.string.result_advice_recovery_moment, n(calculation.carbs.recovery.withinMinutes))
}

/** Action d'une ligne « Avant » / « Après » ; grammes de la collation et de la récupération lus dans le résultat. */
fun AdviceRow.action(resources: Resources, calculation: SessionCalculation): String = when (this) {
    is AdviceRow.Before -> when (advice) {
        BeforeAdvice.CARB_MEAL -> resources.getString(R.string.result_advice_carb_meal_action)

        BeforeAdvice.WATER_GLASS -> resources.getString(R.string.result_advice_water_glass_action)

        BeforeAdvice.CARB_SNACK -> resources.getString(
            R.string.result_advice_carb_snack_action,
            n(calculation.snackAdvice().minCarbGrams),
            n(calculation.snackAdvice().maxCarbGrams)
        )
    }

    is AdviceRow.After -> when (advice) {
        AfterAdvice.DRINK_TO_THIRST -> resources.getString(R.string.result_advice_drink_to_thirst_action)
        AfterAdvice.USUAL_MEAL -> resources.getString(R.string.result_advice_usual_meal_action)
    }

    AdviceRow.Recovery -> resources.getString(
        R.string.result_advice_recovery_action,
        n(calculation.carbs.recovery.minCarbGrams),
        n(calculation.carbs.recovery.maxCarbGrams)
    )
}

/** Icône d'une ligne de conseil (décorative : le moment et l'action portent le sens). */
@DrawableRes
fun AdviceRow.iconRes(): Int = when (this) {
    is AdviceRow.Before -> when (advice) {
        BeforeAdvice.CARB_MEAL -> R.drawable.ic_nutrient_carbs
        BeforeAdvice.WATER_GLASS -> R.drawable.ic_nutrient_water
        BeforeAdvice.CARB_SNACK -> R.drawable.ic_product_bar
    }

    is AdviceRow.After -> when (advice) {
        AfterAdvice.DRINK_TO_THIRST -> R.drawable.ic_nutrient_water
        AfterAdvice.USUAL_MEAL -> R.drawable.ic_kit_flag
    }

    AdviceRow.Recovery -> R.drawable.ic_nutrient_carbs
}

/**
 * Eau retenue par le moteur (`conditions.water`) : « 22 °C, sans combinaison », ou la valeur par défaut signalée ;
 * jamais l'air.
 */
fun waterText(resources: Resources, water: WaterSweatConditions): String {
    val temperature = water.temperatureCelsius?.let { SessionFormat.number(it, maxDecimals = 1) }
    return when {
        temperature != null && water.wetsuit ->
            resources.getString(R.string.result_water_temperature_wetsuit, temperature)

        temperature != null -> resources.getString(R.string.result_water_temperature, temperature)

        water.wetsuit -> resources.getString(R.string.result_water_wetsuit)

        else -> resources.getString(R.string.result_water_default)
    }
}

/** Précision sous le libellé d'une étape du détail (eau retenue, origine du plafond des glucides). */
fun DetailNote.text(resources: Resources, calculation: SessionCalculation): String = when (this) {
    is DetailNote.WaterSweat -> resources.getString(
        R.string.detail_water_sweat_note,
        waterText(resources, WaterSweatConditions(temperatureCelsius, wetsuit))
    )

    is DetailNote.CarbCapOrigin -> {
        val sport = resources.getString(calculation.request.sport.labelRes())
        val after = trainedGutAfterMinutes?.let { SessionFormat.duration(resources, it) }
        when (origin) {
            // Texte du PO (09/12) : « intestin entraîné » ne relève le plafond qu'au-delà de sa durée (règles du sport).
            CapOrigin.SPORT -> when {
                calculation.rules.trainedGutCarbSoftCapGramsPerHour == null ->
                    resources.getString(R.string.detail_cap_origin_sport_only, sport)

                after != null -> resources.getString(R.string.detail_cap_origin_sport, sport, after)

                else -> resources.getString(R.string.detail_cap_origin_sport_any_duration, sport)
            }

            CapOrigin.SPORT_TRAINED_GUT -> if (after != null) {
                resources.getString(R.string.detail_cap_origin_trained_gut, sport, after)
            } else {
                resources.getString(R.string.detail_cap_origin_trained_gut_any_duration, sport)
            }

            CapOrigin.SPORT_TRAINED_GUT_WITHOUT_EFFECT -> if (after != null) {
                resources.getString(R.string.detail_cap_origin_trained_gut_without_effect, sport, after)
            } else {
                resources.getString(R.string.detail_cap_origin_trained_gut_without_effect_any_duration, sport)
            }

            CapOrigin.METHOD -> resources.getString(R.string.detail_cap_origin_method)

            // Ticket 085-d1 (BUG-211) : plafonds du triathlon, lus dans les paramètres du calcul.
            CapOrigin.TRI_SHORT_FORMAT -> resources.getString(
                R.string.detail_cap_origin_tri_short,
                SessionFormat.number(calculation.parameters.multisport.shortFormatMaxCarbsGramsPerHour)
            )

            CapOrigin.TRI_RUN -> resources.getString(
                R.string.detail_cap_origin_tri_run,
                SessionFormat.number(calculation.parameters.multisport.runCarbCapGramsPerHour),
                SessionFormat.number(calculation.parameters.multisport.trainedGutRunCarbCapGramsPerHour)
            )

            CapOrigin.TRI_RUN_TRAINED -> resources.getString(
                R.string.detail_cap_origin_tri_run_trained,
                SessionFormat.number(calculation.parameters.multisport.trainedGutRunCarbCapGramsPerHour)
            )
        }
    }
}

/** Paragraphe de la méthode (bas du détail) ; la part de la sueur remplacée est lue dans les paramètres du calcul. */
fun MethodText.text(resources: Resources, calculation: SessionCalculation): String = when (this) {
    MethodText.POWER -> resources.getString(R.string.method_power)

    MethodText.PERCEIVED -> resources.getString(R.string.method_perceived)

    MethodText.PERCEIVED_WATER_SPORT_CAP -> perceivedWaterSportCapText(resources, calculation)

    MethodText.HYDRATION_AIR -> resources.getString(R.string.method_hydration)

    MethodText.HYDRATION_WATER -> resources.getString(
        R.string.method_hydration_in_water,
        n(calculation.parameters.hydration.maxReplacementFractionOfSweat * PERCENT)
    )

    MethodText.SWEAT_IN_WATER -> resources.getString(R.string.method_sweat_in_water)

    MethodText.NOTHING_DURING -> resources.getString(R.string.method_nothing_during)

    MethodText.DISCLAIMER -> resources.getString(R.string.method_disclaimer)
}

private const val PERCENT = 100.0

/**
 * Méthode au ressenti d'un sport d'eau à plafond propre (texte du PO, 09/12/2026) : durée minimale des prises, plafond
 * du sport, plafond « intestin entraîné » et sa durée, tous lus dans les règles appliquées ; texte commun si l'une de
 * ces règles manque (cas exclu par `ResultScreenModel.methodTexts`).
 */
private fun perceivedWaterSportCapText(resources: Resources, calculation: SessionCalculation): String {
    val rules = calculation.rules
    val cap = rules.carbSoftCapGramsPerHour
    val trainedGutCap = rules.trainedGutCarbSoftCapGramsPerHour
    val trainedGutAfter = rules.trainedGutCarbSoftCapAfterMinutes
    if (cap == null || trainedGutCap == null || trainedGutAfter == null) {
        return resources.getString(R.string.method_perceived)
    }
    return resources.getString(
        R.string.method_perceived_swimming,
        SessionFormat.duration(resources, rules.minDurationForIntakesMinutes),
        n(cap),
        n(trainedGutCap),
        SessionFormat.duration(resources, trainedGutAfter)
    )
}

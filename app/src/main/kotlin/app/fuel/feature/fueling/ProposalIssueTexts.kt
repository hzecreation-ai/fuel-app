package app.fuel.feature.fueling

import android.content.res.Resources
import androidx.annotation.StringRes
import app.fuel.R
import app.fuel.engine.EngineParameters
import app.fuel.engine.composition.ProposalIssue
import app.fuel.feature.session.SessionFormat

// Raisons pour lesquelles « Proposer un plan » n'atteint pas une cible (RAV-2 CA2). `when` exhaustif : un code
// ajouté au moteur sans texte ne compile pas (test : ProposalIssueTextsTest / FuelingViewModelTest).

@StringRes
fun ProposalIssue.textRes(): Int = when (this) {
    ProposalIssue.NO_CARB_FAVORITE -> R.string.proposal_issue_no_carb_favorite
    ProposalIssue.CARB_TARGET_NOT_REACHED -> R.string.proposal_issue_carb_target_not_reached
    ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP -> R.string.proposal_issue_carb_target_above_soft_cap
    ProposalIssue.NO_DRINK_FAVORITE -> R.string.proposal_issue_no_drink_favorite
    ProposalIssue.WATER_TARGET_NOT_REACHED -> R.string.proposal_issue_water_target_not_reached
    ProposalIssue.WATER_ABOVE_TARGET -> R.string.proposal_issue_water_above_target
    ProposalIssue.SODIUM_TARGET_NOT_REACHED -> R.string.proposal_issue_sodium_target_not_reached
    ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS -> R.string.proposal_issue_sodium_drink_swap_too_many_solids
    ProposalIssue.NO_SODIUM_FAVORITE -> R.string.proposal_issue_no_sodium_favorite
    ProposalIssue.SODIUM_FAVORITE_NOT_USABLE -> R.string.proposal_issue_sodium_favorite_not_usable
    ProposalIssue.UNIT_LIMIT_REACHED -> R.string.proposal_issue_unit_limit_reached
    ProposalIssue.SHORT_EFFORT_DRINK_BY_THIRST -> R.string.proposal_issue_short_effort_drink_by_thirst
    ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS_AND_SODIUM -> R.string.proposal_issue_add_plain_water_for_carbs_and_sodium
    ProposalIssue.ADD_PLAIN_WATER_FOR_CARBS -> R.string.proposal_issue_add_plain_water_for_carbs
    ProposalIssue.ADD_PLAIN_WATER_FOR_SODIUM -> R.string.proposal_issue_add_plain_water_for_sodium
}

/**
 * Valeurs citées par le texte, lues dans les paramètres du moteur (jamais écrites en dur, revue 013 M7).
 * [carbsCapGramsPerHour] (BUG-218) : plafond des glucides réellement appliqué au segment affiché d'un triathlon (course :
 * 60 g/h, 90 g/h avec l'intestin entraîné), cité par `CARB_TARGET_NOT_REACHED` ; `null` (séance simple) : plafond doux
 * de la composition (120 g/h), comme avant. `CARB_TARGET_ABOVE_SOFT_CAP` cite toujours ce dernier : c'est lui qu'il
 * compare.
 */
fun ProposalIssue.formatArgs(
    p: EngineParameters = EngineParameters.DEFAULT,
    carbsCapGramsPerHour: Double? = null
): List<String> = when (this) {
    ProposalIssue.CARB_TARGET_NOT_REACHED ->
        listOf(SessionFormat.number(carbsCapGramsPerHour ?: p.composition.carbsSoftCapGramsPerHour))

    ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP -> listOf(SessionFormat.number(p.composition.carbsSoftCapGramsPerHour))

    // BUG-042 : le pas d'une boisson (250 mL) explique l'écart d'eau.
    ProposalIssue.WATER_TARGET_NOT_REACHED, ProposalIssue.WATER_ABOVE_TARGET ->
        listOf(SessionFormat.number(p.composition.drinkStepMl))

    // BUG-071 : le garde-fou des solides par heure (décision D2 de BUG-042).
    ProposalIssue.SODIUM_DRINK_SWAP_TOO_MANY_SOLIDS ->
        listOf(SessionFormat.number(p.composition.maxSolidsPerHourForDrinkSwap))

    else -> emptyList()
}

/** Texte de la raison. Ticket 052 : aucune raison ne parle du stock. [carbsCapGramsPerHour] : voir [formatArgs]. */
fun ProposalIssue.text(
    resources: Resources,
    p: EngineParameters = EngineParameters.DEFAULT,
    carbsCapGramsPerHour: Double? = null
): String {
    val args = formatArgs(p, carbsCapGramsPerHour)
    return if (args.isEmpty()) resources.getString(textRes()) else resources.getString(textRes(), *args.toTypedArray())
}

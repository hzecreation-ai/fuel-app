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
    ProposalIssue.NO_SODIUM_FAVORITE -> R.string.proposal_issue_no_sodium_favorite
    ProposalIssue.SODIUM_FAVORITE_NOT_USABLE -> R.string.proposal_issue_sodium_favorite_not_usable
    ProposalIssue.STOCK_INSUFFICIENT -> R.string.proposal_issue_stock_insufficient
    ProposalIssue.UNIT_LIMIT_REACHED -> R.string.proposal_issue_unit_limit_reached
}

/** Valeurs citées par le texte, lues dans les paramètres du moteur (jamais écrites en dur, revue 013 M7). */
fun ProposalIssue.formatArgs(p: EngineParameters = EngineParameters.DEFAULT): List<String> = when (this) {
    ProposalIssue.CARB_TARGET_NOT_REACHED, ProposalIssue.CARB_TARGET_ABOVE_SOFT_CAP ->
        listOf(SessionFormat.number(p.composition.carbsSoftCapGramsPerHour))

    // BUG-042 : le pas d'une boisson (250 mL) explique l'écart d'eau.
    ProposalIssue.WATER_TARGET_NOT_REACHED, ProposalIssue.WATER_ABOVE_TARGET ->
        listOf(SessionFormat.number(p.composition.drinkStepMl))

    else -> emptyList()
}

/**
 * Texte de la raison. [stockShortNames] : noms des produits dont le stock manque (ticket 050) ; cités par
 * [ProposalIssue.STOCK_INSUFFICIENT] s'il y en a, sinon le texte reste général.
 */
fun ProposalIssue.text(
    resources: Resources,
    p: EngineParameters = EngineParameters.DEFAULT,
    stockShortNames: List<String> = emptyList()
): String {
    if (this == ProposalIssue.STOCK_INSUFFICIENT && stockShortNames.isNotEmpty()) {
        val names = joinNames(stockShortNames) { head, last -> resources.getString(R.string.list_and, head, last) }
        return resources.getString(R.string.proposal_issue_stock_insufficient_products, names)
    }
    val args = formatArgs(p)
    return if (args.isEmpty()) resources.getString(textRes()) else resources.getString(textRes(), *args.toTypedArray())
}

/** « A », « A et B », « A, B et C » : [and] relie le début de la liste au dernier nom. */
fun joinNames(names: List<String>, and: (head: String, last: String) -> String): String = when (names.size) {
    0 -> ""
    1 -> names.single()
    else -> and(names.dropLast(1).joinToString(", "), names.last())
}

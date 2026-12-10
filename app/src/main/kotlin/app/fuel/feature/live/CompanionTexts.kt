package app.fuel.feature.live

import android.content.res.Resources
import app.fuel.R
import app.fuel.domain.CompanionItem
import app.fuel.domain.CompanionPlanModel
import app.fuel.domain.CompanionStop
import app.fuel.feature.session.SessionFormat
import app.fuel.ui.components.NutrientKit
import kotlin.math.ceil

/**
 * Textes des arrêts d'une séance sans rappel (carte accompagnateur, séance en cours ; ticket 084-g, relecture PO du
 * 09/12/2026). Lus depuis les ressources, testés sous Robolectric.
 */
internal object CompanionTexts {
    /** Glucides d'une ligne : « 45 g », « 32,5 g » (BUG-206, même arrondi que le total). */
    fun carbs(resources: Resources, carbsG: Double): String =
        resources.getString(R.string.companion_carbs, SessionFormat.number(CompanionPlanModel.shownCarbs(carbsG), 1))

    /** Boisson d'une ligne : « 125 mL ». */
    fun drink(resources: Resources, drinkMl: Double): String =
        resources.getString(R.string.companion_drink_ml, SessionFormat.number(CompanionPlanModel.shownDrink(drinkMl)))

    /**
     * Autre produit, par son nom (qui vient du sportif et ne se met pas au pluriel) : « 1 Compote pomme » pour une
     * unité ou moins, « 2 × Compote pomme » au-delà.
     */
    fun other(resources: Resources, item: CompanionItem): String = resources.getString(
        if (item.quantity > 1.0) R.string.companion_other_many else R.string.companion_other,
        SessionFormat.number(item.quantity, 1),
        item.name
    )

    /**
     * Contenu d'un arrêt en une ligne (fiche de l'historique d'une séance sans rappel, note du 084-g) : « 125 mL de
     * boisson + 1 gel », nombre et unité insécables, jamais le nom du produit de la bibliothèque (« Bidon 500 mL… ») ;
     * le libellé enregistré seulement si les produits de la prise ne sont plus connus.
     */
    fun content(resources: Resources, stop: CompanionStop): String = buildList {
        if (!stop.described) add(stop.label)
        if (stop.drinkMl > 0.0) {
            add(
                resources.getString(
                    R.string.live_silent_drink,
                    SessionFormat.number(CompanionPlanModel.shownDrink(stop.drinkMl))
                )
            )
        }
        if (stop.gels > 0.0) {
            add(
                resources.getQuantityString(
                    R.plurals.companion_gels,
                    ceil(stop.gels).toInt(),
                    SessionFormat.number(stop.gels, 1)
                )
            )
        }
        stop.others.forEach { add(other(resources, it)) }
    }.joinToString(" + ")

    /** Pied de la carte : « Total : 130 g de glucides · 500 mL », sans « · 0 mL » quand le plan n'a pas de boisson. */
    fun total(resources: Resources, stops: List<CompanionStop>): String {
        val (carbs, drink) = CompanionPlanModel.totals(stops)
        val carbsText = SessionFormat.number(carbs, 1)
        return if (drink > 0.0) {
            resources.getString(R.string.companion_total, carbsText, SessionFormat.number(drink))
        } else {
            resources.getString(R.string.companion_total_no_drink, carbsText)
        }
    }

    /**
     * Décompte de la séance en cours : « 17 min » sous une heure, « 1 h 20 » (ou « 1 h ») au-delà, insécable (relecture
     * PO, note c).
     */
    fun countdown(resources: Resources, minutes: Int): String = SessionFormat
        .duration(resources, minutes.coerceAtLeast(0).toDouble(), wholeHours = true)
        .replace(' ', NutrientKit.NO_BREAK_SPACE)
}
